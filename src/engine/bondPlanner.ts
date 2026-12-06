import type { AgeBand, BondRule, BondType, Element, SceneBond, SceneState } from "@/types";
import { countBondOrder, getBondsForAtom, validateBond } from "./bond";

/** What should happen when the player connects two atoms. */
export type BondPlan =
  | { kind: "create"; bondType: BondType }
  // Replace `existing` with a stronger bond (as remove + add, so undo stays symmetric).
  | { kind: "upgrade"; existing: SceneBond; bondType: BondType }
  // Already bonded and no stronger rule fits.
  | { kind: "already-strongest"; existing: SceneBond }
  // No rule for the pair, or no valence left. English, like the other engine texts.
  | { kind: "refused"; explanation: string };

const ORDER: Record<BondType, number> = {
  "covalent-single": 1,
  ionic: 1,
  "covalent-double": 2,
  "covalent-triple": 3,
};

/**
 * The bond decision for "connect atom A to atom B", lifted out of the tap
 * handler in game/PixiApp.tsx so every way of bonding uses the same rules
 * (the Android app has the identical `planBond`; both run the
 * `planBond` golden fixtures).
 *
 *  - Already bonded → upgrade gesture: count valence without that bond,
 *    ask validateBond for the best rule INCLUDING upgradeOnly rules (C≡O),
 *    and upgrade only if it's strictly stronger.
 *  - Otherwise → validateBond with existing valence; refuse when invalid.
 */
export function planBond(
  rules: BondRule[],
  elements: Element[],
  ageBand: AgeBand,
  scene: Pick<SceneState, "atoms" | "bonds">,
  atomAId: string,
  atomBId: string
): BondPlan {
  const atomA = scene.atoms.find((a) => a.id === atomAId);
  const atomB = scene.atoms.find((a) => a.id === atomBId);
  if (!atomA || !atomB || atomAId === atomBId) {
    return { kind: "refused", explanation: "Atom not found." };
  }
  const elementA = elements.find((e) => e.symbol === atomA.elementId);
  const elementB = elements.find((e) => e.symbol === atomB.elementId);
  if (!elementA) return { kind: "refused", explanation: `Unknown element ${atomA.elementId}.` };
  if (!elementB) return { kind: "refused", explanation: `Unknown element ${atomB.elementId}.` };

  const existing = scene.bonds.find(
    (b) =>
      (b.atomAId === atomAId && b.atomBId === atomBId) ||
      (b.atomAId === atomBId && b.atomBId === atomAId)
  );
  if (existing) {
    const others = scene.bonds.filter((b) => b.id !== existing.id);
    const result = validateBond(
      rules,
      elementA,
      elementB,
      ageBand,
      countBondOrder(getBondsForAtom(atomAId, others)),
      countBondOrder(getBondsForAtom(atomBId, others)),
      true
    );
    if (result.valid && result.bondType && ORDER[result.bondType] > ORDER[existing.bondType]) {
      return { kind: "upgrade", existing, bondType: result.bondType };
    }
    return { kind: "already-strongest", existing };
  }

  const result = validateBond(
    rules,
    elementA,
    elementB,
    ageBand,
    countBondOrder(getBondsForAtom(atomAId, scene.bonds)),
    countBondOrder(getBondsForAtom(atomBId, scene.bonds))
  );
  return result.valid && result.bondType
    ? { kind: "create", bondType: result.bondType }
    : { kind: "refused", explanation: result.explanation };
}
