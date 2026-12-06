package com.sparklab.engine.content

import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.Mission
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
        /** No translations: everything falls back to the content JSON (English). */
        val NONE = ContentLocalizer(null)

        fun fromTranslationJson(text: String): ContentLocalizer =
            ContentLocalizer(Json.parseToJsonElement(text).jsonObject["content"] as? JsonObject)
    }
}
