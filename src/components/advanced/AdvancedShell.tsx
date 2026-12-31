"use client";

import { useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { useTranslation } from "react-i18next";
import { ArrowLeft, Info, Lightbulb, RotateCcw, Undo, X } from "lucide-react";
import { recordEvent } from "@/lib/telemetry";
import { audio } from "@/lib/audio";
import { goBackOr } from "@/lib/navigation";
import { useGameStore } from "@/store/gameStore";
import { useProgressStore } from "@/store/progressStore";
import type { Mission } from "@/types";

interface AdvancedShellProps {
  mission: Mission;
  started: boolean;
  onUndo: () => void;
  onReset: () => void;
  /** Between the messages and the controls: the bench or the cards. */
  children: ReactNode;
  /** The bench starts empty, so the task is written on it; cards need it above them. */
  briefOnBench?: boolean;
  /** Above the messages, e.g. the formulas. */
  top?: ReactNode;
  controls: ReactNode;
}

/** The frame around an advanced mission: top bar, the task, written hints and feedback. */
export default function AdvancedShell({ mission, started, onUndo, onReset, children, briefOnBench = false, top, controls }: AdvancedShellProps) {
  const { t } = useTranslation();
  const router = useRouter();
  const [showBrief, setShowBrief] = useState(false);
  const { showHint, hintText, hintState, feedbackMessage, feedbackType } = useGameStore();
  const { useHint: giveHint, dismissHint, dismissFeedback } = useGameStore.getState();
  const profileId = useProgressStore((s) => s.currentProfile?.id);
  const key = `content.missions.${mission.missionId}`;
  const brief = t(`${key}.brief`, { defaultValue: mission.brief });

  const toggleHint = () => {
    audio.uiClick();
    if (showHint) {
      dismissHint();
      return;
    }
    dismissFeedback();
    const hints = mission.hints ?? [];
    const tier = Math.min(hintState.hintsUsed, hints.length - 1);
    giveHint(t(`${key}.hints.${tier}`, { defaultValue: hints[tier] }), "explain-concept");
    if (profileId) {
      const last = hintState.attempts[hintState.attempts.length - 1];
      void recordEvent({
        profileId, kind: "hint_used", missionId: mission.missionId, tier, outcome: last?.outcome ?? "no-attempt-yet",
      }).catch(() => {});
    }
  };

  const icon = "p-2 rounded-lg hover:bg-slate-100 touch-target disabled:opacity-30";
  return (
    <div className="flex-1 min-h-0 flex flex-col bg-slate-50">
      <div className="flex items-center gap-1 px-2 sm:px-3 py-2 bg-white border-b border-slate-200">
        <button onClick={() => goBackOr(router, `/worlds?world=${mission.worldId}`)} className={icon} aria-label={t("menu.back")}>
          <ArrowLeft className="w-5 h-5" />
        </button>
        <h2 className="flex-1 min-w-0 font-semibold text-base truncate px-1">
          {t(`${key}.title`, { defaultValue: mission.title })}
        </h2>
        <button onClick={() => setShowBrief((v) => !v)} disabled={!started} aria-pressed={showBrief} className={icon} aria-label={t("parts.brief")} title={t("parts.brief")}>
          <Info className="w-5 h-5" />
        </button>
        <button onClick={toggleHint} className={`${icon} relative text-yellow-700`} aria-label={showHint ? t("game.hide_hint") : t("game.hint")} title={t("game.hint")}>
          <Lightbulb className="w-5 h-5" />
          {hintState.hintsUsed > 0 && (
            <span className="absolute top-0.5 right-0.5 min-w-4 h-4 px-1 rounded-full bg-red-600 text-white text-[10px] font-bold leading-4 text-center">
              {hintState.hintsUsed}
            </span>
          )}
        </button>
        <button onClick={() => { audio.uiClick(); dismissFeedback(); onUndo(); }} disabled={!started} className={icon} aria-label={t("game.undo")} title={t("game.undo")}>
          <Undo className="w-5 h-5" />
        </button>
        <button onClick={() => { audio.uiClick(); dismissFeedback(); onReset(); }} disabled={!started} className={icon} aria-label={t("game.reset")} title={t("game.reset")}>
          <RotateCcw className="w-5 h-5" />
        </button>
      </div>

      {/* Phones held sideways get the controls beside the bench. */}
      <div className="flex-1 min-h-0 w-full max-w-5xl mx-auto flex flex-col gap-2 p-2 sm:p-3 [@media(max-height:480px)_and_(orientation:landscape)]:grid [@media(max-height:480px)_and_(orientation:landscape)]:grid-cols-[1fr_300px]">
        <div className="contents [@media(max-height:480px)_and_(orientation:landscape)]:flex flex-col gap-2 order-2 overflow-y-auto">
          {top}
          {(started ? showBrief : !briefOnBench) && <p className="p-3 rounded-xl bg-white border border-slate-200 text-sm text-slate-700">{brief}</p>}
          <div role="status" className="contents">
            {showHint && (
              <Note tone="bg-yellow-50 border-yellow-300 text-yellow-900" onClose={dismissHint} close={t("game.dismiss_hint")}>{hintText}</Note>
            )}
            {feedbackMessage && (
              <Note
                tone={feedbackType === "error" ? "bg-red-600 border-red-600 text-white" : "bg-sky-700 border-sky-700 text-white"}
                onClose={dismissFeedback} close={t("game.dismiss_feedback")}
              >
                {feedbackMessage}
              </Note>
            )}
          </div>
          <div className="order-last flex flex-col gap-2">{controls}</div>
        </div>
        <div className="relative flex-1 min-h-0 order-1">
          {children}
          {!started && briefOnBench && (
            <p className="absolute inset-x-0 top-1/2 -translate-y-1/2 px-6 max-w-2xl mx-auto text-center text-base sm:text-lg text-slate-700 pointer-events-none">
              {brief}
            </p>
          )}
        </div>
      </div>
    </div>
  );
}

function Note({ tone, onClose, close, children }: { tone: string; onClose: () => void; close: string; children: ReactNode }) {
  return (
    <div className={`flex items-start gap-2 p-3 rounded-xl border text-sm sm:text-base ${tone}`}>
      <p className="flex-1">{children}</p>
      <button onClick={onClose} className="p-1 rounded hover:bg-black/10 shrink-0" aria-label={close}>
        <X className="w-4 h-4" />
      </button>
    </div>
  );
}
