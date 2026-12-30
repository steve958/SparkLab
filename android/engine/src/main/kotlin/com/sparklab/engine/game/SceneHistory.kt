package com.sparklab.engine.game

import com.sparklab.engine.model.ReactionSide
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Undoable scene edits. A typed replacement for the web's untyped
 * `UndoCommand { type, payload, inverse }` in src/store/gameStore.ts, with
 * the same semantics:
 *  - every new command clears the redo stack;
 *  - removing an atom also removes, and on undo restores, its bonds.
 *
 * Note: serialized save slots are therefore NOT byte-compatible with the
 * web's saves; that only matters if save slots are ever synced.
 */
@Serializable
sealed interface SceneCommand {
    fun apply(scene: SceneState): SceneState
    fun revert(scene: SceneState): SceneState

    @Serializable @SerialName("add-atom")
    data class AddAtom(val atom: SceneAtom) : SceneCommand {
        override fun apply(scene: SceneState) = scene.copy(atoms = scene.atoms + atom)
        override fun revert(scene: SceneState) = scene.copy(
            atoms = scene.atoms.filterNot { it.id == atom.id },
            bonds = scene.bonds.filterNot { it.atomAId == atom.id || it.atomBId == atom.id },
        )
    }

    @Serializable @SerialName("remove-atom")
    data class RemoveAtom(val atom: SceneAtom, val bonds: List<SceneBond>) : SceneCommand {
        override fun apply(scene: SceneState) = scene.copy(
            atoms = scene.atoms.filterNot { it.id == atom.id },
            bonds = scene.bonds.filterNot { it.atomAId == atom.id || it.atomBId == atom.id },
        )
        override fun revert(scene: SceneState) = scene.copy(atoms = scene.atoms + atom, bonds = scene.bonds + bonds)
    }

    /**
     * A drag. In reaction missions it can also move the atom across the
     * midline; [fromSide]/[toSide] then record the side change so undo
     * restores it (the web doesn't undo side stamps).
     */
    @Serializable @SerialName("move-atom")
    data class MoveAtom(
        val atomId: String,
        val fromX: Float,
        val fromY: Float,
        val toX: Float,
        val toY: Float,
        val fromSide: ReactionSide? = null,
        val toSide: ReactionSide? = null,
    ) : SceneCommand {
        override fun apply(scene: SceneState) = scene.moveTo(atomId, toX, toY, toSide)
        override fun revert(scene: SceneState) = scene.moveTo(atomId, fromX, fromY, fromSide)
    }

    @Serializable @SerialName("add-bond")
    data class AddBond(val bond: SceneBond) : SceneCommand {
        override fun apply(scene: SceneState) = scene.copy(bonds = scene.bonds + bond)
        override fun revert(scene: SceneState) = scene.copy(bonds = scene.bonds.filterNot { it.id == bond.id })
    }

    @Serializable @SerialName("remove-bond")
    data class RemoveBond(val bond: SceneBond) : SceneCommand {
        override fun apply(scene: SceneState) = scene.copy(bonds = scene.bonds.filterNot { it.id == bond.id })
        override fun revert(scene: SceneState) = scene.copy(bonds = scene.bonds + bond)
    }

    /** Several edits that undo and redo as one step (the reaction chamber: a whole molecule, the spark, one swipe). */
    @Serializable @SerialName("batch")
    data class Batch(val commands: List<SceneCommand>) : SceneCommand {
        override fun apply(scene: SceneState) = commands.fold(scene) { s, c -> c.apply(s) }
        override fun revert(scene: SceneState) = commands.foldRight(scene) { c, s -> c.revert(s) }
    }
}

private fun SceneState.moveTo(atomId: String, x: Float, y: Float, side: ReactionSide?) =
    copy(atoms = atoms.map { if (it.id == atomId) it.copy(x = x, y = y, side = side ?: it.side) else it })

/** Immutable scene + undo/redo stacks. */
@Serializable
data class SceneHistory(
    val scene: SceneState = SceneState.EMPTY,
    val undoStack: List<SceneCommand> = emptyList(),
    val redoStack: List<SceneCommand> = emptyList(),
) {
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun execute(command: SceneCommand) = SceneHistory(
        scene = command.apply(scene),
        undoStack = undoStack + command,
        redoStack = emptyList(),
    )

    fun undo(): SceneHistory {
        val last = undoStack.lastOrNull() ?: return this
        return SceneHistory(last.revert(scene), undoStack.dropLast(1), listOf(last) + redoStack)
    }

    fun redo(): SceneHistory {
        val next = redoStack.firstOrNull() ?: return this
        return SceneHistory(next.apply(scene), undoStack + next, redoStack.drop(1))
    }

    /** Helpers mirroring the gameStore actions; no-ops when the target is missing. */
    fun addAtom(atom: SceneAtom) = execute(SceneCommand.AddAtom(atom))

    fun removeAtom(atomId: String): SceneHistory {
        val atom = scene.atom(atomId) ?: return this
        return execute(SceneCommand.RemoveAtom(atom, scene.bondsOf(atomId)))
    }

    /** [side] = new reaction side, or null to keep the current one. */
    fun moveAtom(atomId: String, x: Float, y: Float, side: ReactionSide? = null): SceneHistory {
        val atom = scene.atom(atomId) ?: return this
        val sideChange = side != null && side != atom.side
        return execute(
            SceneCommand.MoveAtom(
                atomId, atom.x, atom.y, x, y,
                fromSide = if (sideChange) atom.side else null,
                toSide = if (sideChange) side else null,
            ),
        )
    }

    /** Ignores a duplicate bond between the same two atoms (web gameStore does the same). */
    fun addBondIfNew(bond: SceneBond): SceneHistory =
        if (scene.bonds.any { (it.atomAId == bond.atomAId && it.atomBId == bond.atomBId) || (it.atomAId == bond.atomBId && it.atomBId == bond.atomAId) }) this
        else addBond(bond)

    /** Replaces a bond with a stronger one as remove + add, so undo stays symmetric (as on the web). */
    fun upgradeBond(existing: SceneBond, upgraded: SceneBond): SceneHistory = removeBond(existing.id).addBond(upgraded)

    fun addBond(bond: SceneBond) = execute(SceneCommand.AddBond(bond))

    fun removeBond(bondId: String): SceneHistory {
        val bond = scene.bonds.firstOrNull { it.id == bondId } ?: return this
        return execute(SceneCommand.RemoveBond(bond))
    }
}
