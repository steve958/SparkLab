package com.sparklab.engine.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Parent-account password hashing. Port of the web's src/lib/parent-auth.ts,
 * byte-compatible with it: PBKDF2-HMAC-SHA-256, 200 000 iterations, 16-byte
 * random salt, 256-bit output, standard base64, password encoded as UTF-8.
 *
 * PBKDF2 is implemented directly on HmacSHA256 rather than through a
 * SecretKeyFactory, because Android providers have differed in how they
 * encode non-ASCII password characters. Verified against a Node/WebCrypto
 * vector in ParentAuthTest.
 */
object ParentAuth {
    const val ITERATIONS = 200_000
    private const val HASH_BYTES = 32
    private const val SALT_BYTES = 16

    data class PasswordPolicy(val ok: Boolean, val reasons: List<String>)

    fun normalizeEmail(email: String) = email.trim().lowercase()

    /** Same regex as the web. */
    fun validateEmail(email: String) = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(normalizeEmail(email))

    /** Lenient on character mix, strict on length (web validatePassword). English reasons, as on the web. */
    fun validatePassword(password: String): PasswordPolicy {
        val reasons = buildList {
            if (password.length < 8) add("Use at least 8 characters.")
            if (password.length > 200) add("Keep it under 200 characters.")
        }
        return PasswordPolicy(reasons.isEmpty(), reasons)
    }

    fun newSaltB64(random: SecureRandom = SecureRandom()): String =
        Base64.getEncoder().encodeToString(ByteArray(SALT_BYTES).also(random::nextBytes))

    fun deriveHashB64(password: String, saltB64: String, iterations: Int = ITERATIONS): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
        val salt = Base64.getDecoder().decode(saltB64)
        // One output block suffices: HMAC-SHA-256 yields exactly 32 bytes.
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val t = u.copyOf()
        repeat(iterations - 1) {
            u = mac.doFinal(u)
            for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        return Base64.getEncoder().encodeToString(t.copyOf(HASH_BYTES))
    }

    /** Constant-time comparison of two base64 hashes. */
    fun hashesMatch(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
