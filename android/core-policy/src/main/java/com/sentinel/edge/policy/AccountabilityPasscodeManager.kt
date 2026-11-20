package com.sentinel.edge.policy

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.sentinel.edge.common.EncryptedPrefsStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AccountabilityPasscodeManager
 *
 * Manages the cryptographic storage and verification of the Accountability Partner Passcode
 * and offline HMAC-SHA256 challenge-response unlock tokens.
 * When armed, all anti-tamper controls (DISALLOW_UNINSTALL_APPS, DISALLOW_FACTORY_RESET,
 * DISALLOW_SAFE_BOOT, accessibility locking) can ONLY be relaxed by entering the partner's
 * passcode or a valid time-bound offline unlock token signed with the shared remote secret.
 */
class AccountabilityPasscodeManager(
    context: Context,
    prefsOverride: SharedPreferences? = null
) {

    companion object {
        private const val TAG = "AccountabilityPasscode"
        private const val PREFS_NAME = "sentinel_accountability_prefs"
        private const val ENCRYPTED_PREFS_NAME = "sentinel_accountability_prefs_enc"
        private const val KEY_PASSCODE_HASH = "partner_passcode_hash"
        private const val KEY_SALT = "partner_passcode_salt"
        private const val KEY_IS_ARMED = "is_accountability_armed"
        private const val KEY_PARTNER_NAME = "partner_name"
        private const val KEY_REMOTE_SECRET = "partner_remote_secret"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_timestamp"
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 15 * 60 * 1000L // 15 minutes
        const val BUCKET_DURATION_MS = 10 * 60 * 1000L // 10 minutes
        private const val CHALLENGE_PREFIX = "CG1-"
        private const val CHALLENGE_URI_PREFIX = "capyguard://challenge/"
        private val CHALLENGE_REGEX = Regex("^CG1-([0-9A-F]{8})-(\\d+)$")
        private val EIGHT_DIGITS_REGEX = Regex("^\\d{8}$")

        fun getChallengeBucket(nowMs: Long = System.currentTimeMillis()): Long =
            Math.floorDiv(nowMs, BUCKET_DURATION_MS)

        fun generateChallenge(nowMs: Long = System.currentTimeMillis()): String {
            val bytes = ByteArray(4).apply { SecureRandom().nextBytes(this) }
            val nonce = bytes.joinToString("") { "%02X".format(it) }
            return "$CHALLENGE_PREFIX$nonce-${getChallengeBucket(nowMs)}"
        }

        fun toChallengeUri(challenge: String): String {
            val normalized = normalizeChallenge(challenge) ?: challenge.trim()
            return "$CHALLENGE_URI_PREFIX$normalized"
        }

        fun normalizeChallenge(raw: String): String? {
            var trimmed = raw.trim()
            if (trimmed.lowercase().startsWith(CHALLENGE_URI_PREFIX)) {
                trimmed = trimmed.substring(CHALLENGE_URI_PREFIX.length)
            }
            val upper = trimmed.uppercase()
            val match = CHALLENGE_REGEX.matchEntire(upper) ?: return null
            val bucket = match.groupValues[2].toLongOrNull() ?: return null
            if (bucket < 0L) return null
            return "$CHALLENGE_PREFIX${match.groupValues[1]}-$bucket"
        }

        fun generateUnlockToken(secret: String, rawChallenge: String): String? {
            val cleanSecret = secret.trim()
            if (cleanSecret.isEmpty()) return null
            val normalized = normalizeChallenge(rawChallenge) ?: return null
            val bucketStr = normalized.substringAfterLast('-')
            val canonicalInput = "capyguard-unlock-v1|$normalized|$bucketStr"

            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(cleanSecret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val digest = mac.doFinal(canonicalInput.toByteArray(Charsets.UTF_8))

            val unsigned =
                ((digest[0].toLong() and 0xFFL) shl 24) or
                    ((digest[1].toLong() and 0xFFL) shl 16) or
                    ((digest[2].toLong() and 0xFFL) shl 8) or
                    (digest[3].toLong() and 0xFFL)
            return (unsigned % 100_000_000L).toString().padStart(8, '0')
        }

        fun verifyUnlockToken(
            secret: String,
            rawChallenge: String,
            rawToken: String,
            nowMs: Long = System.currentTimeMillis()
        ): TokenVerificationResult {
            val currentBucket = getChallengeBucket(nowMs)
            val normalized = normalizeChallenge(rawChallenge)
                ?: return TokenVerificationResult(
                    valid = false,
                    reason = "invalid_challenge",
                    normalizedChallenge = null,
                    challengeBucket = null,
                    currentBucket = currentBucket
                )

            val challengeBucket = normalized.substringAfterLast('-').toLongOrNull()
                ?: return TokenVerificationResult(
                    valid = false,
                    reason = "invalid_challenge",
                    normalizedChallenge = null,
                    challengeBucket = null,
                    currentBucket = currentBucket
                )

            val cleanedToken = rawToken.replace(Regex("[\\s-]"), "")
            if (!EIGHT_DIGITS_REGEX.matches(cleanedToken)) {
                return TokenVerificationResult(
                    valid = false,
                    reason = "invalid_token_format",
                    normalizedChallenge = normalized,
                    challengeBucket = challengeBucket,
                    currentBucket = currentBucket
                )
            }

            val delta = currentBucket - challengeBucket
            if (delta < 0L) {
                return TokenVerificationResult(
                    valid = false,
                    reason = "future_challenge",
                    normalizedChallenge = normalized,
                    challengeBucket = challengeBucket,
                    currentBucket = currentBucket
                )
            }
            if (delta > 1L) {
                return TokenVerificationResult(
                    valid = false,
                    reason = "expired_challenge",
                    normalizedChallenge = normalized,
                    challengeBucket = challengeBucket,
                    currentBucket = currentBucket
                )
            }

            val expected = generateUnlockToken(secret, normalized)
                ?: return TokenVerificationResult(
                    valid = false,
                    reason = "missing_secret",
                    normalizedChallenge = normalized,
                    challengeBucket = challengeBucket,
                    currentBucket = currentBucket
                )

            val isMatch = MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                cleanedToken.toByteArray(Charsets.UTF_8)
            )
            return TokenVerificationResult(
                valid = isMatch,
                reason = if (isMatch) "valid" else "token_mismatch",
                normalizedChallenge = normalized,
                challengeBucket = challengeBucket,
                currentBucket = currentBucket
            )
        }
    }

    private val prefs: SharedPreferences = prefsOverride
        ?: EncryptedPrefsStore.openEncryptedPrefs(
            context = context.applicationContext,
            legacyPrefsName = PREFS_NAME,
            encryptedPrefsName = ENCRYPTED_PREFS_NAME
        )

    /**
     * Checks if the device is currently locked under an active Accountability Partner setup.
     */
    fun isLockdownArmed(): Boolean {
        return prefs.getBoolean(KEY_IS_ARMED, false) && hasPasscodeSet()
    }

    fun hasPasscodeSet(): Boolean {
        return prefs.getString(KEY_PASSCODE_HASH, null) != null
    }

    fun getPartnerName(): String {
        return prefs.getString(KEY_PARTNER_NAME, "Accountability Partner") ?: "Accountability Partner"
    }

    fun hasRemoteSecret(): Boolean {
        return !prefs.getString(KEY_REMOTE_SECRET, null).isNullOrBlank()
    }

    fun getRemoteSecret(): String? {
        return prefs.getString(KEY_REMOTE_SECRET, null)?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun setRemoteSecret(remoteSecret: String?) {
        val clean = remoteSecret?.trim()?.takeIf { it.length >= 8 }
        prefs.edit().apply {
            if (clean != null) {
                putString(KEY_REMOTE_SECRET, clean)
            } else {
                remove(KEY_REMOTE_SECRET)
            }
        }.apply()
    }

    /**
     * Arms the system with a new Partner Passcode and optional remote unlock secret.
     * The passcode is salted and hashed using PBKDF2WithHmacSHA256.
     */
    @Synchronized
    fun armLockdown(
        passcode: String,
        partnerName: String = "Accountability Partner",
        remoteSecret: String? = null
    ): Boolean {
        if (passcode.length < 4) return false

        val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val hash = hashPasscode(passcode, salt)
        val cleanSecret = remoteSecret?.trim()?.takeIf { it.length >= 8 }

        prefs.edit().apply {
            putString(KEY_PASSCODE_HASH, toHex(hash))
            putString(KEY_SALT, toHex(salt))
            putBoolean(KEY_IS_ARMED, true)
            putString(KEY_PARTNER_NAME, partnerName)
            putInt(KEY_FAILED_ATTEMPTS, 0)
            putLong(KEY_LOCKOUT_UNTIL, 0L)
            if (cleanSecret != null) {
                putString(KEY_REMOTE_SECRET, cleanSecret)
            } else {
                remove(KEY_REMOTE_SECRET)
            }
        }.apply()

        Log.i(TAG, "Accountability Lockdown armed successfully by partner: $partnerName")
        return true
    }

    /**
     * Verifies the entered passcode against the stored cryptographic salt and hash.
     */
    @Synchronized
    fun verifyPasscode(inputPasscode: String): PasscodeVerificationResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (now < lockoutUntil) {
            val remainingSec = (lockoutUntil - now) / 1000
            return PasscodeVerificationResult(
                isValid = false,
                isTemporarilyLocked = true,
                errorMessage = "Too many failed attempts. Try again in ${remainingSec / 60}m ${remainingSec % 60}s."
            )
        }

        val storedHashHex = prefs.getString(KEY_PASSCODE_HASH, null)
        val storedSaltHex = prefs.getString(KEY_SALT, null)

        if (storedHashHex == null || storedSaltHex == null) {
            return PasscodeVerificationResult(
                isValid = false,
                errorMessage = "No partner passcode configured."
            )
        }

        val salt = fromHex(storedSaltHex)
        val computedHash = hashPasscode(inputPasscode, salt)
        val computedHashHex = toHex(computedHash)

        if (computedHashHex == storedHashHex) {
            resetFailedAttempts()
            Log.i(TAG, "Accountability passcode verified successfully.")
            return PasscodeVerificationResult(isValid = true)
        } else {
            return recordFailedAttempt(now, "Incorrect passcode")
        }
    }

    /**
     * Verifies an offline partner unlock token against the stored remote secret and current 10-minute bucket.
     * Shares the exact same 5-attempt / 15-minute brute-force lockout as PIN verification.
     */
    @Synchronized
    fun verifyChallengeToken(
        challenge: String,
        token: String,
        nowMs: Long = System.currentTimeMillis()
    ): PasscodeVerificationResult {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (nowMs < lockoutUntil) {
            val remainingSec = (lockoutUntil - nowMs) / 1000
            return PasscodeVerificationResult(
                isValid = false,
                isTemporarilyLocked = true,
                errorMessage = "Too many failed attempts. Try again in ${remainingSec / 60}m ${remainingSec % 60}s."
            )
        }

        val secret = getRemoteSecret()
            ?: return PasscodeVerificationResult(
                isValid = false,
                errorMessage = "No remote partner secret configured."
            )

        val result = verifyUnlockToken(secret, challenge, token, nowMs)
        if (result.valid) {
            resetFailedAttempts()
            Log.i(TAG, "Accountability offline unlock token verified successfully.")
            return PasscodeVerificationResult(isValid = true)
        }

        val label = when (result.reason) {
            "expired_challenge" -> "Challenge expired (older than 20 minutes). Refresh challenge."
            "future_challenge" -> "Device clock mismatch with challenge."
            "invalid_token_format" -> "Enter an 8-digit unlock token."
            "invalid_challenge" -> "Invalid challenge code."
            else -> "Incorrect offline unlock token"
        }
        return recordFailedAttempt(nowMs, label)
    }

    /**
     * Disarms the lockdown, requiring valid partner passcode verification first.
     */
    @Synchronized
    fun disarmLockdown(passcode: String): Boolean {
        val result = verifyPasscode(passcode)
        if (!result.isValid) return false

        prefs.edit()
            .putBoolean(KEY_IS_ARMED, false)
            .apply()
        Log.i(TAG, "Accountability lockdown disarmed.")
        return true
    }

    /**
     * Disarms the lockdown using a valid offline HMAC-SHA256 partner unlock token.
     */
    @Synchronized
    fun disarmLockdownWithToken(
        challenge: String,
        token: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val result = verifyChallengeToken(challenge, token, nowMs)
        if (!result.isValid) return false

        prefs.edit()
            .putBoolean(KEY_IS_ARMED, false)
            .apply()
        Log.i(TAG, "Accountability lockdown disarmed via offline partner token.")
        return true
    }

    private fun resetFailedAttempts() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    private fun recordFailedAttempt(now: Long, baseMessage: String): PasscodeVerificationResult {
        val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, failed)

        return if (failed >= MAX_FAILED_ATTEMPTS) {
            editor.putLong(KEY_LOCKOUT_UNTIL, now + LOCKOUT_DURATION_MS)
            editor.apply()
            Log.w(TAG, "Max passcode/token attempts reached. Locked out for 15 minutes.")
            PasscodeVerificationResult(
                isValid = false,
                isTemporarilyLocked = true,
                errorMessage = "5 failed attempts. Locked out for 15 minutes."
            )
        } else {
            editor.apply()
            val attemptsLeft = MAX_FAILED_ATTEMPTS - failed
            PasscodeVerificationResult(
                isValid = false,
                errorMessage = "$baseMessage. $attemptsLeft attempts remaining."
            )
        }
    }

    private fun hashPasscode(passcode: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passcode.toCharArray(), salt, 10000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun fromHex(hex: String): ByteArray {
        val result = ByteArray(hex.length / 2)
        for (i in result.indices) {
            result[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return result
    }
}

data class PasscodeVerificationResult(
    val isValid: Boolean,
    val isTemporarilyLocked: Boolean = false,
    val errorMessage: String? = null
)

data class TokenVerificationResult(
    val valid: Boolean,
    val reason: String,
    val normalizedChallenge: String?,
    val challengeBucket: Long?,
    val currentBucket: Long
)
