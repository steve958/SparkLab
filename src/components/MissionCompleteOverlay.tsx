"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { useTranslation } from "react-i18next";
import { ArrowRight } from "lucide-react";
import { useGameStore } from "@/store/gameStore";
import { useProgressStore } from "@/store/progressStore";
import { goBackOr } from "@/lib/navigation";
import type { ContentBundle } from "@/data/loader";
import MissionCompleteConfetti from "./MissionCompleteConfetti";

/**
 * The "Mission complete" card with stars and the next mission, shared by
 * every kind of mission. Mount it when the mission starts: it remembers the
 * previous best then, and shows itself when the mission is won.
 */
export default function MissionCompleteOverlay({ content }: { content: ContentBundle }) {
  const { t } = useTranslation();
  const router = useRouter();
  const mission = useGameStore((s) => s.currentMission);
  const scoreState = useGameStore((s) => s.scoreState);
  const isMissionComplete = useGameStore((s) => s.isMissionComplete);
  const initMission = useGameStore((s) => s.initMission);
  const progress = useProgressStore((s) => s.progress);
  const isMissionUnlocked = useProgressStore((s) => s.isMissionUnlocked);

  // Next unlocked, not-yet-3-starred mission in the current world (forward-only).
  // null when this is the last available mission and the player should head back
  // to the world list.
  const nextMission = useMemo(() => {
    if (!mission) return null;
    const sameWorld = content.missions.filter(
      (m) => m.worldId === mission.worldId
    );
    const currentIdx = sameWorld.findIndex(
      (m) => m.missionId === mission.missionId
    );
    if (currentIdx === -1) return null;
    for (let i = currentIdx + 1; i < sameWorld.length; i++) {
      const candidate = sameWorld[i];
      if (!isMissionUnlocked(candidate.missionId, candidate.prerequisites)) {
        continue;
      }
      const stars =
        progress.find((p) => p.missionId === candidate.missionId)?.stars ?? 0;
      if (stars >= 3) continue;
      return candidate;
    }
    return null;
  }, [mission, content.missions, progress, isMissionUnlocked]);

  // Snapshot the player's previous best at mission-init time so the
  // complete overlay can distinguish first-clear / new-best / replay.
  // Intentionally not depending on `progress` so this stays the value
  // at start, not the value after finalizeMission writes the new record.
  const [previousBestStars, setPreviousBestStars] = useState(0);
  useEffect(() => {
    if (!mission) return;
    const p = progress.find((rec) => rec.missionId === mission.missionId);
    setPreviousBestStars(p?.stars ?? 0);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [mission?.missionId]);

  // World-mastery progress: how many missions in this world cleared at
  // 3 stars total. Drives the "Foundations: 3 / 10 perfect" line.
  const worldMastery = useMemo(() => {
    if (!mission) return null;
    const worldMissions = content.missions.filter(
      (m) => m.worldId === mission.worldId
    );
    const perfect = progress.filter(
      (p) =>
        p.stars >= 3 && worldMissions.some((m) => m.missionId === p.missionId)
    ).length;
    const world = content.worlds.find((w) => w.worldId === mission.worldId);
    return {
      worldName: world?.name ?? "",
      perfect,
      total: worldMissions.length,
    };
  }, [mission, content.missions, content.worlds, progress]);

  if (!mission || !isMissionComplete) return null;

  return (
    <div className="absolute inset-0 bg-black/40 flex items-center justify-center z-20">
      <div className="bg-white rounded-2xl p-8 max-w-sm w-full mx-4 text-center shadow-2xl relative z-10">
        {/* Achievement badge: first-clear / new-best / mastered.
            Hidden when replaying a same-or-worse run. */}
        {(() => {
          const earned = scoreState.stars;
          const before = previousBestStars;
          if (earned <= 0) return null;
          if (before === 0) {
            return (
              <div className="inline-block text-[11px] font-bold uppercase tracking-wider bg-yellow-100 text-yellow-800 px-3 py-1 rounded-full mb-3">
                {t("game.first_clear")}
              </div>
            );
          }
          if (earned > before) {
            return (
              <div className="inline-block text-[11px] font-bold uppercase tracking-wider bg-amber-100 text-amber-800 px-3 py-1 rounded-full mb-3">
                {t("game.new_best")}
              </div>
            );
          }
          if (earned === 3 && before === 3) {
            return (
              <div className="inline-block text-[11px] font-bold uppercase tracking-wider bg-green-100 text-green-800 px-3 py-1 rounded-full mb-3">
                {t("game.mastered_badge")}
              </div>
            );
          }
          return null;
        })()}

        <h3 className="text-2xl font-bold mb-2">{t("game.mission_complete")}</h3>
        <p className="text-slate-600 mb-6">
          {t(`missions.star_${scoreState.stars}` as const)}
        </p>
        <div className="flex justify-center gap-2 mb-3">
          {[1, 2, 3].map((s, idx) => (
            <svg
              key={s}
              className={`w-10 h-10 ${
                s <= scoreState.stars
                  ? "text-yellow-400 fill-yellow-400 star-pop"
                  : "text-slate-200"
              }`}
              style={
                s <= scoreState.stars
                  ? { animationDelay: `${idx * 200}ms` }
                  : undefined
              }
              viewBox="0 0 24 24"
            >
              <path d="M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z" />
            </svg>
          ))}
        </div>

        {/* World-mastery progress line — only meaningful once a world
            actually has missions; suppressed for partial worlds. */}
        {worldMastery && worldMastery.total > 0 && (
          <p className="text-xs font-medium text-slate-600 mb-6">
            {t("game.world_perfect", {
              worldName: t(`content.worlds.${mission.worldId}.name`, {
                defaultValue: worldMastery.worldName,
              }),
              perfect: worldMastery.perfect,
              total: worldMastery.total,
            })}
          </p>
        )}
        <div className="flex flex-col gap-2">
          {nextMission && (
            <button
              onClick={() => {
                initMission(nextMission);
                // Update URL so a reload after starting the
                // next mission still has the right mission id
                // to restore from.
                router.replace(
                  `/game?m=${encodeURIComponent(nextMission.missionId)}`
                );
              }}
              className="w-full py-3 rounded-xl bg-primary text-white font-semibold hover:bg-primary-hover transition-colors flex items-center justify-center gap-2"
            >
              {t("game.next_mission")}
              <ArrowRight className="w-4 h-4" />
            </button>
          )}
          <button
            onClick={() =>
              goBackOr(
                router,
                mission ? `/worlds?world=${mission.worldId}` : "/worlds"
              )
            }
            className="w-full py-3 rounded-xl border border-slate-300 font-medium hover:bg-slate-50 transition-colors"
          >
            {nextMission ? t("game.back_to_world") : t("game.continue")}
          </button>
        </div>
      </div>
      {/* Particle burst — only on actual wins (≥1 star), skipped
          for reduced-motion users by the component itself. Drawn
          over the card (it ignores pointer events): behind it, the
          card hid most of the burst on phones. */}
      {scoreState.stars > 0 && <MissionCompleteConfetti />}
    </div>
  );
}
