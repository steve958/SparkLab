package com.sparklab.engine

import com.sparklab.engine.auth.ParentAuth
import com.sparklab.engine.game.Progression
import com.sparklab.engine.game.Progression.MasteryStatus
import com.sparklab.engine.model.AgeBand
import com.sparklab.engine.model.MasteryCheckResult
import com.sparklab.engine.model.MasteryPhase
import com.sparklab.engine.model.MissionProgress
import com.sparklab.engine.model.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParentAuthTest {
    /**
     * Vector produced with Node's crypto.pbkdf2Sync (same algorithm as the
     * web's WebCrypto deriveBits): salt = bytes 0..15, 200 000 iterations,
     * SHA-256, 32 bytes. The non-ASCII letters pin the UTF-8 encoding, so a
     * parent account created on the web verifies on Android and vice versa.
     */
    @Test fun `hash matches the web implementation byte for byte`() {
        assertEquals(
            "FUSx1Tc+7kVqZsaWFmKr0VB+oPgF1s6JduVKjytNqh8=",
            ParentAuth.deriveHashB64("Correct-Horse-9 ŠĐž", "AAECAwQFBgcICQoLDA0ODw==", 200_000),
        )
    }

    @Test fun `salts are random and 16 bytes`() {
        val a = ParentAuth.newSaltB64()
        assertEquals(16, java.util.Base64.getDecoder().decode(a).size)
        assertTrue(a != ParentAuth.newSaltB64())
    }

    @Test fun `email and password rules match the web`() {
        assertTrue(ParentAuth.validateEmail("  Parent@Example.org "))
        assertFalse(ParentAuth.validateEmail("parent@example"))
        assertFalse(ParentAuth.validateEmail("a b@c.d"))
        assertEquals("parent@example.org", ParentAuth.normalizeEmail("  Parent@Example.org "))
        assertFalse(ParentAuth.validatePassword("short").ok)
        assertTrue(ParentAuth.validatePassword("long enough").ok)
        assertFalse(ParentAuth.validatePassword("x".repeat(201)).ok)
    }

    @Test fun `hash comparison`() {
        assertTrue(ParentAuth.hashesMatch("abc=", "abc="))
        assertFalse(ParentAuth.hashesMatch("abc=", "abd="))
        assertFalse(ParentAuth.hashesMatch("abc=", "abc=="))
    }
}

class WorldProgressTest {
    private val world = World("w1", "World", "", AgeBand.AGES_8_10, "#3b82f6", emptyList(), listOf("a", "b", "c"))
    private val missions = listOf(mission("a", "w1"), mission("b", "w1", prerequisites = listOf("a")), mission("c", "w1"), mission("x", "w2"))
    private fun p(id: String, stars: Int) = MissionProgress("p", id, stars, 1, 1, 1.0)
    private fun result(phase: MasteryPhase, correct: Int) = MasteryCheckResult("p", "w1", phase, correct, 3, 1)

    @Test fun `world stats count only the world's missions`() {
        val s = Progression.worldStats(world, missions, listOf(p("a", 3), p("x", 2), p("c", 0)))
        assertEquals(Progression.WorldStats("w1", 3, 1, 3, 9), s)
        assertTrue(s.isStarted)
        assertFalse(s.isMastered)
    }

    @Test fun `next up mission skips locked and starred ones`() {
        val w1 = Progression.worldMissions("w1", missions)
        assertEquals("a", Progression.nextUpMission(w1, emptyList())?.missionId)
        // "b" unlocks once "a" has a star; "c" is unlocked from the start but comes later.
        assertEquals("b", Progression.nextUpMission(w1, listOf(p("a", 1)))?.missionId)
        assertNull(Progression.nextUpMission(w1, listOf(p("a", 1), p("b", 2), p("c", 3))))
    }

    @Test fun `next up world is the first not mastered`() {
        val done = Progression.WorldStats("a", 2, 2, 6, 6)
        val todo = Progression.WorldStats("b", 2, 0, 0, 6)
        assertEquals(1, Progression.nextUpWorldIndex(listOf(done, todo)))
        assertEquals(-1, Progression.nextUpWorldIndex(listOf(done)))
    }

    @Test fun `mastery status follows the web's four states`() {
        val fresh = Progression.WorldStats("w1", 3, 0, 0, 9)
        val started = fresh.copy(completed = 1)
        val mastered = fresh.copy(completed = 3)
        assertEquals(MasteryStatus.PreAvailable(started = false), Progression.masteryStatus("w1", fresh, emptyList()))
        assertEquals(MasteryStatus.PreAvailable(started = true), Progression.masteryStatus("w1", started, emptyList()))
        assertIs<MasteryStatus.PreDone>(Progression.masteryStatus("w1", started, listOf(result(MasteryPhase.PRE, 1))))
        assertEquals(MasteryStatus.PostAvailable(null), Progression.masteryStatus("w1", mastered, emptyList()))
        val done = Progression.masteryStatus("w1", mastered, listOf(result(MasteryPhase.PRE, 1), result(MasteryPhase.POST, 3)))
        assertIs<MasteryStatus.PostDone>(done)
        assertEquals(3, done.post.correctCount)
    }
}
