package com.sentinel.edge.policy

import org.json.JSONObject
import org.junit.Assert.assertEquals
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
}
