import type { ContentBundle } from "@/data/loader";
import { planBond } from "@/engine/bondPlanner";
import { useGameStore } from "@/store/gameStore";
import { useProgressStore } from "@/store/progressStore";

/**
 * Connects two atoms with the same rules and feedback as tapping one atom
 * and then the other in PixiApp: create, upgrade, "already as strong as it
 * can be", or refuse with the engine's explanation. Used by the keyboard
 * "bond to nearest" paths, which used to add a covalent single bond with
 * no checks at all (e.g. H–Na, or a second bond on hydrogen).
 */
export function connectAtoms(content: ContentBundle, atomAId: string, atomBId: string): void {
  const state = useGameStore.getState();
  const ageBand = useProgressStore.getState().currentProfile?.ageBand ?? "8-10";
  const plan = planBond(content.bondRules, content.elements, ageBand, state.scene, atomAId, atomBId);
  switch (plan.kind) {
    case "create":
      state.addBond({ id: crypto.randomUUID(), atomAId, atomBId, bondType: plan.bondType });
      break;
    case "upgrade":
      state.removeBond(plan.existing.id);
      state.addBond({
        id: crypto.randomUUID(),
        atomAId: plan.existing.atomAId,
        atomBId: plan.existing.atomBId,
        bondType: plan.bondType,
      });
      state.showFeedback(`Upgraded to a ${plan.bondType.replace("covalent-", "")} bond.`, "info");
      break;
    case "already-strongest":
      state.showFeedback("This bond is already as strong as it can be.", "info");
      break;
    case "refused":
      state.showFeedback(plan.explanation, "error");
      break;
  }
}
