package com.sparklab.feature.game

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sparklab.content.ContentRepository
import com.sparklab.core.ui.R
import com.sparklab.core.ui.sound.Sfx
import com.sparklab.core.ui.sound.SoundEffects
import com.sparklab.data.GameRepository
import com.sparklab.data.ProfileRepository
import com.sparklab.engine.content.ContentBundle
import com.sparklab.engine.content.ContentLocalizer
import com.sparklab.engine.chem.validateSceneMolecule
import com.sparklab.engine.game.AnalysisContext
import com.sparklab.engine.game.BadgeEvalContext
import com.sparklab.engine.game.BondPlan
import com.sparklab.engine.game.CheckMessage
import com.sparklab.engine.game.MissionValidator
import com.sparklab.engine.game.PartsBuilder
import com.sparklab.engine.game.PartsLayout
import com.sparklab.engine.game.Progression
import com.sparklab.engine.game.ReactionChamber
import com.sparklab.engine.game.SceneCommand
import com.sparklab.engine.game.SceneHistory
import com.sparklab.engine.game.SceneTidy
import com.sparklab.engine.game.analyzeAttempt
import com.sparklab.engine.game.calculateScore
import com.sparklab.engine.game.connectionHints
import com.sparklab.engine.game.evaluateBadges
import com.sparklab.engine.game.explanationText
import com.sparklab.engine.game.generateAdaptiveHint
import com.sparklab.engine.game.planBond
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.AttemptOutcome
import com.sparklab.engine.model.AttemptRecord
import com.sparklab.engine.model.BondType
import com.sparklab.engine.model.DiscoveryKind
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.MoleculePart
import com.sparklab.engine.model.PlayerProfile
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SceneBond
import com.sparklab.engine.model.SceneState
import com.sparklab.engine.model.TelemetryEvent
import com.sparklab.feature.game.scene.SceneRenderer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.inject.Inject

/**
 * The mission screen's state and actions. Port of the web's
 * src/store/gameStore.ts plus checkMission/finalizeMission from
 * src/app/game/page.tsx. All chemistry decisions go through :engine
 * (planBond, MissionValidator, generateAdaptiveHint, evaluateBadges,
 * Progression), so behaviour matches the web.
 *
 * Sounds play at the same moments as the web's audio calls: gameStore
 * (atom spawn, bond, error toast, completion + one ding per star) and the
 * GameHUD buttons (ui click on undo, redo, delete, reset, hint, check, view 3D, element info).
 */
@HiltViewModel
class GameViewModel @Inject constructor(
    private val contentRepository: ContentRepository,
    private val profileRepository: ProfileRepository,
    private val gameRepository: GameRepository,
    @param:ApplicationContext private val appContext: Context,
    private val sounds: SoundEffects,
) : ViewModel() {

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    private lateinit var content: ContentBundle
    private var localizer: ContentLocalizer = ContentLocalizer.NONE

    /** Text written by the engine, in the current language. */
    private fun engineText(english: String) = UiText.Plain(localizer.message(english))
    private var profile: PlayerProfile? = null
    private var startedMissionId: String? = null
    private var startTime = System.currentTimeMillis()
    private var autosaveJob: Job? = null

    /** The rules of the current reaction mission; null in every other mission. */
    var chamber: ReactionChamber? = null
        private set

    /**
     * Failed Checks in this visit (web scoreState.attempts). Scored as
     * failedChecks + 1, so calculateScore's many-attempts penalty applies.
     * Kept across Reset, like the web, so Reset can't dodge the penalty.
     */
    private var failedChecks = 0

    /** When this mission visit started (for mission_abandon; Reset doesn't restart it). */
    private var visitStart = System.currentTimeMillis()

    /** Guest play keeps progress in memory only (shared across missions via the singleton repository). */
    private val guestProgress get() = gameRepository.guestProgress

    private val ageBand: AgeBand get() = profile?.ageBand ?: AgeBand.AGES_8_10

    fun start(missionId: String) {
        if (startedMissionId == missionId) return
        startedMissionId = missionId
        viewModelScope.launch {
            content = contentRepository.load()
            localizer = contentRepository.localizer()
            profile = profileRepository.currentProfile.first()
            val mission = content.missionById(missionId)
            if (mission == null) {
                _state.value = GameUiState(loading = false, missionNotFound = true)
                return@launch
            }
            startTime = System.currentTimeMillis()
            visitStart = startTime
            failedChecks = 0
            chamber = if (mission.objectiveType == MissionObjectiveType.RUN_REACTION) ReactionChamber.forMission(mission, content) else null
            _state.value = GameUiState(
                loading = false,
                mission = mission,
                reactionMode = chamber != null,
                sort = mission.bins.takeIf { it.isNotEmpty() }?.let { bins -> SortState(bins.flatMap { it.moleculeIds }.shuffled()) },
                isGuest = profile == null,
                onboarding = profile?.onboardingCompleted == false,
            )
            profile?.let { p ->
                gameRepository.record(
                    TelemetryEvent.MissionStart(GameRepository.newEventId(), p.id, System.currentTimeMillis(), mission.missionId, mission.worldId, mission.ageBand),
                )
                restoreAutosave(p.id, mission.missionId)
            }
        }
    }

    /**
     * Free play. Like the web's sandbox page: a synthetic mission with every
     * element (sorted by atomic number) and no success conditions, reusing
     * the same editing, bonding and undo logic. No mission_start telemetry
     * and no autosave (the web records neither for the sandbox).
     */
    fun startSandbox() {
        if (startedMissionId == SANDBOX_ID) return
        startedMissionId = SANDBOX_ID
        viewModelScope.launch {
            content = contentRepository.load()
            localizer = contentRepository.localizer()
            profile = profileRepository.currentProfile.first()
            val mission = Mission(
                missionId = SANDBOX_ID,
                worldId = SANDBOX_ID,
                title = appContext.getString(R.string.sandbox_title),
                brief = appContext.getString(R.string.sandbox_free_play),
                objectiveType = MissionObjectiveType.BUILD_MOLECULE,
                allowedElements = content.elements.sortedBy { it.atomicNumber }.map { it.symbol },
                allowedMolecules = content.molecules.map { it.moleculeId },
                successConditions = emptyList(),
                hintSetId = "",
                estimatedMinutes = 0,
                standardsTags = emptyList(),
                teacherNotes = "",
                difficulty = 1,
                ageBand = ageBand,
                prerequisites = emptyList(),
            )
            _state.value = GameUiState(loading = false, mission = mission, isGuest = profile == null, sandbox = true)
        }
    }

    /**
     * "Save creation" (web sandbox handleSave): when the bench is one known
     * molecule, add a sandbox notebook entry (deduplicated) and record a
     * sandbox_save event either way.
     */
    fun saveCreation() {
        val scene = _state.value.history.scene
        if (scene.atoms.isEmpty()) {
            showFeedback(UiText.Res(R.string.sandbox_empty_scene), FeedbackType.INFO)
            return
        }
        val result = validateSceneMolecule(content.molecules, scene.atoms, scene.bonds)
        val matchedId = result.matchedMoleculeId.takeIf { result.matches }
        viewModelScope.launch {
            val p = profile
            p?.let {
                gameRepository.record(TelemetryEvent.SandboxSave(GameRepository.newEventId(), it.id, System.currentTimeMillis(), matchedId, scene.atoms.size))
            }
            if (matchedId == null) {
                showFeedback(UiText.Res(R.string.sandbox_unknown_molecule), FeedbackType.INFO)
                return@launch
            }
            val name = content.moleculeById(matchedId)?.displayName
            // Guests have nothing to save to (the screen says so); they still get the success message.
            val recorded = p == null || gameRepository.addDiscovery(p.id, DiscoveryKind.SANDBOX_MOLECULE, matchedId, name ?: matchedId, localizer.message(result.explanation)) != null
            showFeedback(
                if (recorded) UiText.Res(R.string.sandbox_saved, listOf(name ?: appContext.getString(R.string.sandbox_saved_default_name)))
                else UiText.Res(R.string.sandbox_already_saved),
                FeedbackType.SUCCESS,
            )
        }
    }

    fun elementFor(symbol: String) = if (::content.isInitialized) content.elementBySymbol(symbol) else null

    fun contentOrNull(): ContentBundle? = if (::content.isInitialized) content else null

    /**
     * Bring back the autosaved scene of an unfinished visit, like the web
     * (which now restores it too). Only the scene comes back, with a fresh
     * undo history, and only into an untouched mission.
     */
    private suspend fun restoreAutosave(profileId: String, missionId: String) {
        val saved = gameRepository.loadScene(profileId, missionId)?.scene ?: return
        if (saved.atoms.isEmpty()) return
        // Saves from the old split-screen reactions don't fit the chamber: start those fresh.
        if (chamber?.accepts(saved) == false) return
        val s = _state.value
        if (s.mission?.missionId != missionId || s.history.scene.atoms.isNotEmpty() || s.completion != null) return
        _state.update { it.copy(history = SceneHistory(scene = saved)) }
        showFeedback(UiText.Res(R.string.game_restored_scene), FeedbackType.INFO)
    }

    /** Web mission_abandon: leaving a started, unfinished mission (visits under 2 s don't count). */
    override fun onCleared() {
        val s = _state.value
        val mission = s.mission
        val p = profile
        val duration = System.currentTimeMillis() - visitStart
        if (mission != null && p != null && !s.sandbox && s.completion == null && duration >= ABANDON_MIN_MS) {
            gameRepository.recordDetached(
                TelemetryEvent.MissionAbandon(
                    GameRepository.newEventId(), p.id, System.currentTimeMillis(), mission.missionId, mission.worldId, mission.ageBand,
                    attempts = failedChecks,
                    lastError = s.attempts.lastOrNull()?.outcome?.let(::serialName),
                    durationMs = duration,
                ),
            )
        }
    }

    // --- Scene editing --------------------------------------------------------

    /** Spawns an atom at scene ([x], [y]). */
    fun addAtom(symbol: String, x: Float, y: Float) {
        val element = elementFor(symbol) ?: return
        val atom = SceneAtom(
            id = UUID.randomUUID().toString(),
            elementId = symbol,
            x = x,
            y = y,
            protons = element.atomicNumber,
            neutrons = 0,
            electrons = element.atomicNumber,
        )
        updateScene { it.addAtom(atom) }
        sounds.play(Sfx.ATOM_SPAWN)
    }

    fun onAtomTap(atomId: String) {
        val s = _state.value
        if (s.completion != null) return
        val previous = s.selectedAtomId
        if (previous == null || previous == atomId) {
            // First tap (or re-tap of the selection): select it.
            select(atomId = atomId)
            return
        }
        when (val plan = planBond(content.bondRules, ::elementFor, ageBand, s.history.scene, previous, atomId)) {
            is BondPlan.Create -> {
                val bond = SceneBond(UUID.randomUUID().toString(), previous, atomId, plan.bondType)
                updateScene { SceneTidy.edit(it, listOf(SceneCommand.AddBond(bond)), listOf(previous, atomId), ::atomRadius) }
                sounds.play(bondSound(plan.bondType))
                select(null)
            }
            is BondPlan.Upgrade -> {
                val upgraded = SceneBond(UUID.randomUUID().toString(), plan.existing.atomAId, plan.existing.atomBId, plan.bondType)
                updateScene { SceneTidy.edit(it, listOf(SceneCommand.RemoveBond(plan.existing), SceneCommand.AddBond(upgraded)), listOf(previous, atomId), ::atomRadius) }
                // The web upgrades via removeBond + addBond, so the bond sound plays here too.
                sounds.play(bondSound(plan.bondType))
                showFeedback(UiText.Res(plan.bondType.upgradedMessage()), FeedbackType.INFO)
                select(null)
            }
            is BondPlan.AlreadyStrongest -> {
                showFeedback(UiText.Res(R.string.android_bond_strongest), FeedbackType.INFO)
                select(null)
            }
            is BondPlan.Refused -> {
                select(atomId = atomId)
                showFeedback(engineText(plan.explanation), FeedbackType.ERROR)
            }
        }
    }

    // --- TalkBack actions (port of the web's keyboard overlay, CanvasAccessibilityOverlay) ---

    /**
     * Bond [atomId] to the nearest atom within 150 units. Unlike the web
     * overlay (which adds a covalent single bond with no checks), this goes
     * through the same planner as two taps, so the chemistry rules, sounds
     * and feedback all apply.
     */
    fun bondToNearest(atomId: String) {
        val scene = _state.value.history.scene
        val atom = scene.atom(atomId) ?: return
        val nearest = scene.atoms.filter { it.id != atomId }
            .map { it to kotlin.math.hypot(it.x - atom.x, it.y - atom.y) }
            .filter { it.second < NEAREST_BOND_RANGE }
            // Molecules are compact now, so an atom's own partners are nearly always closest: prefer new ones.
            .minWithOrNull(compareBy({ (other, _) -> scene.bondsOf(atomId).any { it.atomAId == other.id || it.atomBId == other.id } }, { it.second }))?.first
        if (nearest == null) {
            showFeedback(UiText.Res(R.string.android_a11y_no_atom_nearby), FeedbackType.INFO)
            return
        }
        select(atomId)
        onAtomTap(nearest.id)
    }

    /** Move an atom by one keyboard step (web: 10 units per arrow press); one undo step, side unchanged. */
    fun nudgeAtom(atomId: String, dx: Float, dy: Float) {
        val atom = _state.value.history.scene.atom(atomId) ?: return
        onAtomMoved(atomId, atom.x + dx, atom.y + dy)
    }

    fun onBondTap(bondId: String) {
        val current = _state.value.selectedBondId
        _state.update { it.copy(selectedBondId = if (current == bondId) null else bondId, selectedAtomId = null, connectionHints = emptyMap(), contextMenu = null) }
    }

    fun onBackgroundTap() = select(null)

    /** End of a drag: the atom's whole molecule moves, as one undo step. */
    fun onAtomMoved(atomId: String, x: Float, y: Float) = updateScene { SceneTidy.move(it, atomId, x, y, ::atomRadius) }

    private fun atomRadius(symbol: String) = SceneRenderer.atomRadius(elementFor(symbol))

    fun onLongPress(target: ContextTarget) = _state.update { it.copy(contextMenu = target) }

    fun dismissContextMenu() = _state.update { it.copy(contextMenu = null) }

    fun deleteAtom(atomId: String) {
        updateScene { h ->
            val atom = h.scene.atom(atomId) ?: return@updateScene h
            val bonds = h.scene.bondsOf(atomId)
            if (partsMode) return@updateScene h.execute(SceneCommand.RemoveAtom(atom, bonds))
            // What is left of the molecule takes its new shape.
            val neighbours = bonds.map { if (it.atomAId == atomId) it.atomBId else it.atomAId }
            SceneTidy.edit(h, listOf(SceneCommand.RemoveAtom(atom, bonds)), neighbours, ::atomRadius)
        }
        _state.update { it.copy(contextMenu = null, selectedAtomId = null, connectionHints = emptyMap()) }
    }

    fun deleteBond(bondId: String) {
        updateScene { h ->
            val bond = h.scene.bonds.firstOrNull { it.id == bondId } ?: return@updateScene h
            if (partsMode) return@updateScene h.execute(SceneCommand.Batch(PartsBuilder.cutWith(h.scene, bond).map(SceneCommand::RemoveBond)))
            SceneTidy.edit(h, listOf(SceneCommand.RemoveBond(bond)), listOf(bond.atomAId, bond.atomBId), ::atomRadius)
        }
        _state.update { it.copy(contextMenu = null, selectedBondId = null) }
    }

    /** The top-bar Delete button. (The long-press menu calls deleteAtom/deleteBond directly, silently, like the web's.) */
    fun deleteSelected() {
        val s = _state.value
        when {
            s.selectedBondId != null -> { sounds.play(Sfx.UI_CLICK); deleteBond(s.selectedBondId) }
            s.selectedAtomId != null -> { sounds.play(Sfx.UI_CLICK); deleteAtom(s.selectedAtomId) }
        }
    }

    fun undo() {
        sounds.play(Sfx.UI_CLICK)
        if (chamber != null || partsMode) clearHelp()
        updateScene(record = false) { it.undo() }
    }

    fun redo() {
        sounds.play(Sfx.UI_CLICK)
        updateScene(record = false) { it.redo() }
    }

    /** Same as the web's resetScene: empty scene, cleared history, new start time; hint history is kept. */
    fun reset() {
        sounds.play(Sfx.UI_CLICK)
        startTime = System.currentTimeMillis()
        if (chamber != null || partsMode) clearHelp()
        _state.update { it.copy(history = SceneHistory(), selectedAtomId = null, selectedBondId = null, connectionHints = emptyMap(), contextMenu = null) }
        scheduleAutosave()
    }

    private fun select(atomId: String?) {
        _state.update { s ->
            s.copy(
                selectedAtomId = atomId,
                selectedBondId = null,
                contextMenu = null,
                connectionHints = if (atomId == null) emptyMap() else connectionHints(content.bondRules, ::elementFor, ageBand, s.history.scene, atomId),
            )
        }
    }

    private fun updateScene(record: Boolean = true, change: (SceneHistory) -> SceneHistory) {
        _state.update { s ->
            val history = change(s.history)
            val selected = s.selectedAtomId?.takeIf { history.scene.atom(it) != null }
            s.copy(
                history = history,
                selectedAtomId = selected,
                selectedBondId = s.selectedBondId?.takeIf { id -> history.scene.bonds.any { it.id == id } },
                connectionHints = if (selected == null) emptyMap() else connectionHints(content.bondRules, ::elementFor, ageBand, history.scene, selected),
            )
        }
        scheduleAutosave()
    }

    /** Web parity: autosave 5 s after the last change, profiles only. (Neither app restores saves yet.) */
    private fun scheduleAutosave() {
        // Not in the sandbox, and never after completion (the save is deleted then).
        if (_state.value.sandbox || _state.value.completion != null || _state.value.quiz != null) return
        val p = profile ?: return
        val missionId = _state.value.mission?.missionId ?: return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(5_000)
            gameRepository.saveScene(p.id, missionId, _state.value.history)
        }
    }

    // --- Reaction chamber -----------------------------------------------------

    private fun canReact() = _state.value.let { it.completion == null && it.quiz == null }

    /** A molecule card: drops one whole molecule in. */
    fun loadMolecule(moleculeId: String) {
        val c = chamber ?: return
        if (!canReact()) return
        val before = _state.value.history
        updateScene { c.load(it, moleculeId) { UUID.randomUUID().toString() } }
        if (_state.value.history != before) {
            clearHelp()
            sounds.play(Sfx.ATOM_SPAWN)
        }
    }

    /** The held button: every bond breaks. */
    fun sparkReaction() {
        val c = chamber ?: return
        if (!canReact() || !c.isLoaded(_state.value.history.scene) || c.isSparked(_state.value.history.scene)) return
        clearHelp()
        updateScene { c.spark(it) }
        sounds.play(Sfx.BOND_IONIC)
    }

    /** What a swipe does as it passes from one atom to the next; [pending] are this swipe's bonds so far. */
    fun planSwipe(pending: List<SceneBond>, fromId: String, toId: String): ReactionChamber.Join {
        val scene = _state.value.history.scene
        return chamber!!.planJoin(scene.copy(bonds = scene.bonds + pending), ageBand, fromId, toId)
    }

    /** The end of a swipe: all its bonds become one undo step. */
    fun finishSwipe(bonds: List<SceneBond>, refusal: String?) {
        val c = chamber ?: return
        if (!canReact()) return
        select(null)
        if (bonds.isEmpty()) {
            refusal?.let { showFeedback(engineText(it), FeedbackType.ERROR) }
            return
        }
        clearHelp()
        updateScene { c.join(it, bonds) }
        sounds.play(bondSound(bonds.last().bondType))
        val scene = _state.value.history.scene
        if (c.isDeadEnd(scene, bonds.last().atomAId)) {
            showFeedback(UiText.Res(R.string.android_reaction_dead_end), FeedbackType.INFO)
        }
    }

    /** Tap one atom, then another: the no-swipe way to join (also TalkBack's). */
    fun onChamberAtomTap(atomId: String) {
        val c = chamber ?: return
        if (!canReact() || !c.isSparked(_state.value.history.scene)) return
        val from = _state.value.selectedAtomId
        if (from == null || from == atomId) {
            select(if (from == atomId) null else atomId)
            return
        }
        when (val join = planSwipe(emptyList(), from, atomId)) {
            is ReactionChamber.Join.NewBond -> finishSwipe(listOf(SceneBond(UUID.randomUUID().toString(), from, atomId, join.type)), null)
            ReactionChamber.Join.Passed -> select(atomId)
            is ReactionChamber.Join.Refused -> {
                select(atomId)
                showFeedback(engineText(join.explanation), FeedbackType.ERROR)
            }
        }
    }

    /** Tapping a bond in the rebuilt atoms breaks it again. */
    fun breakBond(bondId: String) {
        val c = chamber ?: return
        val scene = _state.value.history.scene
        if (!canReact() || !c.isSparked(scene) || c.isComplete(scene)) return
        clearHelp()
        sounds.play(Sfx.UI_CLICK)
        updateScene { it.removeBond(bondId) }
    }

    private fun clearHelp() = _state.update { it.copy(hint = null, feedback = null) }

    /** Chamber hints follow the step the player is on; from the second hint the atoms to swipe light up. */
    private fun chamberHint(c: ReactionChamber, s: GameUiState): HintUi {
        val scene = s.history.scene
        val tier = minOf(2, s.hintsUsed)
        fun text(id: Int, vararg args: Any) = UiText.Res(id, args.toList())
        val target = c.nextProduct(scene)
        return when {
            !c.isLoaded(scene) -> HintUi(text(R.string.android_reaction_hint_load), HintAction.EXPLAIN_CONCEPT, tier, emptyList())
            !c.isSparked(scene) -> HintUi(text(R.string.android_reaction_hint_spark), HintAction.EXPLAIN_CONCEPT, tier, emptyList())
            target == null -> HintUi(text(R.string.android_reaction_done_title, c.live(scene).atoms.size), HintAction.EXPLAIN_CONCEPT, tier, emptyList())
            tier == 0 -> HintUi(text(R.string.android_reaction_hint_look, c.formula(target.moleculeId)), HintAction.EXPLAIN_CONCEPT, tier, emptyList())
            else -> HintUi(
                text(R.string.android_reaction_hint_swipe, c.formula(target.moleculeId)),
                if (tier == 2) HintAction.SHOW_ME else HintAction.HIGHLIGHT_ATOMS, tier, c.atomsFor(scene, target),
            )
        }
    }

    // --- Advanced missions (parts, automatic hydrogens) -----------------------

    private val partsMode get() = _state.value.mission?.parts != null

    /** A tray card: drops one atom or ready-made part on the bench. */
    fun addPart(part: MoleculePart) {
        if (!canReact()) return
        val (atoms, bonds) = PartsBuilder.spawn(part, { elementFor(it)?.atomicNumber ?: 0 }) { UUID.randomUUID().toString() }
        clearHelp()
        updateScene { it.execute(SceneCommand.Batch(atoms.map(SceneCommand::AddAtom) + bonds.map(SceneCommand::AddBond))) }
        sounds.play(Sfx.ATOM_SPAWN)
    }

    /** Joins two atoms with a single bond, or strengthens the bond they already share. */
    fun joinParts(from: String, to: String) {
        if (!canReact()) return
        val scene = _state.value.history.scene
        val existing = PartsBuilder.bondBetween(scene, from, to)
        if (existing != null) {
            val choices = PartsBuilder.choices(scene, existing)
            val next = choices.getOrNull(choices.indexOf(existing.bondType) + 1)
            if (next != null) setBond(existing.id, next) else showFeedback(UiText.Res(R.string.android_bond_strongest), FeedbackType.INFO)
            select(null)
            return
        }
        if (_state.value.mission?.condense == true) {
            linkUnits(scene, from, to)
            return
        }
        if (PartsBuilder.isMetal(scene, from) || PartsBuilder.isMetal(scene, to)) {
            if (PartsBuilder.isMetal(scene, from)) seatMetal(scene, from, to) else seatMetal(scene, to, from)
            return
        }
        val full = PartsBuilder.fullAtom(scene, from, to)?.let(scene::atom)
        if (full != null) {
            select(null)
            showFeedback(
                UiText.Res(R.string.android_parts_full, listOf(elementFor(full.elementId)?.name ?: full.elementId, PartsBuilder.valence(full.elementId))),
                FeedbackType.ERROR,
            )
            return
        }
        clearHelp()
        val add = SceneCommand.AddBond(SceneBond(UUID.randomUUID().toString(), from, to, BondType.COVALENT_SINGLE))
        val moves = PartsLayout.join(add.apply(scene), from, to).map { (id, at) ->
            scene.atom(id)!!.let { SceneCommand.MoveAtom(id, it.x, it.y, at.x, at.y) }
        }
        updateScene { it.execute(SceneCommand.Batch(listOf(add) + moves)) }
        sounds.play(Sfx.BOND_FORM)
        select(null)
    }

    /** Starch: two –OH groups join their units and a water leaves, all in one undo step. */
    private fun linkUnits(scene: SceneState, from: String, to: String) {
        select(null)
        val c = PartsBuilder.condensation(scene, from, to)
        if (c == null) {
            showFeedback(UiText.Res(R.string.android_parts_link_only), FeedbackType.INFO)
            return
        }
        clearHelp()
        val steps = listOf(
            SceneCommand.RemoveAtom(scene.atom(c.water)!!, scene.bondsOf(c.water)),
            SceneCommand.AddBond(SceneBond(UUID.randomUUID().toString(), c.carbon, c.bridge, BondType.COVALENT_SINGLE)),
        )
        val joined = steps.fold(scene) { s, step -> step.apply(s) }
        val moves = PartsLayout.join(joined, c.carbon, c.bridge, straight = true).map { (id, at) ->
            scene.atom(id)!!.let { SceneCommand.MoveAtom(id, it.x, it.y, at.x, at.y) }
        }
        updateScene { it.execute(SceneCommand.Batch(steps + moves)) }
        sounds.play(Sfx.BOND_FORM)
    }

    /** Chlorophyll: the metal lands in the middle of the ring and bonds to all four nitrogens. */
    private fun seatMetal(scene: SceneState, metalId: String, onto: String) {
        select(null)
        val seats = PartsBuilder.metalSeats(scene, metalId, onto)
        if (seats == null) {
            showFeedback(UiText.Res(R.string.android_parts_metal), FeedbackType.INFO)
            return
        }
        clearHelp()
        val metal = scene.atom(metalId)!!
        val around = seats.keys.map { scene.atom(it)!! }
        val move = SceneCommand.MoveAtom(metalId, metal.x, metal.y, around.map { it.x }.average().toFloat(), around.map { it.y }.average().toFloat())
        val bonds = seats.map { (n, type) -> SceneCommand.AddBond(SceneBond(UUID.randomUUID().toString(), metalId, n, type)) }
        updateScene { it.execute(SceneCommand.Batch(listOf(move) + bonds)) }
        sounds.play(Sfx.BOND_IONIC)
    }

    fun onPartsAtomTap(atomId: String) {
        if (!canReact()) return
        when (val from = _state.value.selectedAtomId) {
            null -> select(atomId)
            atomId -> select(null)
            else -> joinParts(from, atomId)
        }
    }

    fun onPartsBondTap(bondId: String) {
        // Linked sugars come apart only with Undo: cutting would need the water back.
        if (canReact() && _state.value.mission?.condense != true) onBondTap(bondId)
    }

    /** The bond stays selected, so another choice is one tap away. */
    fun setBond(bondId: String, type: BondType) {
        val bond = _state.value.history.scene.bonds.firstOrNull { it.id == bondId } ?: return
        if (!canReact() || bond.bondType == type) return
        clearHelp()
        updateScene { it.execute(SceneCommand.Batch(listOf(SceneCommand.RemoveBond(bond), SceneCommand.AddBond(bond.copy(bondType = type))))) }
        sounds.play(Sfx.BOND_FORM)
    }

    // --- Sorting missions -----------------------------------------------------

    private fun updateSort(change: (SortState) -> SortState) {
        if (!canReact()) return
        clearHelp()
        _state.update { s -> s.copy(sort = s.sort?.let(change)) }
    }

    /** The top card goes into group [bin]. */
    fun sortCard(bin: Int) {
        val card = _state.value.sort?.current ?: return
        updateSort { it.copy(answers = it.answers + (card to bin)) }
        sounds.play(Sfx.ATOM_SPAWN)
    }

    fun returnCard(moleculeId: String) {
        sounds.play(Sfx.UI_CLICK)
        updateSort { it.copy(answers = it.answers - moleculeId) }
    }

    fun undoSort() {
        val last = _state.value.sort?.answers?.keys?.lastOrNull() ?: return
        returnCard(last)
    }

    fun resetSort() {
        sounds.play(Sfx.UI_CLICK)
        startTime = System.currentTimeMillis()
        updateSort { SortState(it.order.shuffled()) }
    }

    fun checkSort() {
        val s = _state.value
        val mission = s.mission ?: return
        val sort = s.sort ?: return
        if (!canReact() || sort.current != null) return
        sounds.play(Sfx.UI_CLICK)
        val wrong = MissionValidator.misplaced(mission, sort.answers)
        if (wrong.isEmpty()) {
            pass(mission, explanationFor(MissionValidator.successMessage(mission)!!))
            return
        }
        failedChecks++
        updateSort { it.copy(answers = it.answers - wrong) }
        showFeedback(UiText.Res(R.string.android_sort_wrong, listOf(wrong.size)), FeedbackType.ERROR)
    }

    // --- Feedback & hints -----------------------------------------------------

    private fun showFeedback(text: UiText, type: FeedbackType) {
        if (type == FeedbackType.ERROR) sounds.play(Sfx.INVALID_ACTION)
        _state.update { s ->
            s.copy(
                feedback = Feedback(text, type),
                // Web: every error wiggles the selected atom.
                shake = if (type == FeedbackType.ERROR && s.selectedAtomId != null) Shake(s.selectedAtomId) else s.shake,
            )
        }
    }

    fun dismissFeedback() = _state.update { it.copy(feedback = null) }

    /** The Hint button toggles: a second press hides the hint (as on the web). */
    fun toggleHint() {
        sounds.play(Sfx.UI_CLICK)
        val s = _state.value
        val mission = s.mission ?: return
        if (s.hint != null) {
            _state.update { it.copy(hint = null) }
            return
        }
        if (chamber != null || partsMode || s.sort != null) clearHelp()
        val hint = chamber?.let { chamberHint(it, s) }
            ?: mission.hints.takeIf { it.isNotEmpty() }?.let { hints ->
                val tier = minOf(s.hintsUsed, hints.lastIndex)
                HintUi(UiText.Plain(hints[tier]), HintAction.EXPLAIN_CONCEPT, tier, emptyList())
            }
            ?: generateAdaptiveHint(analysisContext(mission, s), s.hintsUsed, s.attempts).let { HintUi(engineText(it.text), it.action, it.tier, it.highlightAtomIds) }
        _state.update { it.copy(hint = hint, hintsUsed = it.hintsUsed + 1) }
        profile?.let { p ->
            val outcome = s.attempts.lastOrNull()?.outcome?.let(::serialName) ?: "no-attempt-yet"
            viewModelScope.launch {
                gameRepository.record(TelemetryEvent.HintUsed(GameRepository.newEventId(), p.id, System.currentTimeMillis(), mission.missionId, hint.tier, outcome))
            }
        }
    }

    fun dismissHint() = _state.update { it.copy(hint = null) }

    /** The selected atom's element-info button (web GameHUD, with its ui click). */
    fun openElementDetails() {
        if (_state.value.selectedAtomId == null) return
        sounds.play(Sfx.UI_CLICK)
        _state.update { it.copy(elementDetailsOpen = true) }
    }

    fun closeElementDetails() = _state.update { it.copy(elementDetailsOpen = false) }

    /** "View 3D" (web GameHUD, with its ui click). */
    fun openViewer3d() {
        sounds.play(Sfx.UI_CLICK)
        _state.update { it.copy(viewer3dOpen = true) }
    }

    fun closeViewer3d() = _state.update { it.copy(viewer3dOpen = false) }

    fun dismissCoachmark() = _state.update { it.copy(coachmarkDismissed = true) }

    /** The zoom-tutorial card (web ZoomTutorialCoachmark). Starts dismissed so it never flashes before the stored value loads. */
    val zoomTutorialDismissed: StateFlow<Boolean> =
        profileRepository.zoomTutorialDismissed.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun dismissZoomTutorial() {
        viewModelScope.launch { profileRepository.dismissZoomTutorial() }
    }

    private fun analysisContext(mission: Mission, s: GameUiState) =
        AnalysisContext(mission, s.history.scene.atoms, s.history.scene.bonds, content.molecules, content.elements, content.reactions)

    // --- Check & completion ---------------------------------------------------

    fun check() {
        val s = _state.value
        val mission = s.mission ?: return
        if (s.completion != null || s.quiz != null) return
        sounds.play(Sfx.UI_CLICK)
        // Chamber atoms are always side-stamped, so the validator's position fallback is unused.
        val result = MissionValidator.check(mission, s.history.scene, content)
        if (!result.passed) {
            val analysis = analyzeAttempt(analysisContext(mission, s))
            failedChecks++
            _state.update { it.copy(attempts = it.attempts + AttemptRecord(System.currentTimeMillis(), analysis.outcome, analysis.detail)) }
            showFeedback(result.message.toUiText(), FeedbackType.ERROR)
            return
        }
        pass(mission, explanationFor(result.message))
    }

    /** Solved: the explanation quiz first, if there is one, then the stars. */
    private fun pass(mission: Mission, explanation: String) {
        val quiz = mission.explanationQuiz
        if (quiz != null) {
            _state.update { it.copy(quiz = PendingQuiz(quiz, explanation), feedback = null, hint = null) }
        } else {
            finalize(null, explanation)
        }
    }

    fun answerQuiz(correct: Boolean) {
        val pending = _state.value.quiz ?: return
        _state.update { it.copy(quiz = null) }
        finalize(correct, pending.explanationText)
    }

    private fun finalize(explanationCorrect: Boolean?, explanationText: String) {
        val s = _state.value
        val mission = s.mission ?: return
        val calc = calculateScore(true, s.hintsUsed, explanationCorrect, failedChecks + 1)
        _state.update { it.copy(feedback = null, hint = null, selectedAtomId = null, connectionHints = emptyMap()) }

        viewModelScope.launch {
            val p = profile
            val now = System.currentTimeMillis()
            val previous = if (p != null) gameRepository.missionProgress(p.id, mission.missionId)
            else guestProgress.firstOrNull { it.missionId == mission.missionId }
            val merged = Progression.mergeCompletion(previous, p?.id ?: GUEST_ID, mission.missionId, calc, failedChecks + 1, now)

            val allProgress: List<MissionProgress>
            val newBadges = mutableListOf<com.sparklab.engine.model.BadgeDefinition>()
            if (p != null) {
                // The autosave was for an unfinished attempt; a finished mission must not come back pre-built.
                autosaveJob?.cancel()
                gameRepository.deleteScene(p.id, mission.missionId)
                gameRepository.saveProgress(merged)
                // First successful mission graduates the player from onboarding (web finalizeMission).
                profileRepository.markOnboardingComplete(p.id)
                gameRepository.addDiscovery(p.id, DiscoveryKind.MISSION_COMPLETE, mission.missionId, mission.title, explanationText, now)
                allProgress = gameRepository.progressSnapshot(p.id)
                val earned = evaluateBadges(
                    content.badges,
                    BadgeEvalContext(
                        justCompleted = mission,
                        starsEarned = calc.stars,
                        hintsUsed = s.hintsUsed,
                        matchedMoleculeId = Progression.badgeMoleculeFor(mission),
                        allProgress = allProgress,
                        allMissions = content.missions,
                        allDiscoveries = gameRepository.discoveries(p.id),
                        alreadyEarned = gameRepository.badges(p.id),
                    ),
                )
                for (def in earned) if (gameRepository.awardBadge(p.id, def.badgeId, now) != null) newBadges += def
                gameRepository.record(
                    TelemetryEvent.MissionComplete(
                        GameRepository.newEventId(), p.id, now, mission.missionId, mission.worldId, mission.ageBand,
                        stars = calc.stars, hintsUsed = s.hintsUsed, attempts = failedChecks + 1, durationMs = now - startTime,
                    ),
                )
            } else {
                guestProgress.removeAll { it.missionId == mission.missionId }
                guestProgress += merged
                allProgress = guestProgress.toList()
            }

            val worldMissions = content.missions.filter { it.worldId == mission.worldId }
            _state.update {
                it.copy(
                    completion = Completion(
                        stars = calc.stars,
                        previousBestStars = previous?.stars ?: 0,
                        explanationText = explanationText,
                        nextMissionId = nextMission(mission, worldMissions, allProgress)?.missionId,
                        worldId = mission.worldId,
                        worldPerfect = allProgress.count { pr -> pr.stars >= 3 && worldMissions.any { m -> m.missionId == pr.missionId } },
                        worldTotal = worldMissions.size,
                        newBadges = newBadges,
                    ),
                )
            }
            playCompletion(calc.stars)
        }
    }

    /** gameStore.completeMission: the fanfare, plus a ding per star every 200 ms (the first with the fanfare). */
    private fun playCompletion(stars: Int) {
        sounds.play(Sfx.MISSION_COMPLETE)
        viewModelScope.launch {
            repeat(stars) { i ->
                if (i > 0) delay(SoundEffects.STAR_STAGGER_MS)
                sounds.play(Sfx.STAR_AWARD)
            }
        }
    }

    private fun bondSound(type: BondType) = if (type == BondType.IONIC) Sfx.BOND_IONIC else Sfx.BOND_FORM

    /** Web GameHUD rule: the next mission in the same world that's unlocked and not yet 3-starred. */
    private fun nextMission(current: Mission, worldMissions: List<Mission>, progress: List<MissionProgress>): Mission? {
        val index = worldMissions.indexOfFirst { it.missionId == current.missionId }
        if (index == -1) return null
        return worldMissions.drop(index + 1).firstOrNull { candidate ->
            Progression.isMissionUnlocked(candidate, progress) &&
                (progress.firstOrNull { it.missionId == candidate.missionId }?.stars ?: 0) < 3
        }
    }

    // --- Message mapping ------------------------------------------------------

    private fun CheckMessage.toUiText(): UiText = when (this) {
        is CheckMessage.ContentExplanations -> content.explanationText(keys)?.let { UiText.Plain(it) } ?: fallback.toUiText()
        is CheckMessage.EngineText -> engineText(text)
        CheckMessage.GreatJob -> UiText.Res(R.string.game_great_job)
        CheckMessage.BuildAtomSuccess -> UiText.Res(R.string.game_build_atom_success)
        CheckMessage.BuildAtomFail -> UiText.Res(R.string.game_build_atom_fail)
        CheckMessage.CountAtomsSuccess -> UiText.Res(R.string.game_count_atoms_success)
        // Placeholder order follows the English string: {{have}}, {{element}}, {{target}}.
        is CheckMessage.CountAtomsFail -> UiText.Res(R.string.game_count_atoms_fail, listOf(have.toString(), element, target.toString()))
        is CheckMessage.WrongMolecule -> UiText.Res(R.string.game_wrong_molecule, listOf(displayName(builtMoleculeId), displayName(targetMoleculeId)))
        CheckMessage.ReactionNotFound -> UiText.Res(R.string.game_reaction_not_found)
        CheckMessage.PartsEmpty -> UiText.Res(R.string.android_parts_empty)
        is CheckMessage.PartsSeparate -> UiText.Res(R.string.android_parts_separate, listOf(pieces))
        is CheckMessage.PartsFormula -> UiText.Res(R.string.android_parts_formula, listOf(yours, target))
        is CheckMessage.PartsHydrogens -> UiText.Res(R.string.android_parts_hydrogens, listOf(yours, target))
        is CheckMessage.PartsIsomer -> UiText.Res(R.string.android_parts_isomer, listOf(displayName(targetMoleculeId)))
        CheckMessage.NotCheckable -> UiText.Res(R.string.game_checking)
    }

    /** The success explanation stored in the notebook, as plain text. */
    private fun explanationFor(message: CheckMessage): String = when (val text = message.toUiText()) {
        is UiText.Plain -> text.text
        is UiText.Res -> appContext.getString(text.id, *text.args.toTypedArray())
    }

    private fun displayName(moleculeId: String) = content.moleculeById(moleculeId)?.displayName ?: moleculeId

    private companion object {
        const val GUEST_ID = "guest"
        const val SANDBOX_ID = "sandbox"
        val json = Json
        fun serialName(outcome: AttemptOutcome): String =
            json.encodeToJsonElement(AttemptOutcome.serializer(), outcome).jsonPrimitive.content
    }
}

private fun BondType.upgradedMessage() = when (this) {
    BondType.COVALENT_TRIPLE -> R.string.android_bond_upgraded_triple
    // Only double and triple are upgrades; the engine never "upgrades" to a single or ionic bond.
    else -> R.string.android_bond_upgraded_double
}

/** Web CanvasAccessibilityOverlay: "nearest" means within 150 scene units. */
internal const val NEAREST_BOND_RANGE = 150f

/** Web CanvasAccessibilityOverlay: one arrow press moves an atom 10 units. */
internal const val NUDGE_STEP = 10f

/** mission_abandon ignores visits shorter than this, like the web. */
internal const val ABANDON_MIN_MS = 2_000L
