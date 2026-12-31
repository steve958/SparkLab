"use client";

import { useEffect, useState, useCallback, useRef } from "react";
import { useRouter } from "next/navigation";
import dynamic from "next/dynamic";
import { useTranslation } from "react-i18next";
import { loadContent, clearContentCache, type ContentBundle, getString } from "@/data/loader";
import { useGameStore } from "@/store/gameStore";
import { useProgressStore } from "@/store/progressStore";
import { saveSlot, saveMissionProgress, getSaveSlot, deleteSaveSlot } from "@/lib/db";
import { validateTargetMolecule, validateSceneMolecules } from "@/engine/molecule";
import { validateReactionMission } from "@/engine/reaction";
import { nudgePosition, findNearestAtom } from "@/engine/interaction";
import { calculateScore } from "@/engine/scoring";
import { analyzeAttempt } from "@/engine/hints";
import { evaluateBadges } from "@/engine/badges";
import { recordEvent } from "@/lib/telemetry";
import GameHUD from "@/components/GameHUD";
import CanvasAccessibilityOverlay from "@/components/CanvasAccessibilityOverlay";
import ExplanationQuizModal from "@/components/ExplanationQuizModal";
import OnboardingCoachmark from "@/components/OnboardingCoachmark";
import ZoomTutorialCoachmark from "@/components/ZoomTutorialCoachmark";
import AtomSpinner from "@/components/AtomSpinner";
import MissionCompleteOverlay from "@/components/MissionCompleteOverlay";
import PartsGame from "@/components/advanced/PartsGame";
import SortGame from "@/components/advanced/SortGame";
import { goBackOr } from "@/lib/navigation";
import { connectAtoms } from "@/game/bondActions";
import { ArrowRight } from "lucide-react";
import type { ExplanationQuiz, SceneAtom } from "@/types";

const PixiApp = dynamic(() => import("@/game/PixiApp"), { ssr: false });

export default function GamePage() {
  const router = useRouter();
  const { t } = useTranslation();
  const currentProfile = useProgressStore((s) => s.currentProfile);
  const updateProgress = useProgressStore((s) => s.updateProgress);
  const markOnboardingComplete = useProgressStore(
    (s) => s.markOnboardingComplete
  );
  const addDiscoveryRecord = useProgressStore((s) => s.addDiscoveryRecord);
  const recordBadgeAward = useProgressStore((s) => s.recordBadgeAward);

  const isOnboarding = currentProfile?.onboardingCompleted === false;
  const [coachmarkDismissed, setCoachmarkDismissed] = useState(false);

  const mission = useGameStore((s) => s.currentMission);
  const scene = useGameStore((s) => s.scene);
  const scoreState = useGameStore((s) => s.scoreState);
  const hintState = useGameStore((s) => s.hintState);
  const reactionMode = useGameStore((s) => s.reactionMode);
  const initMission = useGameStore((s) => s.initMission);
  const addAtom = useGameStore((s) => s.addAtom);
  const removeAtom = useGameStore((s) => s.removeAtom);
  const moveAtom = useGameStore((s) => s.moveAtom);
  const setSelectedAtom = useGameStore((s) => s.setSelectedAtom);
  const showFeedback = useGameStore((s) => s.showFeedback);
  const completeMission = useGameStore((s) => s.completeMission);
  const recordAttempt = useGameStore((s) => s.recordAttempt);
  const isMissionComplete = useGameStore((s) => s.isMissionComplete);

  const [content, setContent] = useState<ContentBundle | null>(null);
  const [contentError, setContentError] = useState<Error | null>(null);
  const [contentReloadKey, setContentReloadKey] = useState(0);
  const [pendingQuiz, setPendingQuiz] = useState<{
    quiz: ExplanationQuiz;
    explanationText: string;
  } | null>(null);

  const finalizeMission = useCallback(
    async (explanationCorrect: boolean | null, explanationText: string) => {
      if (!mission || !content) return;
      const calc = calculateScore(
        true,
        hintState.hintsUsed,
        explanationCorrect,
        scoreState.attempts + 1
      );
      completeMission(calc.stars, explanationCorrect);

      if (currentProfile) {
        // The autosave was for an unfinished attempt; a finished mission
        // must not come back pre-built on the next visit.
        await deleteSaveSlot(currentProfile.id, mission.missionId).catch(() => {});

        // Merge against any existing progress record for this mission
        // so a replay can never *demote* the player. Without this, a
        // 3-star clear followed by a replay using hints (which scores
        // 2★) overwrites the 3★ record with 2★ — the cause of the
        // world-map "27/30 with all missions at 3 stars" report. Keep
        // the best stars and best independence score; accumulate the
        // attempt counter; keep the first-clear completedAt when one
        // exists so the achievement timestamp is stable.
        const previous = useProgressStore
          .getState()
          .progress.find((p) => p.missionId === mission.missionId);
        const progressRecord = {
          profileId: currentProfile.id,
          missionId: mission.missionId,
          stars: Math.max(previous?.stars ?? 0, calc.stars),
          completedAt: previous?.completedAt ?? Date.now(),
          attempts:
            (previous?.attempts ?? 0) + scoreState.attempts + 1,
          bestIndependenceScore: Math.max(
            previous?.bestIndependenceScore ?? 0,
            calc.independenceScore
          ),
        };
        await saveMissionProgress(progressRecord);
        await updateProgress(progressRecord);

        // First successful mission graduates the player from onboarding.
        if (currentProfile.onboardingCompleted === false) {
          await markOnboardingComplete();
        }

        // Notebook discovery — write a sticker for this mission. The
        // helper dedupes so replays don't spam the notebook.
        await addDiscoveryRecord({
          profileId: currentProfile.id,
          kind: "mission-complete",
          refId: mission.missionId,
          label: mission.title,
          explanation: explanationText,
        });

        // Badge evaluation. We re-read progress *after* save so the
        // evaluator sees the just-completed mission and any prior wins.
        const matchedMoleculeId =
          mission.objectiveType === "build-molecule"
            ? (mission.allowedMolecules[0] ?? null)
            : null;
        const storeState = useProgressStore.getState();
        const earned = evaluateBadges(content.badges, {
          justCompleted: mission,
          starsEarned: calc.stars,
          hintsUsed: hintState.hintsUsed,
          matchedMoleculeId,
          allProgress: storeState.progress,
          allMissions: content.missions,
          allDiscoveries: storeState.discoveries,
          alreadyEarned: storeState.badges,
        });
        for (const def of earned) {
          await recordBadgeAward(def.badgeId);
        }

        // Telemetry: privacy-reviewed event for mastery / engagement.
        // No free-text; everything in this payload is a known scalar.
        const startedAt = scoreState.startTime || Date.now();
        await recordEvent({
          profileId: currentProfile.id,
          kind: "mission_complete",
          missionId: mission.missionId,
          worldId: mission.worldId,
          ageBand: mission.ageBand,
          stars: calc.stars,
          hintsUsed: hintState.hintsUsed,
          attempts: scoreState.attempts + 1,
          durationMs: Math.max(0, Date.now() - startedAt),
        }).catch(() => {});
      }

      showFeedback(explanationText, "success");
    },
    [
      mission,
      content,
      hintState,
      scoreState,
      currentProfile,
      markOnboardingComplete,
      completeMission,
      showFeedback,
      updateProgress,
      addDiscoveryRecord,
      recordBadgeAward,
    ]
  );

  const handleSuccess = useCallback(
    async (explanationText: string) => {
      if (mission?.explanationQuiz) {
        setPendingQuiz({ quiz: mission.explanationQuiz, explanationText });
      } else {
        await finalizeMission(null, explanationText);
      }
    },
    [mission, finalizeMission]
  );

  // Advanced missions check themselves (PartsGame, SortGame) and call this
  // once solved. Their quiz and explanation are translated.
  const handleAdvancedSolved = useCallback(() => {
    if (!mission || !content) return;
    const subject = mission.bins ? mission.missionId : mission.allowedMolecules[0];
    const explanation = t(`content.explanations.${subject}`, {
      defaultValue: getString(content.strings, `explanation_${subject}`, "en"),
    });
    const quiz = mission.explanationQuiz;
    if (!quiz) {
      void finalizeMission(null, explanation);
      return;
    }
    const key = `content.missions.${mission.missionId}.quiz`;
    setPendingQuiz({
      explanationText: explanation,
      quiz: {
        ...quiz,
        question: t(`${key}.question`, { defaultValue: quiz.question }),
        options: quiz.options.map((o, i) => t(`${key}.options.${i}`, { defaultValue: o })),
      },
    });
  }, [mission, content, finalizeMission, t]);

  const checkMission = useCallback(async () => {
    if (!mission || !content) return;

    // Helper: any failed Check is also a recorded attempt so the adaptive
    // hint engine can see repeat patterns. The outcome is derived from the
    // current scene against the mission target.
    const recordFailure = (errorText: string) => {
      const analysis = analyzeAttempt({
        mission,
        atoms: scene.atoms,
        bonds: scene.bonds,
        molecules: content.molecules,
        elements: content.elements,
        reactions: content.reactions,
      });
      recordAttempt(analysis.outcome, analysis.detail);
      showFeedback(errorText, "error");
    };

    if (mission.objectiveType === "build-molecule") {
      // Some build-molecule missions list more than one target (e.g.
      // "Ionic vs Covalent" wants water + sodium chloride built side
      // by side). The single-molecule validator collapses the whole
      // scene into one match attempt, which fails as soon as the
      // scene has two disconnected molecules and then surfaces a
      // chemistry-wrong "link them with bonds" message — water and
      // NaCl don't share bonds. Dispatch on the success-condition
      // shape so multi-target missions use the per-component matcher.
      const requiredMoleculeIds = mission.successConditions
        .filter(
          (c): c is { type: "build-molecule"; targetMoleculeId: string } =>
            c.type === "build-molecule"
        )
        .map((c) => c.targetMoleculeId);

      if (requiredMoleculeIds.length > 1) {
        const result = validateSceneMolecules(
          content.molecules,
          requiredMoleculeIds,
          scene.atoms,
          scene.bonds
        );
        if (result.matches) {
          // Stitch every matched molecule's explanation into the
          // success blurb so the notebook entry captures the chemistry
          // for both bond types — that's the lesson of this mission.
          const explanations = requiredMoleculeIds
            .map((id) =>
              getString(content.strings, `explanation_${id}`, "en")
            )
            .filter((t) => t && !t.startsWith("explanation_"));
          const explanation =
            explanations.length > 0 ? explanations.join(" ") : t("game.great_job");
          await handleSuccess(explanation);
        } else {
          recordFailure(result.explanation);
        }
      } else {
        const targetMoleculeId =
          requiredMoleculeIds[0] ?? mission.allowedMolecules[0] ?? null;
        // The scene must be the mission's TARGET molecule, not just any
        // known molecule (CO₂ used to complete "Make Water").
        const result = validateTargetMolecule(
          content.molecules,
          targetMoleculeId,
          scene.atoms,
          scene.bonds
        );
        if (result.matches) {
          const molecule = content.molecules.find(
            (m) => m.moleculeId === targetMoleculeId
          );
          const explanation = molecule
            ? getString(content.strings, `explanation_${molecule.moleculeId}`, "en")
            : t("game.great_job");
          await handleSuccess(explanation);
        } else if (result.wrongMoleculeId) {
          const nameOf = (id: string | null) =>
            content.molecules.find((m) => m.moleculeId === id)?.displayName ?? id ?? "";
          recordFailure(
            t("game.wrong_molecule", {
              built: nameOf(result.wrongMoleculeId),
              target: nameOf(targetMoleculeId),
            })
          );
        } else {
          recordFailure(result.explanation);
        }
      }
    } else if (mission.objectiveType === "build-atom") {
      const condition = mission.successConditions[0];
      if (condition?.type === "build-atom") {
        const atoms = scene.atoms.filter(
          (a) => a.elementId === condition.targetElement
        );
        if (atoms.length >= 1) {
          await handleSuccess(t("game.build_atom_success"));
        } else {
          recordFailure(t("game.build_atom_fail"));
        }
      }
    } else if (mission.objectiveType === "count-atoms") {
      const targets = mission.successConditions.flatMap((c) =>
        c.type === "count-atoms" ? [c] : []
      );
      const counts = new Map<string, number>();
      for (const a of scene.atoms) {
        counts.set(a.elementId, (counts.get(a.elementId) ?? 0) + 1);
      }
      const wrong = targets.find(
        (t) => (counts.get(t.element) ?? 0) !== t.count
      );
      if (!wrong) {
        await handleSuccess(t("game.count_atoms_success"));
      } else {
        const have = counts.get(wrong.element) ?? 0;
        recordFailure(
          t("game.count_atoms_fail", {
            have,
            element: wrong.element,
            target: wrong.count,
          })
        );
      }
    } else if (mission.objectiveType === "run-reaction") {
      const condition = mission.successConditions[0];
      if (condition?.type === "run-reaction") {
        const reaction = content.reactions.find(
          (r) => r.reactionId === condition.targetReactionId
        );
        if (!reaction) {
          showFeedback(t("game.reaction_not_found"), "error");
          return;
        }

        const canvas = document.querySelector("canvas");
        const rect = canvas?.getBoundingClientRect();
        const centerX = rect ? rect.width / 2 : 400;

        const result = validateReactionMission(
          reaction,
          content.molecules,
          scene.atoms,
          scene.bonds,
          centerX
        );

        if (result.success) {
          const explanation = getString(
            content.strings,
            `explanation_${reaction.reactionId}`,
            "en"
          ) || result.explanation;
          await handleSuccess(explanation);
        } else {
          recordFailure(result.explanation);
        }
      }
    } else {
      showFeedback(t("game.checking"), "info");
    }
  }, [mission, content, scene, handleSuccess, showFeedback, recordAttempt, t]);

  useEffect(() => {
    if (!currentProfile) {
      router.replace("/");
      return;
    }
    let cancelled = false;
    setContentError(null);
    loadContent()
      .then((bundle) => {
        if (!cancelled) setContent(bundle);
      })
      .catch((err) => {
        console.error("Failed to load content:", err);
        if (!cancelled) setContentError(err instanceof Error ? err : new Error(String(err)));
      });
    return () => {
      cancelled = true;
    };
  }, [currentProfile, router, contentReloadKey]);

  // Restore mission from URL on fresh page loads / reloads.
  // /game?m=<missionId> is the canonical link to a mission — set by
  // every navigation to /game (MissionBrowser, OnboardingIntro,
  // GameHUD's "Next mission" button). Without this, a SW-driven
  // auto-reload (or a player landing on /game directly) shows
  // "No mission selected" because the in-memory game store starts
  // empty. If the URL has no mission id at all, bounce to /worlds
  // so the player can pick one rather than getting stuck.
  useEffect(() => {
    if (!content) return;
    if (mission) return;
    if (typeof window === "undefined") return;
    const params = new URLSearchParams(window.location.search);
    const missionIdFromUrl = params.get("m");
    if (missionIdFromUrl) {
      const target = content.missions.find(
        (m) => m.missionId === missionIdFromUrl
      );
      if (target) {
        initMission(target);
        return;
      }
    }
    // No mission id, or an unknown one — kick back to the world map.
    router.replace("/worlds");
  }, [content, mission, initMission, router]);

  const retryContentLoad = useCallback(() => {
    clearContentCache();
    setContent(null);
    setContentError(null);
    setContentReloadKey((k) => k + 1);
  }, []);

  // Handle check mission event from HUD
  useEffect(() => {
    const handler = () => {
      if (!mission || !content) return;
      checkMission().catch(console.error);
    };
    window.addEventListener("sparklab-check-mission", handler);
    return () => window.removeEventListener("sparklab-check-mission", handler);
  }, [mission, content, scene, checkMission]);

  // Handle add atom event from HUD
  useEffect(() => {
    const handler = (e: Event) => {
      const detail = (e as CustomEvent).detail as {
        elementId: string;
        side?: "reactants" | "products";
      };
      if (!detail?.elementId) return;

      const canvas = document.querySelector("canvas");
      const rect = canvas?.getBoundingClientRect();
      const state = useGameStore.getState();
      const isReaction = state.reactionMode;
      // Reaction missions use side-labeled tray buttons; honor the
      // requested half so atoms can be placed on the products side
      // instead of always landing on the reactants side. Non-reaction
      // missions ignore `side` and spawn at canvas center.
      const reactionAnchor =
        detail.side === "products" ? 0.75 : 0.25;
      // Target a display position (CSS pixels of the canvas) where the
      // atom should *visually appear*. Then convert to scene-local
      // coords using the current pan/zoom transform — without this,
      // atoms spawned after the player has panned or zoomed land at
      // the canvas's CSS center, which is no longer the *visible*
      // center; the new atom can spawn off-screen.
      const displayX = rect
        ? isReaction
          ? rect.width * reactionAnchor
          : rect.width / 2
        : isReaction
          ? detail.side === "products"
            ? 600
            : 200
          : 400;
      const displayY = rect ? rect.height / 2 : 300;
      const transform =
        typeof window !== "undefined" && window.__sparklabViewport
          ? window.__sparklabViewport.getTransform()
          : { panX: 0, panY: 0, zoom: 1 };
      const sceneX = (displayX - transform.panX) / transform.zoom;
      const sceneY = (displayY - transform.panY) / transform.zoom;
      // Jitter is in scene-local units so the spread visually stays
      // ~100px regardless of zoom level.
      const jitterScale = 100 / transform.zoom;
      const x = sceneX + (Math.random() - 0.5) * jitterScale;
      const y = sceneY + (Math.random() - 0.5) * jitterScale;

      const atom: SceneAtom = {
        id: crypto.randomUUID(),
        elementId: detail.elementId,
        x,
        y,
        protons:
          content?.elements.find((e) => e.symbol === detail.elementId)
            ?.atomicNumber ?? 1,
        neutrons: 0,
        electrons:
          content?.elements.find((e) => e.symbol === detail.elementId)
            ?.atomicNumber ?? 1,
        // Stamp the side intent onto the atom in reaction missions so
        // ledger + validation key off the button the player pressed,
        // not a centerX guess that breaks on narrow viewports or after
        // pan/zoom. Plain spawns (non-reaction missions) leave it
        // undefined.
        ...(isReaction && detail.side ? { side: detail.side } : {}),
      };
      addAtom(atom);
    };
    window.addEventListener("sparklab-add-atom", handler as EventListener);
    return () =>
      window.removeEventListener("sparklab-add-atom", handler as EventListener);
  }, [addAtom, content]);

  // Telemetry: fire mission_start when a mission becomes active. We
  // gate on currentProfile so anonymous /game visits don't emit.
  useEffect(() => {
    if (!mission || !currentProfile) return;
    void recordEvent({
      profileId: currentProfile.id,
      kind: "mission_start",
      missionId: mission.missionId,
      worldId: mission.worldId,
      ageBand: mission.ageBand,
    }).catch(() => {});
  }, [mission?.missionId, currentProfile?.id]);

  // Restore the autosave once per mission visit. Autosave has always been
  // written but was never read back, so leaving mid-mission lost the build.
  // Only restores into an untouched, unfinished mission.
  const restoredFor = useRef<string | null>(null);
  useEffect(() => {
    if (!currentProfile || !mission) return;
    const key = `${currentProfile.id}:${mission.missionId}`;
    if (restoredFor.current === key) return;
    restoredFor.current = key;
    void getSaveSlot(currentProfile.id, mission.missionId)
      .then((slot) => {
        if (!slot || slot.sceneState.atoms.length === 0) return;
        const state = useGameStore.getState();
        if (
          state.currentMission?.missionId !== mission.missionId ||
          state.scene.atoms.length > 0 ||
          state.isMissionComplete
        ) {
          return;
        }
        initMission(mission, slot.sceneState);
        showFeedback(t("game.restored_scene"), "info");
      })
      .catch(() => {});
  }, [currentProfile, mission, initMission, showFeedback, t]);

  // Telemetry: mission_abandon when the player leaves a started mission
  // without finishing it (navigating away, switching mission, closing the
  // tab). Visits under 2 s are ignored; that also filters React's
  // development-mode double mount.
  useEffect(() => {
    if (!mission || !currentProfile) return;
    const startedAt = Date.now();
    let sent = false;
    const report = () => {
      if (sent) return;
      const state = useGameStore.getState();
      const durationMs = Date.now() - startedAt;
      if (state.isMissionComplete || durationMs < 2000) return;
      sent = true;
      const last = state.hintState.attempts[state.hintState.attempts.length - 1];
      void recordEvent({
        profileId: currentProfile.id,
        kind: "mission_abandon",
        missionId: mission.missionId,
        worldId: mission.worldId,
        ageBand: mission.ageBand,
        attempts: state.scoreState.attempts,
        lastError: last?.outcome ?? null,
        durationMs,
      }).catch(() => {});
    };
    window.addEventListener("pagehide", report);
    return () => {
      window.removeEventListener("pagehide", report);
      report();
    };
  }, [mission, currentProfile]);

  // Autosave
  useEffect(() => {
    if (!currentProfile || !mission || isMissionComplete) return;
    const timer = setTimeout(() => {
      saveSlot({
        profileId: currentProfile.id,
        missionId: mission.missionId,
        sceneState: scene,
        undoStack: [],
        redoStack: [],
        timestamp: Date.now(),
      });
    }, 5000);
    return () => clearTimeout(timer);
  }, [scene, currentProfile, mission, isMissionComplete]);

  // Keyboard accessibility: full canvas control
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      const state = useGameStore.getState();
      // The advanced missions have their own keyboard handling.
      if (state.currentMission?.parts || state.currentMission?.bins) return;
      const selectedId = state.selectedAtomId;

      // Arrow keys: nudge selected atom
      if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) {
        if (!selectedId) return;
        e.preventDefault();
        const atom = state.scene.atoms.find((a) => a.id === selectedId);
        if (!atom) return;
        const pos = nudgePosition(atom.x, atom.y, e.key as "ArrowUp" | "ArrowDown" | "ArrowLeft" | "ArrowRight", 10);
        moveAtom(selectedId, pos.x, pos.y);
        return;
      }

      // Delete / Backspace: remove the currently selected atom or bond
      if (e.key === "Delete" || e.key === "Backspace") {
        if (selectedId) {
          e.preventDefault();
          removeAtom(selectedId);
          return;
        }
        const selectedBond = state.selectedBondId;
        if (selectedBond) {
          e.preventDefault();
          useGameStore.getState().removeBond(selectedBond);
          return;
        }
      }

      // Escape: clear all selection
      if (e.key === "Escape") {
        setSelectedAtom(null);
        useGameStore.getState().setSelectedBond(null);
        return;
      }

      // Enter / Space: bond to nearest atom
      if (e.key === "Enter" || e.key === " ") {
        if (!selectedId) return;
        e.preventDefault();

        const selectedAtom = state.scene.atoms.find((a) => a.id === selectedId);
        if (!selectedAtom) return;

        const nearest = findNearestAtom(selectedAtom, state.scene.atoms, 150);

        // Same rules as tapping the two atoms (this used to add a
        // covalent single bond with no checks).
        if (nearest && content) connectAtoms(content, selectedId, nearest.id);
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [content, moveAtom, removeAtom, setSelectedAtom]);

  if (!currentProfile) return null;
  if (contentError) {
    return (
      <div className="flex flex-col items-center justify-center min-h-dvh p-4">
        <p className="text-slate-700 font-semibold mb-1">{t("game.load_failed_short")}</p>
        <p className="text-sm text-slate-500 mb-4 max-w-md text-center">
          {contentError.message}
        </p>
        <div className="flex gap-2">
          <button
            onClick={retryContentLoad}
            className="px-4 py-2 bg-primary text-white rounded-lg hover:bg-primary-hover"
          >
            {t("common.retry")}
          </button>
          <button
            onClick={() => goBackOr(router, "/")}
            className="px-4 py-2 border border-slate-300 rounded-lg hover:bg-slate-50"
          >
            {t("common.back_to_home")}
          </button>
        </div>
      </div>
    );
  }
  if (!mission) {
    // Brief render gap on mount: content is still loading, or has
    // loaded but the URL-restore effect hasn't run yet, or there's no
    // ?m=<id> in the URL and the redirect-to-/worlds is about to fire.
    // None of those states justify showing the player a "No mission
    // selected" wall — they last a frame or two. Show the loading
    // spinner instead so the transition reads as "loading" rather
    // than as a brief failure UI flashing in.
    return (
      <div className="flex flex-col items-center justify-center min-h-dvh">
        <AtomSpinner size={56} />
      </div>
    );
  }

  const quizModal = pendingQuiz && (
    <ExplanationQuizModal
      quiz={pendingQuiz.quiz}
      explanationText={pendingQuiz.explanationText}
      onAnswer={(correct) => {
        const text = pendingQuiz.explanationText;
        setPendingQuiz(null);
        void finalizeMission(correct, text);
      }}
    />
  );

  if (content && (mission.parts || mission.bins)) {
    const Game = mission.bins ? SortGame : PartsGame;
    return (
      <main className="flex-1 flex flex-col h-[100svh] overflow-hidden relative">
        <Game key={mission.missionId} content={content} mission={mission} onSolved={handleAdvancedSolved} />
        <MissionCompleteOverlay content={content} />
        {quizModal}
      </main>
    );
  }

  return (
    <main className="flex-1 flex flex-col h-[100svh] overflow-hidden">
      {content && <GameHUD content={content} />}
      <div className="flex-1 relative game-canvas-container min-h-0">
        {content && <PixiApp content={content} />}
        {content && <CanvasAccessibilityOverlay content={content} />}

        {/* Reaction mode zone overlay. Soft tinted halves bracket
            the canvas midline; an arrow chip sits on the divider so
            the "reactants → products" metaphor reads at a glance,
            especially on mobile where the two halves are narrow. */}
        {reactionMode && (
          <div className="absolute inset-0 pointer-events-none">
            {/* Side gradient washes — fade outward from each edge so
                the visual emphasis is on the zone, but the canvas
                center stays cleanest where the atoms typically sit. */}
            <div className="absolute inset-y-0 left-0 right-1/2 bg-gradient-to-r from-sky-100/50 to-sky-50/0" />
            <div className="absolute inset-y-0 right-0 left-1/2 bg-gradient-to-l from-green-100/50 to-green-50/0" />

            {/* Vertical divider line at midline. Solid in the center
                so it reads as a real boundary, fading at top/bottom
                so it doesn't crowd the corners. */}
            <div className="absolute inset-y-6 left-1/2 -translate-x-1/2 w-0.5 bg-gradient-to-b from-slate-300/0 via-slate-400/70 to-slate-300/0" />

            {/* Center arrow chip — chemistry's left-to-right
                "reactants → products" notation, made literal. */}
            <div className="absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 w-9 h-9 rounded-full bg-white shadow-md ring-1 ring-slate-200 flex items-center justify-center">
              <ArrowRight className="w-4 h-4 text-slate-500" />
            </div>

            {/* Side labels — subtle pills in the top corners, tinted
                to match each zone so they feel like part of the
                background rather than overlaid UI. */}
            <div className="absolute top-2 left-2 sm:top-3 sm:left-3 inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/85 ring-1 ring-sky-200 text-[10px] sm:text-xs font-bold uppercase tracking-wider text-sky-700">
              {t("game.reactants")}
            </div>
            <div className="absolute top-2 right-2 sm:top-3 sm:right-3 inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/85 ring-1 ring-green-200 text-[10px] sm:text-xs font-bold uppercase tracking-wider text-green-700">
              {t("game.products")}
            </div>
          </div>
        )}

        {/* Onboarding coachmark — first-run guidance, scene-state-driven. */}
        {isOnboarding && !coachmarkDismissed && (
          <OnboardingCoachmark onDismiss={() => setCoachmarkDismissed(true)} />
        )}

        {/* Zoom tutorial coachmark — small animated card in the
            canvas corner that loops a "zoom in reveals nucleus +
            shells" demo. Self-dismisses after 14s and remembers the
            dismissal in localStorage so returning players don't see
            it on every mission. Suppressed during the first-run
            onboarding flow so we're not stacking two coachmarks. */}
        {!isOnboarding && <ZoomTutorialCoachmark />}

        {/* Accessibility: hidden DOM overlay for screen readers */}
        <div className="sr-only" role="region" aria-live="polite" aria-atomic="true">
          <p>
            Scene contains {scene.atoms.length} atoms and {scene.bonds.length}{" "}
            bonds.
          </p>
        </div>
      </div>

      {quizModal}
    </main>
  );
}
