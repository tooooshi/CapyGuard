package com.sentinel.edge.policy

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * AccountabilityPasscodeManager
 * 
 * Manages the cryptographic storage and verification of the Accountability Partner Passcode.
 * When armed, all anti-tamper controls (DISALLOW_UNINSTALL_APPS, DISALLOW_FACTORY_RESET,
 * DISALLOW_SAFE_BOOT, accessibility locking) can ONLY be relaxed by entering the partner's passcode.
 */
class AccountabilityPasscodeManager(private val context: Context) {

    companion object {
        private const val TAG = "AccountabilityPasscode"
        private const val PREFS_NAME = "sentinel_accountability_prefs"
        private const val KEY_PASSCODE_HASH = "partner_passcode_hash"
        private const val KEY_SALT = "partner_passcode_salt"
        private const val KEY_IS_ARMED = "is_accountability_armed"
        private const val KEY_PARTNER_NAME = "partner_name"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_timestamp"
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 15 * 60 * 1000L // 15 minutes
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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

    /**
     * Arms the system with a new Partner Passcode.
     * The passcode is salted and hashed using PBKDF2WithHmacSHA256.
     */
    @Synchronized
    fun armLockdown(passcode: String, partnerName: String = "Accountability Partner"): Boolean {
        if (passcode.length < 4) return false

        val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
        val hash = hashPasscode(passcode, salt)

        prefs.edit()
            .putString(KEY_PASSCODE_HASH, toHex(hash))
            .putString(KEY_SALT, toHex(salt))
            .putBoolean(KEY_IS_ARMED, true)
            .putString(KEY_PARTNER_NAME, partnerName)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()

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
            // Reset failed counter
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
            Log.i(TAG, "Accountability passcode verified successfully.")
            return PasscodeVerificationResult(isValid = true)
        } else {
            val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, failed)

            if (failed >= MAX_FAILED_ATTEMPTS) {
                editor.putLong(KEY_LOCKOUT_UNTIL, now + LOCKOUT_DURATION_MS)
                editor.apply()
                Log.w(TAG, "Max passcode attempts reached. Locked out for 15 minutes.")
                return PasscodeVerificationResult(
                    isValid = false,
                    isTemporarilyLocked = true,
                    errorMessage = "5 failed attempts. Locked out for 15 minutes."
                )
            } else {
                editor.apply()
                val attemptsLeft = MAX_FAILED_ATTEMPTS - failed
                return PasscodeVerificationResult(
                    isValid = false,
                    errorMessage = "Incorrect passcode. $attemptsLeft attempts remaining."
                )
            }
        }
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
