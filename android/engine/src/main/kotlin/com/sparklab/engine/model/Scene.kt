package com.sparklab.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ============================================================================
// Runtime game state. Port of "Runtime Game State" in src/types/index.ts.
// The scene is an immutable value; every edit produces a new SceneState.
// ============================================================================

@Serializable
enum class ReactionSide { @SerialName("reactants") REACTANTS, @SerialName("products") PRODUCTS }

@Serializable
data class SceneAtom(
    val id: String,
    val elementId: String,
    val x: Float,
    val y: Float,
    val protons: Int,
    val neutrons: Int,
    val electrons: Int,
    /**
     * Reaction-mission side, stamped by the side-aware spawn buttons and by
     * dragging across the midline. Null outside reaction missions; consumers
     * fall back to a position-based partition when missing.
     */
    val side: ReactionSide? = null,
    /** Position number of an atom that came with a ready-made part (advanced missions). */
    val tag: String? = null,
)

@Serializable
data class SceneBond(
    val id: String,
    val atomAId: String,
    val atomBId: String,
    val bondType: BondType,
)

@Serializable
data class SceneState(
    val atoms: List<SceneAtom> = emptyList(),
    val bonds: List<SceneBond> = emptyList(),
    /** Element symbol → count available. */
    val inventory: Map<String, Int> = emptyMap(),
) {
    fun atom(id: String): SceneAtom? = atoms.firstOrNull { it.id == id }
    fun bondsOf(atomId: String): List<SceneBond> = bonds.filter { it.atomAId == atomId || it.atomBId == atomId }

    companion object {
        val EMPTY = SceneState()
    }
}

@Serializable
enum class AttemptOutcome {
    @SerialName("success") SUCCESS,
    @SerialName("no-atoms") NO_ATOMS,
    @SerialName("wrong-atom-counts") WRONG_ATOM_COUNTS,
    @SerialName("missing-element") MISSING_ELEMENT,
    @SerialName("extra-element") EXTRA_ELEMENT,
    @SerialName("unbonded-atoms") UNBONDED_ATOMS,
    @SerialName("incomplete-valence") INCOMPLETE_VALENCE,
    @SerialName("wrong-structure") WRONG_STRUCTURE,
    @SerialName("unbalanced-reaction") UNBALANCED_REACTION,
    @SerialName("wrong-element-built") WRONG_ELEMENT_BUILT,
    @SerialName("other") OTHER,
}

@Serializable
data class AttemptRecord(
    val timestamp: Long,
    val outcome: AttemptOutcome,
    val detail: String? = null,
)

@Serializable
data class HintState(
    val hintsUsed: Int = 0,
    val lastHintTier: Int = 0,
    val cooldownEnd: Long? = null,
    /** Per-mission attempt history; drives adaptive hint content. */
    val attempts: List<AttemptRecord> = emptyList(),
)

@Serializable
data class ScoreState(
    val stars: Int = 0,
    val correctness: Boolean = false,
    /** 0–1, based on hint usage. */
    val independenceScore: Double = 0.0,
    val explanationCorrect: Boolean? = null,
    val attempts: Int = 0,
    val startTime: Long,
    val endTime: Long? = null,
)
