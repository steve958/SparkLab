package com.sparklab.feature.game

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.model.AttemptRecord
import com.sparklab.engine.model.BadgeDefinition
import com.sparklab.engine.model.ExplanationQuiz
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.Mission

/** Text that is either a string resource (localized) or engine/content text (English, as on the web). */
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plain(val text: String) : UiText

    @Composable
    fun resolve(): String = when (this) {
        is Res -> stringResource(id, *args.toTypedArray())
        is Plain -> text
    }
}

enum class FeedbackType { SUCCESS, ERROR, INFO }

/** [nonce] makes repeated identical messages re-trigger UI effects. */
data class Feedback(val text: UiText, val type: FeedbackType, val nonce: Long = System.nanoTime())

data class HintUi(val text: UiText, val action: HintAction, val tier: Int, val highlightAtomIds: List<String>)

/** One-shot "no" wiggle on an atom (refused bond, failed check). */
data class Shake(val atomId: String, val nonce: Long = System.nanoTime())

sealed interface ContextTarget {
    val anchor: Offset
    data class Atom(val atomId: String, override val anchor: Offset) : ContextTarget
    data class Bond(val bondId: String, override val anchor: Offset) : ContextTarget
}

data class PendingQuiz(val quiz: ExplanationQuiz, val explanationText: String)

data class Completion(
    val stars: Int,
    val previousBestStars: Int,
    val explanationText: String,
    val nextMissionId: String?,
    val worldId: String,
    val worldPerfect: Int,
    val worldTotal: Int,
    val newBadges: List<BadgeDefinition>,
)

/** A sorting mission: the shuffled pile, and where each card went (molecule id to bin number, in the order sorted). */
data class SortState(val order: List<String>, val answers: Map<String, Int> = emptyMap()) {
    /** The card on top of the pile; null when everything is sorted. */
    val current: String? get() = order.firstOrNull { it !in answers }
}

@Immutable
data class GameUiState(
    val loading: Boolean = true,
    val mission: Mission? = null,
    val missionNotFound: Boolean = false,
    val history: SceneHistory = SceneHistory(),
    val selectedAtomId: String? = null,
    val selectedBondId: String? = null,
    val reactionMode: Boolean = false,
    /** Set in sorting missions only. */
    val sort: SortState? = null,
    /** Ids of atoms that would / wouldn't bond with the selection (green / red rings). */
    val connectionHints: Map<String, Boolean> = emptyMap(),
    val hintsUsed: Int = 0,
    val attempts: List<AttemptRecord> = emptyList(),
    val hint: HintUi? = null,
    val feedback: Feedback? = null,
    val shake: Shake? = null,
    val contextMenu: ContextTarget? = null,
    val quiz: PendingQuiz? = null,
    val completion: Completion? = null,
    /** No profile selected: play works, but nothing is saved. */
    val isGuest: Boolean = true,
    /** The player hasn't finished onboarding: show the first-run coachmark (web OnboardingCoachmark). */
    val onboarding: Boolean = false,
    val coachmarkDismissed: Boolean = false,
    /** Free play (web /sandbox): every element, Save instead of Hint/Check. */
    val sandbox: Boolean = false,
    /** The element-details sheet is open for the selected atom (web AtomDetailsModal). */
    val elementDetailsOpen: Boolean = false,
    /** The 3D viewer of the target molecules is open (web GameHUD "View 3D"). */
    val viewer3dOpen: Boolean = false,
)
