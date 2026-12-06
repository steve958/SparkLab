package com.sparklab.data

import com.sparklab.data.db.ParentAccountEntity
import com.sparklab.data.db.SparkLabDatabase
import com.sparklab.engine.auth.ParentAuth
import com.sparklab.engine.model.AdultSession
import com.sparklab.engine.model.AdultSessionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Local parent account (web src/lib/parent-auth.ts). Hashing is CPU-heavy
 * (200 000 PBKDF2 iterations), so it runs on Dispatchers.Default.
 * Error messages are English, as on the web (createParentAccount throws them).
 */
class ParentAccountRepository(private val db: SparkLabDatabase) {

    suspend fun hasAny(): Boolean = db.parents().hasAny()

    /** Returns the normalised email, or throws IllegalArgumentException with the web's message. */
    suspend fun create(email: String, password: String): String = withContext(Dispatchers.Default) {
        val normalized = ParentAuth.normalizeEmail(email)
        require(ParentAuth.validateEmail(normalized)) { "Please enter a valid email address." }
        val policy = ParentAuth.validatePassword(password)
        require(policy.ok) { policy.reasons.joinToString(" ") }
        require(db.parents().get(normalized) == null) { "An account with that email already exists." }
        val salt = ParentAuth.newSaltB64()
        val hash = ParentAuth.deriveHashB64(password, salt)
        db.parents().upsert(ParentAccountEntity(normalized, hash, salt, ParentAuth.ITERATIONS, System.currentTimeMillis(), null))
        normalized
    }

    /** True and records lastLoginAt when the password matches (web verifyParentLogin). */
    suspend fun verify(email: String, password: String): Boolean = withContext(Dispatchers.Default) {
        val account = db.parents().get(ParentAuth.normalizeEmail(email)) ?: return@withContext false
        val candidate = ParentAuth.deriveHashB64(password, account.salt, account.iterations)
        if (!ParentAuth.hashesMatch(candidate, account.passwordHash)) return@withContext false
        db.parents().upsert(account.copy(lastLoginAt = System.currentTimeMillis()))
        true
    }
}

/**
 * The grown-up session: in memory only, 30-minute lifetime, cleared on
 * sign-out or process death (web progressStore.adultSession, not persisted).
 */
class AdultSessionStore {
    private val _session = MutableStateFlow<AdultSession?>(null)
    val session: StateFlow<AdultSession?> = _session.asStateFlow()

    fun signIn(email: String, now: Long = System.currentTimeMillis()) {
        _session.value = AdultSession(AdultSessionType.PARENT, email, now, now + TTL_MS)
    }

    fun signOut() {
        _session.value = null
    }

    fun isLive(now: Long = System.currentTimeMillis()): Boolean = _session.value?.let { it.email != null && it.expiresAt > now } ?: false

    companion object {
        const val TTL_MS = 30 * 60 * 1000L
    }
}
