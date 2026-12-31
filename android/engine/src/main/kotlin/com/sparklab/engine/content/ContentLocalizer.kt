package com.sparklab.engine.content

import com.sparklab.engine.model.ExplanationQuiz
import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.Molecule
import com.sparklab.engine.model.World
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Translated authored content (world names, mission titles/briefs, mastery
 * questions). The web keeps these in each locale's translation.json under
 * `content.*` and calls `t("content.missions.<id>.title", { defaultValue })`
 * with the JSON English as the fallback; this mirrors that lookup.
 *
 * UI strings do NOT come from here: they are generated Android resources.
 */
class ContentLocalizer private constructor(private val content: JsonObject?) {

    fun missionTitle(m: Mission) = lookup("missions", m.missionId, "title") ?: m.title
    fun missionBrief(m: Mission) = lookup("missions", m.missionId, "brief") ?: m.brief
    fun worldName(w: World) = lookup("worlds", w.worldId, "name") ?: w.name
    fun worldDescription(w: World) = lookup("worlds", w.worldId, "description") ?: w.description

    fun masteryQuestion(worldId: String, phase: MasteryPhase, index: Int, default: String) =
        lookup("mastery_checks", worldId, phase.key, index.toString(), "question") ?: default

    fun masteryOption(worldId: String, phase: MasteryPhase, index: Int, option: Int, default: String) =
        lookup("mastery_checks", worldId, phase.key, index.toString(), "options", option.toString()) ?: default

    private val MasteryPhase.key get() = if (this == MasteryPhase.PRE) "pre" else "post"

    /**
     * The whole bundle in this language: element, molecule, mission, quiz,
     * badge and explanation texts. Ids and rules are untouched, and anything
     * without a translation stays English. Screens and the engine then use
     * the translated names without knowing about languages.
     */
    fun localize(bundle: ContentBundle): ContentBundle {
        if (content == null) return bundle
        return bundle.copy(
            elements = bundle.elements.map { it.copy(name = lookup("elements", it.symbol) ?: it.name) },
            molecules = bundle.molecules.map(::named),
            advancedMolecules = bundle.advancedMolecules.map(::named),
            parts = bundle.parts.map { it.copy(name = lookup("parts", it.partId) ?: it.name) },
            worlds = bundle.worlds.map { it.copy(name = worldName(it), description = worldDescription(it)) },
            badges = bundle.badges.map {
                it.copy(title = lookup("badges", it.badgeId, "title") ?: it.title, description = lookup("badges", it.badgeId, "description") ?: it.description)
            },
            missions = bundle.missions.map { m ->
                m.copy(title = missionTitle(m), brief = missionBrief(m), explanationQuiz = m.explanationQuiz?.let { quiz(m.missionId, it) },
                    hints = m.hints.mapIndexed { i, hint -> lookup("missions", m.missionId, "hints", "$i") ?: hint },
                    bins = m.bins.mapIndexed { i, bin -> bin.copy(name = lookup("missions", m.missionId, "bins", "$i") ?: bin.name) })
            },
            strings = bundle.strings.map { s ->
                val translated = if (s.stringKey.startsWith(EXPLANATION)) lookup("explanations", s.stringKey.removePrefix(EXPLANATION)) else null
                if (translated == null) s else s.copy(text = translated)
            },
        )
    }

    private fun named(m: Molecule) = m.copy(displayName = lookup("molecules", m.moleculeId) ?: m.displayName)

    /** All or nothing: a half-translated quiz would mix languages. */
    private fun quiz(missionId: String, quiz: ExplanationQuiz): ExplanationQuiz {
        val question = lookup("missions", missionId, "quiz", "question") ?: return quiz
        val options = quiz.options.indices.map { lookup("missions", missionId, "quiz", "options", "$it") ?: return quiz }
        return quiz.copy(question = question, options = options)
    }

    /** An engine message (bond refusal, check result, hint) in this language; unchanged when there is no translation. */
    fun message(english: String): String {
        if (content == null) return english
        val (key, parts) = EngineMessages.parse(english) ?: return english
        return lookup("messages", key)?.let { EngineMessages.fill(it, parts) } ?: english
    }

    /** Walks objects by key and arrays by index, like i18next's dotted keys. */
    private fun lookup(vararg path: String): String? {
        var node: JsonElement = content ?: return null
        for (segment in path) {
            node = when (node) {
                is JsonObject -> node[segment] ?: return null
                is JsonArray -> segment.toIntOrNull()?.let { node.getOrNull(it) } ?: return null
                else -> return null
            }
        }
        return (node as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    }

    companion object {
        private const val EXPLANATION = "explanation_"

        /** No translations: everything falls back to the content JSON (English). */
        val NONE = ContentLocalizer(null)

        fun fromTranslationJson(text: String): ContentLocalizer =
            ContentLocalizer(Json.parseToJsonElement(text).jsonObject["content"] as? JsonObject)
    }
}
