package com.sparklab.engine.content

import com.sparklab.engine.model.BadgeDefinition
import com.sparklab.engine.model.BondRule
import com.sparklab.engine.model.Element
import com.sparklab.engine.model.LocalizedString
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.Reaction
import com.sparklab.engine.model.World
import com.sparklab.engine.model.WorldMasteryCheck

/** All authored content. Port of `ContentBundle` in src/data/loader.ts. */
data class ContentBundle(
    val elements: List<Element>,
    val bondRules: List<BondRule>,
    val molecules: List<Molecule>,
    val reactions: List<Reaction>,
    val missions: List<Mission>,
    val worlds: List<World>,
    val strings: List<LocalizedString>,
    val badges: List<BadgeDefinition>,
    val masteryChecks: List<WorldMasteryCheck>,
    /** Targets of the advanced missions. Kept apart from [molecules] so the sandbox and the children's missions don't see them. */
    val advancedMolecules: List<Molecule> = emptyList(),
    val parts: List<MoleculePart> = emptyList(),
) {
    private val elementsBySymbol by lazy { elements.associateBy { it.symbol } }
    private val elementsByNumber by lazy { elements.associateBy { it.atomicNumber } }
    private val moleculesById by lazy { (molecules + advancedMolecules).associateBy { it.moleculeId } }
    private val partsById by lazy { parts.associateBy { it.partId } }
    private val missionsById by lazy { missions.associateBy { it.missionId } }
    private val worldsById by lazy { worlds.associateBy { it.worldId } }
    private val reactionsById by lazy { reactions.associateBy { it.reactionId } }

    fun elementBySymbol(symbol: String): Element? = elementsBySymbol[symbol]
    fun elementByAtomicNumber(n: Int): Element? = elementsByNumber[n]
    fun moleculeById(id: String): Molecule? = moleculesById[id]
    fun partById(id: String): MoleculePart? = partsById[id]
    fun missionById(id: String): Mission? = missionsById[id]
    fun worldById(id: String): World? = worldsById[id]
    fun reactionById(id: String): Reaction? = reactionsById[id]
    fun masteryCheckFor(worldId: String): WorldMasteryCheck? = masteryChecks.firstOrNull { it.worldId == worldId }

    /** Port of `getString`: falls back to the key itself when missing. */
    fun string(key: String, locale: String = "en"): String =
        strings.firstOrNull { it.stringKey == key && it.locale == locale }?.text ?: key

    /** Missions of a world in authored order. */
    fun missionsFor(worldId: String): List<Mission> =
        worldById(worldId)?.missionIds?.mapNotNull(::missionById).orEmpty()
}

/**
 * Port of `getBondRulesForPair`: every authored rule for the pair, in either
 * order. Age band is deliberately NOT used for selection (see the web
 * comment: band filtering hid valid alternatives such as O=O for 11–14).
 * Rule choice happens in the bond validator.
 */
fun bondRulesForPair(rules: List<BondRule>, a: String, b: String): List<BondRule> =
    rules.filter { (it.atomA == a && it.atomB == b) || (it.atomA == b && it.atomB == a) }
