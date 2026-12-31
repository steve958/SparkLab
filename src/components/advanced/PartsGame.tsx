"use client";

import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Box, CheckCircle, Scissors, Trash2 } from "lucide-react";
import type { ContentBundle } from "@/data/loader";
import { findMolecule } from "@/data/loader";
import {
  atomOf, bondBetween, checkParts, choices, condensation, cutWith, formula, fullAtom, isMetal, label, metalSeats,
  moleculeFormula, pieces, singlePart, spawn, valence, type PartsScene,
} from "@/engine/partsBuilder";
import { arrange, layoutJoin } from "@/engine/partsLayout";
import { audio } from "@/lib/audio";
import { useGameStore } from "@/store/gameStore";
import type { AttemptOutcome, BondType, Element, Mission, MoleculePart, SceneBond } from "@/types";
import Molecule3DModal from "../Molecule3DModal";
import AdvancedShell from "./AdvancedShell";
import PartsBench from "./PartsBench";
import { AtomDrawing, BondDrawing, bondColors, elementColor } from "./drawing";

interface PartsGameProps {
  content: ContentBundle;
  mission: Mission;
  onSolved: () => void;
}

const newId = () => crypto.randomUUID();
const single = (a: string, b: string, bondType: BondType = "covalent-single"): SceneBond => ({
  id: newId(), atomAId: a, atomBId: b, bondType,
});

/**
 * An advanced mission: build a structure from atoms and ready-made parts,
 * with hydrogens filling in by themselves. The rules are in
 * engine/partsBuilder.ts, shared with the Android app's PartsScreen.
 */
export default function PartsGame({ content, mission, onSolved }: PartsGameProps) {
  const { t } = useTranslation();
  const scene = useGameStore((s) => s.scene);
  const selectedAtomId = useGameStore((s) => s.selectedAtomId);
  const selectedBondId = useGameStore((s) => s.selectedBondId);
  const done = useGameStore((s) => s.isMissionComplete);
  const store = useGameStore.getState;
  const [show3D, setShow3D] = useState(false);

  const target = findMolecule(content, mission.allowedMolecules[0])!;
  const targetName = t(`content.molecules.${target.moleculeId}`, { defaultValue: target.displayName });
  const goal = moleculeFormula(target);
  const yours = formula(scene);
  const elementName = (symbol: string) =>
    t(`content.elements.${symbol}`, { defaultValue: content.elements.find((e) => e.symbol === symbol)?.name ?? symbol });

  const tray = useMemo(() => {
    const ready = (mission.parts ?? []).flatMap((id) => content.parts.find((p) => p.partId === id) ?? []);
    const loose = mission.looseElements ?? mission.allowedElements.filter((e) => e !== "H");
    return [...ready, ...loose.map(singlePart)];
  }, [mission, content.parts]);

  const clearHelp = () => {
    store().dismissHint();
    store().dismissFeedback();
  };
  const commit = (next: PartsScene) => {
    clearHelp();
    store().setScene(next.atoms, next.bonds);
  };
  const say = (text: string) => store().showFeedback(text, "info");
  const moveTo = (next: PartsScene, moved: Map<string, { x: number; y: number }>): PartsScene => ({
    ...next, atoms: next.atoms.map((a) => ({ ...a, ...moved.get(a.id) })),
  });

  const add = (part: MoleculePart) => {
    const made = spawn(part, (s) => content.elements.find((e) => e.symbol === s)?.atomicNumber ?? 0, newId);
    commit({ atoms: [...scene.atoms, ...made.atoms], bonds: [...scene.bonds, ...made.bonds] });
    audio.atomSpawn();
  };

  const setBond = (bond: SceneBond, bondType: BondType) => {
    if (bond.bondType === bondType) return;
    commit({ atoms: scene.atoms, bonds: scene.bonds.map((b) => (b.id === bond.id ? { ...b, bondType } : b)) });
    audio.bondForm();
  };

  /** Starch: two –OH groups join their units and a water leaves, as one step. */
  const linkUnits = (from: string, to: string) => {
    const c = condensation(scene, from, to);
    if (!c) return say(t("parts.link_only"));
    const next = {
      atoms: scene.atoms.filter((a) => a.id !== c.water),
      bonds: [...scene.bonds.filter((b) => b.atomAId !== c.water && b.atomBId !== c.water), single(c.carbon, c.bridge)],
    };
    commit(moveTo(next, layoutJoin(next, c.carbon, c.bridge, true)));
    audio.bondForm();
  };

  /** Chlorophyll: the metal lands in the middle of the ring and bonds to all four nitrogens. */
  const seatMetal = (metal: string, onto: string) => {
    const seats = metalSeats(scene, metal, onto);
    if (!seats) return say(t("parts.metal"));
    const around = [...seats.keys()].map((id) => atomOf(scene, id)!);
    const middle = {
      x: around.reduce((sum, a) => sum + a.x, 0) / around.length,
      y: around.reduce((sum, a) => sum + a.y, 0) / around.length,
    };
    commit({
      atoms: scene.atoms.map((a) => (a.id === metal ? { ...a, ...middle } : a)),
      bonds: [...scene.bonds, ...[...seats].map(([id, type]) => single(metal, id, type))],
    });
    audio.bondIonic();
  };

  /** Joins two atoms with a single bond, or strengthens the bond they already share. */
  const join = (from: string, to: string) => {
    store().setSelectedAtom(null);
    const existing = bondBetween(scene, from, to);
    if (mission.condense) return linkUnits(from, to);
    if (existing) {
      const options = choices(scene, existing);
      const next = options[options.indexOf(existing.bondType) + 1];
      return next ? setBond(existing, next) : say(t("parts.strongest"));
    }
    if (isMetal(scene, from)) return seatMetal(from, to);
    if (isMetal(scene, to)) return seatMetal(to, from);
    const full = fullAtom(scene, from, to);
    if (full) {
      const { elementId } = atomOf(scene, full)!;
      return store().showFeedback(t("parts.full", { element: elementName(elementId), bonds: valence(elementId) }), "error");
    }
    const next = { atoms: scene.atoms, bonds: [...scene.bonds, single(from, to)] };
    commit(moveTo(next, layoutJoin(next, from, to)));
    audio.bondForm();
  };

  const tapAtom = (id: string) => {
    if (!selectedAtomId) store().setSelectedAtom(id);
    else if (selectedAtomId === id) store().setSelectedAtom(null);
    else join(selectedAtomId, id);
  };

  const cut = (bond: SceneBond) => {
    const gone = new Set(cutWith(scene, bond).map((b) => b.id));
    audio.uiClick();
    commit({ atoms: scene.atoms, bonds: scene.bonds.filter((b) => !gone.has(b.id)) });
  };

  const check = () => {
    audio.uiClick();
    const result = checkParts(scene, target);
    if (result.kind === "correct") {
      clearHelp();
      store().setSelectedAtom(null);
      store().setSelectedBond(null);
      onSolved();
      return;
    }
    const outcome: Record<typeof result.kind, AttemptOutcome> = {
      empty: "no-atoms", separate: "unbonded-atoms", "wrong-formula": "wrong-atom-counts",
      "wrong-hydrogens": "incomplete-valence", isomer: "wrong-structure",
    };
    const message = {
      empty: () => t("parts.empty"),
      separate: () => t("parts.separate", result),
      "wrong-formula": () => t("parts.formula", result),
      "wrong-hydrogens": () => t("parts.hydrogens", result),
      isomer: () => t("parts.isomer", { name: targetName }),
    };
    store().dismissHint();
    store().recordAttempt(outcome[result.kind]);
    store().showFeedback(message[result.kind](), "error");
  };

  const bond = scene.bonds.find((b) => b.id === selectedBondId);
  const atom = selectedAtomId ? atomOf(scene, selectedAtomId) : undefined;
  const waters = mission.condense ? scene.atoms.filter((a) => a.elementId === "C").length / 6 - pieces(scene).length : 0;
  const pill = "px-4 py-2.5 rounded-xl font-semibold text-sm touch-target border-2 transition-colors";

  return (
    <>
      <AdvancedShell
        mission={mission}
        started={scene.atoms.length > 0}
        briefOnBench
        onUndo={store().undo}
        onReset={store().resetScene}
        top={
          <div className="flex flex-wrap items-center gap-2">
            <Formula title={t("parts.goal")} text={goal} />
            <Formula title={t("parts.yours")} text={yours || "–"} match={yours === goal} />
            {waters > 0 && <p role="status" className="basis-full font-semibold text-sm text-sky-700 px-1">{t("parts.water", { waters })}</p>}
          </div>
        }
        controls={
          <>
            <div className="flex items-center gap-2 overflow-x-auto min-h-[100px] py-1">
              {bond ? (
                <>
                  {choices(scene, bond).map((type) => (
                    <button
                      key={type}
                      onClick={() => setBond(bond, type)}
                      aria-pressed={type === bond.bondType}
                      className={`${pill} ${type === bond.bondType ? "bg-primary border-primary text-white" : "bg-white border-slate-300 hover:border-primary"}`}
                    >
                      {t(`parts.${type.replace("covalent-", "")}`)}
                    </button>
                  ))}
                  <button onClick={() => cut(bond)} className={`${pill} flex items-center gap-2 bg-white border-slate-300 hover:border-red-500 hover:text-red-700`}>
                    <Scissors className="w-4 h-4" /> {t("parts.cut")}
                  </button>
                </>
              ) : atom ? (
                <>
                  {!mission.condense && (
                    <button
                      onClick={() => {
                        audio.uiClick();
                        commit({
                          atoms: scene.atoms.filter((a) => a.id !== atom.id),
                          bonds: scene.bonds.filter((b) => b.atomAId !== atom.id && b.atomBId !== atom.id),
                        });
                      }}
                      className={`${pill} flex items-center gap-2 bg-white border-slate-300 hover:border-red-500 hover:text-red-700`}
                    >
                      <Trash2 className="w-4 h-4" /> {t("parts.remove")}
                    </button>
                  )}
                  <p className="text-sm text-slate-600">{t("parts.join_tip")}</p>
                </>
              ) : (
                tray.map((part) => {
                  const name =
                    part.nodes.length === 1 ? elementName(part.nodes[0]) : t(`content.parts.${part.partId}`, { defaultValue: part.name });
                  return (
                    <button
                      key={part.partId}
                      onClick={() => add(part)}
                      disabled={done}
                      aria-label={t("parts.add_aria", { name })}
                      className="shrink-0 flex flex-col items-center gap-1 px-2.5 py-1.5 rounded-2xl bg-white border-2 border-primary hover:bg-sky-50 transition-colors"
                    >
                      <PartDrawing part={part} elements={content.elements} />
                      <span className="text-xs font-semibold">{name}</span>
                    </button>
                  );
                })
              )}
            </div>
            <div className="flex items-center justify-between gap-2">
              <button
                onClick={() => { audio.uiClick(); setShow3D(true); }}
                className="flex items-center gap-2 px-4 py-2.5 rounded-xl text-sm font-medium bg-sky-100 text-sky-700 hover:bg-sky-200 transition-colors touch-target"
              >
                <Box className="w-5 h-5" /> {t("game.view_3d")}
              </button>
              <button
                onClick={check}
                disabled={done}
                className="flex items-center gap-2 px-6 py-3 rounded-xl bg-primary text-white font-semibold hover:bg-primary-hover disabled:opacity-50 transition-colors touch-target"
              >
                <CheckCircle className="w-5 h-5" /> {t("game.check")}
              </button>
            </div>
          </>
        }
      >
        <div className="absolute inset-0 rounded-3xl bg-green-50 border border-green-200 overflow-hidden">
          <PartsBench
            scene={scene}
            elements={content.elements}
            selectedAtomId={selectedAtomId}
            selectedBondId={selectedBondId}
            onJoin={(a, b) => !done && join(a, b)}
            onAtomTap={(id) => !done && tapAtom(id)}
            // Linked sugars come apart only with Undo: cutting would need the water back.
            onBondTap={(id) => !done && !mission.condense && store().setSelectedBond(id === selectedBondId ? null : id)}
            onBackgroundTap={() => {
              store().setSelectedAtom(null);
              store().setSelectedBond(null);
            }}
          />
        </div>
      </AdvancedShell>
      {show3D && (
        <Molecule3DModal molecules={[{ ...target, displayName: targetName }]} elements={content.elements} onClose={() => setShow3D(false)} />
      )}
    </>
  );
}

/** The goal next to what is on the bench now: the count to aim for, without saying how it is joined. */
function Formula({ title, text, match = false }: { title: string; text: string; match?: boolean }) {
  return (
    <div className={`flex-1 px-3 py-1.5 rounded-xl ${match ? "bg-primary text-white" : "bg-slate-200 text-slate-800"}`}>
      <p className="text-xs font-medium">{title}</p>
      <p className="text-lg font-bold leading-tight">{text}</p>
    </div>
  );
}

/** A tray card with the piece drawn as it will appear, hydrogens included. */
function PartDrawing({ part, elements }: { part: MoleculePart; elements: Element[] }) {
  const lone = part.nodes.length === 1;
  const [w, h] = [lone ? 60 : 88, 54];
  const { scene, at, scale } = useMemo(() => {
    let n = 0;
    const made = spawn(part, () => 0, () => `${part.partId}${n++}`);
    return { scene: made, ...arrange(made, w - 4, h - 4, 1.05) };
  }, [part, w, h]);
  const symbolOf = (id: string) => atomOf(scene, id)!.elementId;
  return (
    <svg width={w} height={h} aria-hidden="true">
      <g transform={`translate(2 2) scale(${scale})`}>
        {scene.bonds.map((b) => (
          <BondDrawing key={b.id} from={at.get(b.atomAId)!} to={at.get(b.atomBId)!} type={b.bondType} colors={bondColors(elements, b, symbolOf)} />
        ))}
        {scene.atoms.map((a) => (
          <g key={a.id} transform={`translate(${at.get(a.id)!.x} ${at.get(a.id)!.y})`}>
            {/* A lone atom shows just its letter: "CH₄" would suggest adding methane. */}
            <AtomDrawing label={lone ? a.elementId : label(scene, a.id)} color={elementColor(elements, a.elementId)} />
          </g>
        ))}
      </g>
    </svg>
  );
}
