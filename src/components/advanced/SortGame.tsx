"use client";

import { useRef, useState, type PointerEvent } from "react";
import { useTranslation } from "react-i18next";
import { ArrowLeft, ArrowRight, CheckCircle } from "lucide-react";
import { findMolecule, type ContentBundle } from "@/data/loader";
import { misplaced } from "@/engine/partsBuilder";
import { audio } from "@/lib/audio";
import { prefersReducedMotion } from "@/lib/displaySettings";
import { shuffledIndices } from "@/lib/shuffle";
import { useGameStore } from "@/store/gameStore";
import type { Mission } from "@/types";
import MoleculePreview from "../MoleculePreview";
import AdvancedShell from "./AdvancedShell";

/** The two groups: left and right, so a swipe has an obvious meaning. Both are dark enough for white text. */
const COLORS = ["#b45309", "#0369a1"];

const pile = (mission: Mission) => {
  const ids = (mission.bins ?? []).flatMap((b) => b.moleculeIds);
  return shuffledIndices(ids.length).map((i) => ids[i]);
};

/**
 * A sorting mission: one card at a time, swiped or clicked into one of two
 * groups. When the pile is empty both groups are shown, and Check sends the
 * misplaced cards back to the pile.
 */
export default function SortGame({ content, mission, onSolved }: { content: ContentBundle; mission: Mission; onSolved: () => void }) {
  const { t } = useTranslation();
  const done = useGameStore((s) => s.isMissionComplete);
  const store = useGameStore.getState;
  const [order, setOrder] = useState(() => pile(mission));
  // In the order sorted, so Undo takes back the last card.
  const [answers, setAnswers] = useState<ReadonlyMap<string, number>>(new Map());
  const bins = (mission.bins ?? []).map((b, i) => t(`content.missions.${mission.missionId}.bins.${i}`, { defaultValue: b.name }));
  const card = findMolecule(content, order.find((id) => !answers.has(id)));
  const nameOf = (id: string) => t(`content.molecules.${id}`, { defaultValue: findMolecule(content, id)?.displayName ?? id });

  const change = (next: ReadonlyMap<string, number>) => {
    store().dismissHint();
    store().dismissFeedback();
    setAnswers(next);
  };
  const without = (ids: string[]) => new Map([...answers].filter(([id]) => !ids.includes(id)));
  const sort = (bin: number) => {
    if (!card || done) return;
    audio.atomSpawn();
    change(new Map(answers).set(card.moleculeId, bin));
  };
  const check = () => {
    audio.uiClick();
    const wrong = misplaced(mission, answers);
    if (wrong.length === 0) {
      onSolved();
      return;
    }
    change(without(wrong));
    store().recordAttempt("other");
    store().showFeedback(t("sort.wrong", { wrong: wrong.length }), "error");
  };

  return (
    <AdvancedShell
      mission={mission}
      started={answers.size > 0}
      onUndo={() => change(without([...answers.keys()].slice(-1)))}
      onReset={() => {
        setOrder(pile(mission));
        change(new Map());
      }}
      controls={
        card ? (
          <div className="flex gap-3">
            {bins.map((name, i) => (
              <button
                key={name}
                onClick={() => sort(i)}
                className="flex-1 flex flex-col items-center gap-0.5 py-3 rounded-2xl text-white font-bold hover:brightness-110 transition touch-target"
                style={{ backgroundColor: COLORS[i] }}
              >
                <span className="flex items-center gap-1.5">
                  {i === 0 && <ArrowLeft className="w-4 h-4" />}
                  {name}
                  {i === 1 && <ArrowRight className="w-4 h-4" />}
                </span>
                <span className="text-sm">{[...answers.values()].filter((b) => b === i).length}</span>
              </button>
            ))}
          </div>
        ) : (
          <button
            onClick={check}
            disabled={done}
            className="flex items-center justify-center gap-2 py-3.5 rounded-xl bg-primary text-white font-semibold hover:bg-primary-hover disabled:opacity-50 touch-target"
          >
            <CheckCircle className="w-5 h-5" /> {t("game.check")}
          </button>
        )
      }
    >
      {card ? (
        <SwipeCard key={`${card.moleculeId}-${answers.size}`} onSwipe={sort}>
          <p className="text-sm font-medium text-slate-500">{t("sort.progress", { card: answers.size + 1, total: order.length })}</p>
          <div className="flex-1 min-h-0 flex items-center justify-center">
            <MoleculePreview molecule={card} elements={content.elements} size="100%" />
          </div>
          <div aria-live="polite">
            <p className="text-2xl font-bold">{nameOf(card.moleculeId)}</p>
            <p className="text-slate-500 font-medium">{card.synonyms[0]}</p>
          </div>
        </SwipeCard>
      ) : (
        <div className="absolute inset-0 overflow-y-auto">
          <p className="text-sm text-slate-700 mb-2">{t("sort.review")}</p>
          <div className="grid grid-cols-2 gap-3">
            {bins.map((name, i) => {
              const here = [...answers].filter(([, bin]) => bin === i).map(([id]) => id);
              return (
                <div key={name} className="self-start rounded-2xl p-3 border-2" style={{ borderColor: COLORS[i], backgroundColor: `${COLORS[i]}14` }}>
                  <h3 className="font-bold mb-2" style={{ color: COLORS[i] }}>{name} ({here.length})</h3>
                  <div className="flex flex-col sm:grid sm:grid-cols-2 gap-1.5">
                    {here.map((id) => (
                      <button
                        key={id}
                        onClick={() => change(without([id]))}
                        disabled={done}
                        aria-label={t("sort.return_aria", { name: nameOf(id) })}
                        className="px-3 py-2 rounded-xl bg-white border border-slate-300 text-left text-sm font-semibold hover:border-slate-500 touch-target"
                      >
                        {nameOf(id)}
                      </button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </AdvancedShell>
  );
}

/** The top card of the pile. Let go past a quarter of its width and it flies into that group. */
function SwipeCard({ onSwipe, children }: { onSwipe: (bin: number) => void; children: React.ReactNode }) {
  const start = useRef<number | null>(null);
  const [offset, setOffset] = useState(0);
  const [gliding, setGliding] = useState(false);

  const release = (e: PointerEvent<HTMLDivElement>) => {
    if (start.current === null) return;
    // From the event, not from state: a quick flick can end before the last move is drawn.
    const moved = e.clientX - start.current;
    start.current = null;
    const width = e.currentTarget.clientWidth;
    setGliding(true);
    if (e.type === "pointercancel" || Math.abs(moved) < width / 4) {
      setOffset(0);
      return;
    }
    const bin = moved < 0 ? 0 : 1;
    if (prefersReducedMotion()) {
      onSwipe(bin);
      return;
    }
    setOffset((bin === 0 ? -1.4 : 1.4) * width);
    setTimeout(() => onSwipe(bin), 160);
  };

  return (
    // The pointer is followed here, not on the card: the card moves under it.
    <div
      className="absolute inset-0 overflow-hidden touch-pan-y cursor-grab active:cursor-grabbing select-none"
      data-testid="sort-card"
      onPointerDown={(e) => {
        if (gliding && offset !== 0) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        start.current = e.clientX;
        setGliding(false);
      }}
      onPointerMove={(e) => start.current !== null && setOffset(e.clientX - start.current)}
      onPointerUp={release}
      onPointerCancel={release}
    >
      <div
        className="h-full max-w-md mx-auto p-4 flex flex-col items-center text-center rounded-3xl bg-white shadow-md border-4"
        style={{
          transform: `translateX(${offset}px) rotate(${offset / 60}deg)`,
          transition: gliding ? "transform 160ms ease-out" : undefined,
          borderColor: offset === 0 ? "#e2e8f0" : COLORS[offset < 0 ? 0 : 1],
        }}
      >
        {children}
      </div>
    </div>
  );
}
