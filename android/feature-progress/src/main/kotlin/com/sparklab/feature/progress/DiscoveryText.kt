package com.sparklab.feature.progress

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sparklab.core.ui.R
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.game.CheckMessage
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.explanationText
import com.sparklab.engine.model.Discovery
import com.sparklab.engine.model.DiscoveryKind

data class DiscoveryText(val label: String, val explanation: String)

/**
 * A notebook entry in the current language. The stored text is whatever
 * language was on when it was discovered, so it's looked up again from the
 * content, and only used when the content no longer has the entry.
 */
@Composable
fun discoveryText(d: Discovery, content: ContentBundle?): DiscoveryText {
    val stored = DiscoveryText(d.label, d.explanation)
    if (content == null) return stored
    return when (d.kind) {
        DiscoveryKind.SANDBOX_MOLECULE -> content.moleculeById(d.refId)?.let { m ->
            DiscoveryText(m.displayName, stringResource(R.string.android_built_molecule, m.displayName))
        }
        DiscoveryKind.MISSION_COMPLETE -> content.missionById(d.refId)?.let { m ->
            DiscoveryText(m.title, MissionValidator.successMessage(m)?.let { successText(it, content) } ?: d.explanation)
        }
        DiscoveryKind.FIRST_ELEMENT_BUILT -> null
    } ?: stored
}

@Composable
private fun successText(message: CheckMessage, content: ContentBundle): String? = when (message) {
    is CheckMessage.ContentExplanations -> content.explanationText(message.keys) ?: successText(message.fallback, content)
    CheckMessage.GreatJob -> stringResource(R.string.game_great_job)
    CheckMessage.BuildAtomSuccess -> stringResource(R.string.game_build_atom_success)
    CheckMessage.CountAtomsSuccess -> stringResource(R.string.game_count_atoms_success)
    else -> null
}
