package com.sparklab.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

// ============================================================================
// Authored content models. Port of the content sheets in the web app's
// src/types/index.ts. Field names match the JSON in app/public/data exactly.
// ============================================================================

@Serializable
enum class AgeBand {
    @SerialName("6-7") AGES_6_7,
    @SerialName("8-10") AGES_8_10,
    @SerialName("11-14") AGES_11_14,
    @SerialName("15-16") AGES_15_16,
}

@Serializable
enum class ElementCategory {
    @SerialName("alkali-metal") ALKALI_METAL,
    @SerialName("alkaline-earth-metal") ALKALINE_EARTH_METAL,
    @SerialName("transition-metal") TRANSITION_METAL,
    @SerialName("post-transition-metal") POST_TRANSITION_METAL,
    @SerialName("metalloid") METALLOID,
    @SerialName("nonmetal") NONMETAL,
    @SerialName("halogen") HALOGEN,
    @SerialName("noble-gas") NOBLE_GAS,
    @SerialName("lanthanide") LANTHANIDE,
    @SerialName("actinide") ACTINIDE,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class BondType {
    @SerialName("ionic") IONIC,
    @SerialName("covalent-single") COVALENT_SINGLE,
    @SerialName("covalent-double") COVALENT_DOUBLE,
    @SerialName("covalent-triple") COVALENT_TRIPLE,
}

@Serializable
enum class MissionObjectiveType {
    @SerialName("build-atom") BUILD_ATOM,
    @SerialName("build-molecule") BUILD_MOLECULE,
    @SerialName("run-reaction") RUN_REACTION,
    @SerialName("count-atoms") COUNT_ATOMS,
    @SerialName("sort-classify") SORT_CLASSIFY,
    @SerialName("identify-change") IDENTIFY_CHANGE,
    @SerialName("periodic-pattern") PERIODIC_PATTERN,
}

@Serializable
enum class Block { @SerialName("s") S, @SerialName("p") P, @SerialName("d") D, @SerialName("f") F }

@Serializable
enum class MatterState { @SerialName("solid") SOLID, @SerialName("liquid") LIQUID, @SerialName("gas") GAS }

@Serializable
data class Element(
    val atomicNumber: Int,
    val symbol: String,
    val name: String,
    /** Null for lanthanides/actinides (the web type says number, the data says otherwise). */
    val group: Int? = null,
    val period: Int,
    val block: Block,
    val category: ElementCategory,
    val standardAtomicWeight: Double,
    val stateAtStp: MatterState,
    val shellOccupancy: List<Int>,
    val valenceElectronsMainGroup: Int,
    val commonOxidationStates: List<Int>,
    val electronegativityPauling: Double? = null,
    val colorToken: String,
    val iconAsset: String? = null,
    val unlockWorld: String,
    val factCardKey: String,
    val sourceRef: String,
)

@Serializable
data class BondRule(
    val ruleId: String,
    val ageBand: AgeBand,
    val atomA: String,
    val atomB: String,
    val bondType: BondType,
    val maxOrder: Int,
    val slotCostA: Int,
    val slotCostB: Int,
    val formalChargeDeltaA: Int,
    val formalChargeDeltaB: Int,
    val geometryHint: String? = null,
    val allowedWorlds: List<String>,
    val explanationKey: String,
    /** Only considered by the deliberate bond-upgrade gesture (e.g. C≡O). */
    val upgradeOnly: Boolean = false,
)

@Serializable
data class BondGraph(
    val nodes: List<Node>,
    val edges: List<Edge>,
) {
    @Serializable
    data class Node(val elementId: String, val label: String? = null)

    @Serializable
    data class Edge(val from: Int, val to: Int, val type: BondType)
}

@Serializable
data class Molecule(
    val moleculeId: String,
    val displayName: String,
    val formulaHill: String,
    val ageBand: AgeBand,
    val allowedBondGraph: BondGraph,
    val synonyms: List<String>,
    val difficulty: Int,
    val uses3dTemplate: Boolean,
    val factKey: String,
    /** Flat drawing, one [x, y] per node (advanced molecules; y points down). */
    val coords2d: List<List<Float>>? = null,
    /** Real shape in ångströms, one [x, y, z] per node (advanced molecules). */
    val coords3d: List<List<Double>>? = null,
    /**
     * Other correct ways to draw it, for groups whose double bond can sit in
     * more than one place (histidine's ring, arginine's end): each lists the
     * [from, to, order] bonds that differ.
     */
    val alternateBonds: List<List<List<Int>>> = emptyList(),
    /** Atoms the player handles as one block, such as chlorophyll's long tail. */
    val groups: List<AtomGroup> = emptyList(),
)

/** [symbol] stands in for an element symbol in the scene; [atoms] are the nodes it covers. */
@Serializable
data class AtomGroup(val symbol: String, val atoms: List<Int>)

/**
 * A ready-made piece for the advanced missions, without hydrogens.
 * [bonds] are [from, to, order]; [coords] are in bond lengths, y down.
 */
@Serializable
data class MoleculePart(
    val partId: String,
    val name: String,
    val nodes: List<String>,
    val bonds: List<List<Int>>,
    val coords: List<List<Float>>,
    /** Position numbers shown on some atoms ("4" on a glucose carbon), by node. */
    val tags: Map<Int, String> = emptyMap(),
)

@Serializable
data class ReactantProduct(val moleculeId: String, val coefficient: Int)

@Serializable
data class Reaction(
    val reactionId: String,
    val ageBand: AgeBand,
    val reactants: List<ReactantProduct>,
    val products: List<ReactantProduct>,
    val conditionTags: List<String>,
    val conservationSignature: Map<String, Int>,
    val equationDisplay: String,
    val animationTemplate: String? = null,
    val energyChangeLabel: String? = null,
    val standardsTags: List<String>,
)

@Serializable
data class ExplanationQuiz(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
)

@Serializable
@JsonClassDiscriminator("type")
sealed interface SuccessCondition {
    @Serializable @SerialName("build-atom")
    data class BuildAtom(val targetElement: String, val charge: Int) : SuccessCondition

    @Serializable @SerialName("build-molecule")
    data class BuildMolecule(val targetMoleculeId: String) : SuccessCondition

    @Serializable @SerialName("run-reaction")
    data class RunReaction(val targetReactionId: String) : SuccessCondition

    @Serializable @SerialName("count-atoms")
    data class CountAtoms(val element: String, val count: Int) : SuccessCondition

    @Serializable @SerialName("identify-property")
    data class IdentifyProperty(val property: String, val value: String) : SuccessCondition
}

@Serializable
data class Mission(
    val missionId: String,
    val worldId: String,
    val title: String,
    val brief: String,
    val objectiveType: MissionObjectiveType,
    val allowedElements: List<String>,
    val allowedMolecules: List<String>,
    val successConditions: List<SuccessCondition>,
    val hintSetId: String,
    val estimatedMinutes: Int,
    val standardsTags: List<String>,
    val teacherNotes: String,
    val difficulty: Int,
    val ageBand: AgeBand,
    val prerequisites: List<String>,
    val explanationQuiz: ExplanationQuiz? = null,
    /** Set (maybe empty) for advanced missions, which are built from parts with automatic hydrogens. */
    val parts: List<String>? = null,
    /** Single atoms on offer in an advanced mission; null means every allowed element. */
    val looseElements: List<String>? = null,
    /** Pieces join only by their –OH groups, releasing water (starch). */
    val condense: Boolean = false,
    /** Written hints, mildest first (advanced missions; the others get theirs from the engine). */
    val hints: List<String> = emptyList(),
    /** The groups of a sorting mission. */
    val bins: List<SortBin> = emptyList(),
)

@Serializable
data class SortBin(val name: String, val moleculeIds: List<String>)

@Serializable
data class World(
    val worldId: String,
    val name: String,
    val description: String,
    val ageBand: AgeBand,
    val themeColor: String,
    val unlockRequirements: List<String>,
    val missionIds: List<String>,
)

@Serializable
data class LocalizedString(
    val stringKey: String,
    val locale: String,
    val text: String,
    val voiceoverRef: String? = null,
    val readingLevelBand: AgeBand,
)

@Serializable
data class BadgeDefinition(
    val badgeId: String,
    val title: String,
    val description: String,
    /** Lucide icon name from the web app; map to a Material icon on Android. */
    val icon: String,
    val color: String? = null,
    val trigger: BadgeTrigger,
)

@Serializable
@JsonClassDiscriminator("kind")
sealed interface BadgeTrigger {
    @Serializable @SerialName("first-mission-complete")
    data object FirstMissionComplete : BadgeTrigger

    @Serializable @SerialName("first-molecule")
    data class FirstMolecule(val moleculeId: String) : BadgeTrigger

    @Serializable @SerialName("complete-world")
    data class CompleteWorld(val worldId: String) : BadgeTrigger

    @Serializable @SerialName("no-hint-clear")
    data class NoHintClear(val missionId: String? = null) : BadgeTrigger

    @Serializable @SerialName("perfect-mission")
    data class PerfectMission(val missionId: String? = null) : BadgeTrigger

    @Serializable @SerialName("mission-count")
    data class MissionCount(val count: Int) : BadgeTrigger

    @Serializable @SerialName("elements-discovered")
    data class ElementsDiscovered(val count: Int) : BadgeTrigger
}

@Serializable
data class MasteryQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
)

@Serializable
data class WorldMasteryCheck(
    val worldId: String,
    val pre: List<MasteryQuestion>,
    val post: List<MasteryQuestion>,
)

/** Authored hint tiers. No hint_sets.json exists yet; used by generateHint only. */
@Serializable
data class HintSet(val hintSetId: String, val tiers: List<HintTier>)

@Serializable
data class HintTier(
    val tier: Int,
    val textKey: String,
    val action: HintAction,
    val actionPayload: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
enum class HintAction {
    @SerialName("highlight-atoms") HIGHLIGHT_ATOMS,
    @SerialName("show-bond") SHOW_BOND,
    @SerialName("show-target") SHOW_TARGET,
    @SerialName("explain-concept") EXPLAIN_CONCEPT,
    @SerialName("show-me") SHOW_ME,
}
