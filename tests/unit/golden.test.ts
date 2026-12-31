// Shared golden fixtures: the same JSON cases run here and in the Android
// app's JUnit suite (android/engine/.../GoldenFixturesTest.kt), both
// against the real content in public/data. A case failing on one platform
// only means the engines have drifted. See tests/fixtures/engine/README.md.
import { describe, expect, it } from "vitest";
import { readFileSync, readdirSync } from "node:fs";
import { resolve } from "node:path";
import { buildAtom } from "@/engine/atom";
import { validateBond } from "@/engine/bond";
import {
  validateSceneMolecule,
  validateSceneMolecules,
  validateTargetMolecule,
} from "@/engine/molecule";
import { validateReactionMission } from "@/engine/reaction";
import { calculateScore } from "@/engine/scoring";
import { analyzeAttempt, generateAdaptiveHint } from "@/engine/hints";
import { evaluateBadges } from "@/engine/badges";
import { planBond } from "@/engine/bondPlanner";
import { checkParts, isGroup, misplaced } from "@/engine/partsBuilder";
import type {
  AttemptOutcome,
  BadgeDefinition,
  BondRule,
  BondType,
  Element,
  Mission,
  Molecule,
  Reaction,
  SceneAtom,
  SceneBond,
} from "@/types";

const dataDir = resolve(__dirname, "../../public/data");
const fixturesDir = resolve(__dirname, "../fixtures/engine");
const load = <T,>(file: string): T =>
  JSON.parse(readFileSync(resolve(dataDir, file), "utf8")) as T;

const elements = load<Element[]>("elements.json");
const bondRules = load<BondRule[]>("bond_rules.json");
const molecules = load<Molecule[]>("molecules.json");
const reactions = load<Reaction[]>("reactions.json");
const advanced = load<{ missions: Mission[]; molecules: Molecule[] }>("advanced.json");
const missions = [...load<Mission[]>("missions.json"), ...advanced.missions];
const badges = load<BadgeDefinition[]>("badges.json");

type CompactAtom = [string, string, number, number, ("reactants" | "products")?];
type CompactBond = [string, string, BondType];
interface CompactScene {
  atoms: CompactAtom[];
  bonds: CompactBond[];
}
interface GoldenCase {
  name: string;
  fn: string;
  input: Record<string, unknown>;
  expect: Record<string, unknown>;
}

function element(symbol: string): Element {
  const el = elements.find((e) => e.symbol === symbol);
  if (!el) throw new Error(`unknown element ${symbol}`);
  return el;
}

function mission(id: string): Mission {
  const m = missions.find((x) => x.missionId === id);
  if (!m) throw new Error(`unknown mission ${id}`);
  return m;
}

function scene(s: CompactScene): { atoms: SceneAtom[]; bonds: SceneBond[] } {
  return {
    atoms: s.atoms.map(([id, symbol, x, y, side]) => {
      const z = isGroup(symbol) ? 0 : element(symbol).atomicNumber;
      const atom: SceneAtom = { id, elementId: symbol, x, y, protons: z, neutrons: 0, electrons: z };
      if (side) atom.side = side;
      return atom;
    }),
    bonds: s.bonds.map(([a, b, bondType], i) => ({ id: `b${i}`, atomAId: a, atomBId: b, bondType })),
  };
}

/** Runs one case and projects the result onto the documented keys. */
function run(c: GoldenCase): Record<string, unknown> {
  const i = c.input as Record<string, never>;
  switch (c.fn) {
    case "validateBond": {
      const r = validateBond(bondRules, element(i.a), element(i.b), "8-10", i.existingA, i.existingB, i.includeUpgradeOnly ?? false);
      return { valid: r.valid, bondType: r.bondType, formalChargeA: r.formalChargeA, formalChargeB: r.formalChargeB, explanation: r.explanation };
    }
    case "validateSceneMolecule": {
      const s = scene(i.scene);
      return { ...validateSceneMolecule(molecules, s.atoms, s.bonds) };
    }
    case "validateTargetMolecule": {
      const s = scene(i.scene);
      return { ...validateTargetMolecule(molecules, i.target, s.atoms, s.bonds) };
    }
    case "validateSceneMolecules": {
      const s = scene(i.scene);
      return { ...validateSceneMolecules(molecules, i.required, s.atoms, s.bonds) };
    }
    case "validateReactionMission": {
      const s = scene(i.scene);
      const reaction = reactions.find((r) => r.reactionId === i.reactionId);
      if (!reaction) throw new Error(`unknown reaction ${i.reactionId}`);
      const r = validateReactionMission(reaction, molecules, s.atoms, s.bonds, i.centerX);
      return { success: r.success, conserved: r.conservation.conserved, productsValid: r.productsValid, reactantsValid: r.reactantsValid, explanation: r.explanation };
    }
    case "calculateScore":
      return { ...calculateScore(i.missionCorrect, i.hintsUsed, i.explanationCorrect, i.attempts) };
    case "buildAtom": {
      const r = buildAtom(elements, i.protons, i.neutrons, i.electrons);
      return { symbol: r.element.symbol, charge: r.charge, massNumber: r.massNumber, isValid: r.isValid };
    }
    case "analyzeAttempt": {
      const s = scene(i.scene);
      const r = analyzeAttempt({ mission: mission(i.missionId), ...s, molecules, elements, reactions });
      return { outcome: r.outcome, detail: r.detail ?? null, highlightAtomIds: r.highlightAtomIds };
    }
    case "generateAdaptiveHint": {
      const s = scene(i.scene);
      const attempts = (i.attempts as AttemptOutcome[]).map((outcome, n) => ({ timestamp: n, outcome }));
      const r = generateAdaptiveHint({ mission: mission(i.missionId), ...s, molecules, elements, reactions }, i.hintsUsed, attempts);
      return { tier: r.tier, action: r.action, text: r.text };
    }
    case "evaluateBadges": {
      const progress = (i.progress as [string, number][]).map(([missionId, stars]) => ({
        profileId: "p", missionId, stars, completedAt: stars > 0 ? 1 : null, attempts: 1, bestIndependenceScore: 1,
      }));
      const earned = evaluateBadges(badges, {
        justCompleted: i.justCompleted ? mission(i.justCompleted) : null,
        starsEarned: i.starsEarned,
        hintsUsed: i.hintsUsed,
        matchedMoleculeId: i.matchedMoleculeId,
        allProgress: progress,
        allMissions: missions,
        allDiscoveries: [],
        alreadyEarned: (i.alreadyEarned as string[]).map((badgeId) => ({ profileId: "p", badgeId, earnedAt: 0 })),
      });
      return { badgeIds: earned.map((b) => b.badgeId) };
    }
    case "planBond": {
      const s = scene(i.scene);
      const p = planBond(bondRules, elements, "8-10", s, i.a, i.b);
      return {
        kind: p.kind,
        bondType: p.kind === "create" || p.kind === "upgrade" ? p.bondType : null,
        explanation: p.kind === "refused" ? p.explanation : null,
      };
    }
    case "checkParts": {
      const target = mission(i.missionId).allowedMolecules[0];
      const r = checkParts(scene(i.scene), advanced.molecules.find((m) => m.moleculeId === target)!);
      return { ...r };
    }
    case "misplaced":
      return { moleculeIds: misplaced(mission(i.missionId), new Map(i.answers as [string, number][])) };
    default:
      throw new Error(`fixture uses unknown fn "${c.fn}"`);
  }
}

const files = readdirSync(fixturesDir).filter((f) => f.endsWith(".json")).sort();

describe("golden fixtures", () => {
  it("found fixture files", () => {
    expect(files.length).toBeGreaterThan(0);
  });

  for (const file of files) {
    const cases = JSON.parse(readFileSync(resolve(fixturesDir, file), "utf8")) as GoldenCase[];
    describe(file, () => {
      for (const c of cases) {
        it(c.name, () => {
          const actual = run(c);
          // GOLDEN_PRINT=1 prints actual results, handy when writing a new case.
          if (process.env.GOLDEN_PRINT) console.log(`${file} / ${c.name}:`, JSON.stringify(actual));
          for (const [key, want] of Object.entries(c.expect)) {
            expect(actual, `unknown result key "${key}"`).toHaveProperty(key);
            expect(actual[key], key).toEqual(want);
          }
        });
      }
    });
  }
});
