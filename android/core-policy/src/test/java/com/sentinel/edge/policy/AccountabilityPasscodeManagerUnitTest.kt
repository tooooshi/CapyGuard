package com.sentinel.edge.policy

import android.content.SharedPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AccountabilityPasscodeManagerUnitTest {

    private fun loadFixture(): JSONObject {
        val candidates = listOf(
            File("../fixtures/partner-token-parity.json"),
            File("../../fixtures/partner-token-parity.json"),
            File("fixtures/partner-token-parity.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find fixtures/partner-token-parity.json from ${File(".").absolutePath}")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun parityTokenCasesMatchFixture() {
        val root = loadFixture()
        val cases = root.getJSONArray("tokenCases")
        assertTrue(cases.length() > 0)

        for (i in 0 until cases.length()) {
            val tc = cases.getJSONObject(i)
            val id = tc.getString("id")
            val secret = tc.getString("secret")
            val challenge = tc.getString("challenge")
            val nowMs = tc.getLong("nowMs")
            val inputToken = tc.getString("inputToken")
            val expectedValid = tc.getBoolean("expectedValid")
            val expectedReason = tc.getString("expectedReason")

            if (!tc.isNull("expectedGeneratedToken")) {
                val expectedToken = tc.getString("expectedGeneratedToken")
                assertEquals(
                    "Generated token mismatch for $id",
                    expectedToken,
                    AccountabilityPasscodeManager.generateUnlockToken(secret, challenge)
                )
            }

            val result = AccountabilityPasscodeManager.verifyUnlockToken(
                secret = secret,
                rawChallenge = challenge,
                rawToken = inputToken,
                nowMs = nowMs
            )
            assertEquals("Valid mismatch for $id", expectedValid, result.valid)
            assertEquals("Reason mismatch for $id", expectedReason, result.reason)
        }
    }

    @Test
    fun challengeGenerationAndUriNormalization() {
        val nowMs = 1_700_000_000_000L
        val challenge = AccountabilityPasscodeManager.generateChallenge(nowMs)
        assertTrue(challenge.startsWith("CG1-"))
        val uri = AccountabilityPasscodeManager.toChallengeUri(challenge)
        assertTrue(uri.startsWith("capyguard://challenge/CG1-"))
        assertEquals(challenge, AccountabilityPasscodeManager.normalizeChallenge(uri))
        assertNotNull(AccountabilityPasscodeManager.normalizeChallenge(challenge.lowercase()))
        assertNull(AccountabilityPasscodeManager.normalizeChallenge("bad-challenge"))
    }

    @Test
    fun armLockdownEnforcesNumericPinAndDisarmsCleanly() {
        val manager = AccountabilityPasscodeManager(InMemorySharedPreferences())
        assertFalse(manager.armLockdown("12ab"))
        assertFalse(manager.armLockdown("12 4"))
        assertFalse(manager.armLockdown("123"))

        assertTrue(manager.armLockdown("1234", partnerName = "Alex"))
        assertTrue(manager.isLockdownArmed())
        assertFalse(manager.verifyPasscode("9999", nowMs = 1_000L).isValid)
        assertTrue(manager.disarmLockdown("1234", nowMs = 2_000L))
        assertFalse(manager.isLockdownArmed())
    }

    @Test
    fun cooldownExpiryResetsFailedAttemptsSoNextGuessDoesNotImmediatelyRelock() {
        val manager = AccountabilityPasscodeManager(InMemorySharedPreferences())
        assertTrue(manager.armLockdown("1234"))

        var now = 1_700_000_000_000L
        repeat(4) { attempt ->
            val res = manager.verifyPasscode("0000", nowMs = now + attempt)
            assertFalse(res.isValid)
            assertFalse(res.isTemporarilyLocked)
        }

        val lockoutHit = manager.verifyPasscode("0000", nowMs = now + 4)
        assertFalse(lockoutHit.isValid)
        assertTrue(lockoutHit.isTemporarilyLocked)

        // During cooldown, even the correct PIN is temporarily blocked
        val duringCooldown = manager.verifyPasscode("1234", nowMs = now + 60_000L)
        assertFalse(duringCooldown.isValid)
        assertTrue(duringCooldown.isTemporarilyLocked)

        // After 15-minute cooldown expires, counter resets to 0 instead of relocking on 1st failure
        now += AccountabilityPasscodeManager.LOCKOUT_DURATION_MS + 1_000L
        val afterCooldownWrong = manager.verifyPasscode("9999", nowMs = now)
        assertFalse(afterCooldownWrong.isValid)
        assertFalse(afterCooldownWrong.isTemporarilyLocked)
        assertTrue(
            "Expected 4 attempts remaining, got: ${afterCooldownWrong.errorMessage}",
            afterCooldownWrong.errorMessage?.contains("4 attempts remaining") == true
        )

        val afterCooldownRight = manager.verifyPasscode("1234", nowMs = now + 1_000L)
        assertTrue(afterCooldownRight.isValid)
        assertFalse(afterCooldownRight.isTemporarilyLocked)
    }

    @Test
    fun malformedInputsAndExpiredChallengesDoNotConsumeLockoutAttempts() {
        val manager = AccountabilityPasscodeManager(InMemorySharedPreferences())
        val secret = "CAPY-1234567890AB"
        assertTrue(manager.armLockdown("1234", remoteSecret = secret))

        val now = 1_700_000_000_000L
        val freshChallenge = AccountabilityPasscodeManager.generateChallenge(now)
        val expiredChallenge = AccountabilityPasscodeManager.generateChallenge(
            now - (AccountabilityPasscodeManager.BUCKET_DURATION_MS * 3)
        )

        // 10 malformed PINs / tokens / expired challenges must never lock out the user
        repeat(10) {
            val badPin = manager.verifyPasscode("12", nowMs = now)
            assertFalse(badPin.isTemporarilyLocked)

            val shortToken = manager.verifyChallengeToken(freshChallenge, "1234", nowMs = now)
            assertFalse(shortToken.isTemporarilyLocked)

            val expired = manager.verifyChallengeToken(expiredChallenge, "12345678", nowMs = now)
            assertFalse(expired.isTemporarilyLocked)
        }

        // Real 4-digit PIN still works immediately
        assertTrue(manager.verifyPasscode("1234", nowMs = now).isValid)

        // 5 genuine 8-digit token mismatches do trigger lockout
        repeat(4) {
            val wrong = manager.verifyChallengeToken(freshChallenge, "00000000", nowMs = now)
            assertFalse(wrong.isTemporarilyLocked)
        }
        val fifth = manager.verifyChallengeToken(freshChallenge, "00000000", nowMs = now)
        assertTrue(fifth.isTemporarilyLocked)
    }
}

private class InMemorySharedPreferences : SharedPreferences {
    private val store = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = store.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? =
        (store[key] as? String) ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (store[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = (store[key] as? Int) ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = (store[key] as? Long) ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = (store[key] as? Float) ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        (store[key] as? Boolean) ?: defValue
    override fun contains(key: String?): Boolean = store.containsKey(key)
    override fun edit(): SharedPreferences.Editor = InMemoryEditor(store)
    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    private class InMemoryEditor(
        private val target: MutableMap<String, Any?>
    ) : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clearFirst = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = values?.toSet()
        }
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = null
        }
        override fun clear(): SharedPreferences.Editor = apply {
            clearFirst = true
        }
        override fun commit(): Boolean {
            if (clearFirst) target.clear()
            for ((k, v) in pending) {
                if (v == null) target.remove(k) else target[k] = v
            }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}
