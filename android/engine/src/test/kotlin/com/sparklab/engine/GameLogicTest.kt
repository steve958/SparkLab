package com.sparklab.engine

import com.sparklab.engine.TestFixtures.atom
import com.sparklab.engine.game.AnalysisContext
import com.sparklab.engine.game.BadgeEvalContext
import com.sparklab.engine.game.Progression
import com.sparklab.engine.game.analyzeAttempt
import com.sparklab.engine.game.calculateScore
import com.sparklab.engine.game.evaluateBadges
import com.sparklab.engine.game.generateAdaptiveHint
import com.sparklab.engine.game.generateHint
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.AttemptOutcome
import com.sparklab.engine.model.AttemptRecord
import com.sparklab.engine.model.BadgeAward
import com.sparklab.engine.model.BadgeDefinition
import com.sparklab.engine.model.BadgeTrigger
import com.sparklab.engine.model.HintAction
import com.sparklab.engine.model.HintSet
import com.sparklab.engine.model.HintTier
import com.sparklab.engine.model.Mission
import com.sparklab.engine.model.MissionObjectiveType
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.SceneAtom
import com.sparklab.engine.model.SuccessCondition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun mission(
    id: String = "m1",
    worldId: String = "w1",
    type: MissionObjectiveType = MissionObjectiveType.BUILD_MOLECULE,
    allowedElements: List<String> = listOf("H", "O"),
    allowedMolecules: List<String> = listOf("water"),
    conditions: List<SuccessCondition> = listOf(SuccessCondition.BuildMolecule("water")),
    prerequisites: List<String> = emptyList(),
) = Mission(
    missionId = id, worldId = worldId, title = id, brief = "", objectiveType = type,
    allowedElements = allowedElements, allowedMolecules = allowedMolecules, successConditions = conditions,
    hintSetId = "h1", estimatedMinutes = 1, standardsTags = emptyList(), teacherNotes = "", difficulty = 1,
    ageBand = AgeBand.AGES_8_10, prerequisites = prerequisites,
)

// Ported from app/tests/unit/hints.test.ts
class HintsTest {
    private val tiered = HintSet(
        "h1",
        listOf(
            HintTier(0, "tier_0", HintAction.HIGHLIGHT_ATOMS),
            HintTier(1, "tier_1", HintAction.SHOW_BOND),
            HintTier(2, "tier_2", HintAction.EXPLAIN_CONCEPT),
        ),
    )
    private val buildWater = mission()
    private fun a(id: String, el: String): SceneAtom = atom(id, el, 0f)
    private fun ctx(atoms: List<SceneAtom>, bonds: List<com.sparklab.engine.model.SceneBond> = emptyList()) =
        AnalysisContext(buildWater, atoms, bonds, listOf(water), emptyList())

    @Test fun `generateHint flags unbonded atoms at tier 0`() {
        val r = generateHint(buildWater, listOf(a("a1", "H"), a("a2", "O")), emptyList(), tiered, 0)
        assertEquals(0, r.tier)
        assertEquals(HintAction.HIGHLIGHT_ATOMS, r.action)
        assertTrue(r.highlightAtomIds.containsAll(listOf("a1", "a2")))
    }

    @Test fun `generateHint returns tier text for incomplete valence at tier 1`() {
        val r = generateHint(buildWater, listOf(a("c1", "C"), a("h1", "H")), listOf(bond("b1", "c1", "h1")), tiered, 1)
        assertEquals(1, r.tier)
        assertEquals("tier_1", r.text)
        assertEquals(HintAction.HIGHLIGHT_ATOMS, r.action)
    }

    @Test fun `generateHint clamps the tier`() = assertEquals(2, generateHint(buildWater, listOf(a("a1", "H")), emptyList(), tiered, 99).tier)

    @Test fun `generateHint falls back when there are no tiers`() {
        val r = generateHint(buildWater, emptyList(), emptyList(), HintSet("empty", emptyList()), 0)
        assertTrue(Regex("think|atoms|connect", RegexOption.IGNORE_CASE).containsMatchIn(r.text))
        assertEquals(HintAction.EXPLAIN_CONCEPT, r.action)
    }

    @Test fun `generateHint uses static tier text when no scene hint applies`() {
        val r = generateHint(buildWater, emptyList(), emptyList(), tiered, 2)
        assertEquals(2, r.tier)
        assertEquals("tier_2", r.text)
    }

    @Test fun `analyze no-atoms`() = assertEquals(AttemptOutcome.NO_ATOMS, analyzeAttempt(ctx(emptyList())).outcome)

    @Test fun `analyze missing-element`() {
        val r = analyzeAttempt(ctx(listOf(a("h1", "H"), a("h2", "H"))))
        assertEquals(AttemptOutcome.MISSING_ELEMENT, r.outcome)
        assertEquals("O:1", r.detail)
    }

    @Test fun `analyze wrong-atom-counts`() {
        val r = analyzeAttempt(ctx(listOf(a("o1", "O"), a("h1", "H"))))
        assertEquals(AttemptOutcome.WRONG_ATOM_COUNTS, r.outcome)
        assertEquals("H:1/2", r.detail)
    }

    @Test fun `analyze extra-element`() {
        val r = analyzeAttempt(ctx(listOf(a("o1", "O"), a("h1", "H"), a("h2", "H"), a("c1", "C"))))
        assertEquals(AttemptOutcome.EXTRA_ELEMENT, r.outcome)
        assertEquals("C:1", r.detail)
    }

    @Test fun `analyze unbonded-atoms`() {
        val r = analyzeAttempt(ctx(listOf(a("o1", "O"), a("h1", "H"), a("h2", "H"))))
        assertEquals(AttemptOutcome.UNBONDED_ATOMS, r.outcome)
        assertEquals(listOf("h1", "h2", "o1"), r.highlightAtomIds.sorted())
    }

    @Test fun `adaptive hint gives a gentle first message`() {
        val r = generateAdaptiveHint(ctx(listOf(a("h1", "H"))), 0, emptyList())
        assertTrue(r.text.isNotEmpty())
        assertEquals(HintAction.EXPLAIN_CONCEPT, r.action)
    }

    private val waterAtoms = listOf(a("o1", "O"), a("h1", "H"), a("h2", "H"))

    @Test fun `escalates to show-me after 3 identical failures`() {
        val attempts = (1..3).map { AttemptRecord(it.toLong(), AttemptOutcome.UNBONDED_ATOMS) }
        val r = generateAdaptiveHint(ctx(waterAtoms), 0, attempts)
        assertEquals(HintAction.SHOW_ME, r.action)
        assertTrue("watch" in r.text.lowercase())
    }

    @Test fun `mixed failures do not escalate`() {
        val attempts = listOf(AttemptOutcome.UNBONDED_ATOMS, AttemptOutcome.WRONG_ATOM_COUNTS, AttemptOutcome.UNBONDED_ATOMS)
            .mapIndexed { i, o -> AttemptRecord(i.toLong(), o) }
        assertNotEquals(HintAction.SHOW_ME, generateAdaptiveHint(ctx(waterAtoms), 0, attempts).action)
    }

    @Test fun `explicit hint clicks escalate`() = assertEquals(HintAction.SHOW_ME, generateAdaptiveHint(ctx(waterAtoms), 3, emptyList()).action)

    @Test fun `highlights the diagnosed atoms`() {
        assertTrue(generateAdaptiveHint(ctx(waterAtoms), 0, emptyList()).highlightAtomIds.containsAll(listOf("o1", "h1", "h2")))
    }

    @Test fun `wrong counts text says how many to add or remove`() {
        assertEquals("You have 1 H atom, but Water needs 2. Add 1 more.", generateAdaptiveHint(ctx(listOf(a("o1", "O"), a("h1", "H"))), 0, emptyList()).text)
        val tooMany = listOf(a("o1", "O"), a("h1", "H"), a("h2", "H"), a("h3", "H"))
        assertEquals("You have 3 H atoms, but Water only needs 2. Try removing 1.", generateAdaptiveHint(ctx(tooMany), 0, emptyList()).text)
    }
}

// Ported from app/tests/unit/badges.test.ts
class BadgesTest {
    private fun m(id: String, world: String) = mission(
        id, world, MissionObjectiveType.BUILD_ATOM, listOf("H"), emptyList(), listOf(SuccessCondition.BuildAtom("H", 0)),
    )
    private fun p(id: String, stars: Int) = MissionProgress("p1", id, stars, 1, 1, 1.0)
    private fun def(id: String, trigger: BadgeTrigger) = BadgeDefinition(id, "", "", "Sparkles", null, trigger)
    private fun ctx(
        justCompleted: Mission?, stars: Int, hints: Int, progress: List<MissionProgress>, missions: List<Mission>,
        molecule: String? = null, earned: List<BadgeAward> = emptyList(),
    ) = BadgeEvalContext(justCompleted, stars, hints, molecule, progress, missions, emptyList(), earned)

    @Test fun `first-mission-complete only on the first clear`() {
        val d = def("first_steps", BadgeTrigger.FirstMissionComplete)
        val f01 = m("f01", "foundations")
        val missions = listOf(f01, m("f02", "foundations"))
        assertEquals(listOf("first_steps"), evaluateBadges(listOf(d), ctx(f01, 3, 0, listOf(p("f01", 3)), missions)).map { it.badgeId })
        assertEquals(0, evaluateBadges(listOf(d), ctx(f01, 3, 0, listOf(p("f01", 3), p("f02", 1)), missions)).size)
    }

    @Test fun `first-molecule fires on the matched molecule`() {
        val d = def("water_maker", BadgeTrigger.FirstMolecule("water"))
        assertEquals(1, evaluateBadges(listOf(d), ctx(m("f02", "foundations"), 2, 1, listOf(p("f02", 2)), emptyList(), "water")).size)
    }

    @Test fun `complete-world needs every world mission`() {
        val d = def("foundations_finished", BadgeTrigger.CompleteWorld("foundations"))
        val missions = listOf(m("f01", "foundations"), m("f02", "foundations"), m("c01", "core"))
        assertEquals(0, evaluateBadges(listOf(d), ctx(missions[0], 3, 0, listOf(p("f01", 3)), missions)).size)
        assertEquals(1, evaluateBadges(listOf(d), ctx(missions[1], 3, 0, listOf(p("f01", 3), p("f02", 1)), missions)).size)
    }

    @Test fun `no-hint-clear needs zero hints`() {
        val d = def("no_hint_clear", BadgeTrigger.NoHintClear())
        val f01 = m("f01", "foundations")
        assertEquals(0, evaluateBadges(listOf(d), ctx(f01, 1, 1, listOf(p("f01", 1)), listOf(f01))).size)
        assertEquals(1, evaluateBadges(listOf(d), ctx(f01, 2, 0, listOf(p("f01", 2)), listOf(f01))).size)
    }

    @Test fun `does not re-award`() {
        val d = def("first_steps", BadgeTrigger.FirstMissionComplete)
        val f01 = m("f01", "foundations")
        val earned = listOf(BadgeAward("p1", "first_steps", 1))
        assertEquals(0, evaluateBadges(listOf(d), ctx(f01, 3, 0, listOf(p("f01", 3)), listOf(f01), earned = earned)).size)
    }

    @Test fun `mission-count threshold`() {
        val d = def("five_missions", BadgeTrigger.MissionCount(5))
        val progress = (1..5).map { p("m$it", 2) }
        assertEquals(1, evaluateBadges(listOf(d), ctx(m("m5", "foundations"), 2, 0, progress, progress.map { m(it.missionId, "foundations") })).size)
    }

    @Test fun `perfect-mission needs 3 stars and the right mission`() {
        val d = def("perfect_h", BadgeTrigger.PerfectMission("f01"))
        val f01 = m("f01", "foundations")
        val f02 = m("f02", "foundations")
        assertEquals(1, evaluateBadges(listOf(d), ctx(f01, 3, 0, listOf(p("f01", 3)), listOf(f01))).size)
        assertEquals(0, evaluateBadges(listOf(d), ctx(f01, 2, 0, listOf(p("f01", 2)), listOf(f01))).size)
        assertEquals(0, evaluateBadges(listOf(d), ctx(f02, 3, 0, listOf(p("f02", 3)), listOf(f02))).size)
    }
}

class ProgressionTest {
    @Test fun `unlocked when every prerequisite has a star`() {
        val m = mission(prerequisites = listOf("a", "b"))
        assertTrue(Progression.isMissionUnlocked(mission(), emptyList()))
        assertTrue(!Progression.isMissionUnlocked(m, listOf(MissionProgress("p", "a", 1, 1, 1, 1.0))))
        assertTrue(Progression.isMissionUnlocked(m, listOf("a", "b").map { MissionProgress("p", it, 1, 1, 1, 1.0) }))
    }

    @Test fun `a replay never demotes`() {
        val previous = MissionProgress("p", "m1", 3, completedAt = 100, attempts = 2, bestIndependenceScore = 1.0)
        val replay = calculateScore(true, 2, false, 1) // 1 star
        val merged = Progression.mergeCompletion(previous, "p", "m1", replay, attemptsThisRun = 1, now = 999)
        assertEquals(3, merged.stars)
        assertEquals(100, merged.completedAt)
        assertEquals(3, merged.attempts)
        assertEquals(1.0, merged.bestIndependenceScore)
        val first = Progression.mergeCompletion(null, "p", "m1", replay, 1, now = 999)
        assertEquals(999, first.completedAt)
    }

    @Test fun `badge molecule only for build-molecule missions`() {
        assertEquals("water", Progression.badgeMoleculeFor(mission()))
        assertNull(Progression.badgeMoleculeFor(mission(type = MissionObjectiveType.BUILD_ATOM)))
    }
}
