package com.sentinel.edge.decision

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CustomFilterPolicyUnitTest {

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
    fun parityPolicyCasesMatchFixture() {
        val root = loadFixture()
        val cases = root.getJSONArray("policyCases")
        assertTrue(cases.length() > 0)

        for (i in 0 until cases.length()) {
            val pc = cases.getJSONObject(i)
            val id = pc.getString("id")
            val json = pc.getString("json")
            val expectedValid = pc.getBoolean("expectedValid")

            val parsed = CustomFilterManager.parsePolicyJson(json)
            if (!expectedValid) {
                assertNull("Expected null for invalid policyCase $id", parsed)
                continue
            }

            assertNotNull("Expected non-null for policyCase $id", parsed)
            val snapshot = parsed!!

            val expectedBlocked = pc.getJSONArray("expectedCustomBlockedTerms")
            assertEquals(expectedBlocked.length(), snapshot.customBlockedTerms.size)
            for (j in 0 until expectedBlocked.length()) {
                assertEquals(expectedBlocked.getString(j), snapshot.customBlockedTerms[j])
            }

            val expectedWhitelist = pc.getJSONArray("expectedWhitelistedDomains")
            assertEquals(expectedWhitelist.length(), snapshot.whitelistedDomains.size)
            for (j in 0 until expectedWhitelist.length()) {
                assertEquals(expectedWhitelist.getString(j), snapshot.whitelistedDomains[j])
            }

            assertEquals(pc.getBoolean("expectedNightOwlMode"), snapshot.nightOwlMode)
            assertEquals(pc.getInt("expectedNightStartHour"), snapshot.nightStartHour)
            assertEquals(pc.getInt("expectedNightEndHour"), snapshot.nightEndHour)

            val reExported = CustomFilterManager.serializePolicyJson(snapshot, snapshot.exportedAtMs)
            val reparsed = CustomFilterManager.parsePolicyJson(reExported)
            assertEquals("Round-trip mismatch for $id", snapshot, reparsed)
        }
    }

    @Test
    fun targetedElementCoverPolicyDefaultsTrueAndRoundTrips() {
        val legacyJson = """
            {
              "schema": "capyguard-policy-v1",
              "exportedAtMs": 1700000000000,
              "customBlockedTerms": [],
              "whitelistedDomains": ["wikipedia.org"],
              "guards": {
                "incognitoGuard": true,
                "settingsSelfDefense": true,
                "nightOwlMode": true,
                "socialFeedShield": true,
                "nightStartHour": 23,
                "nightEndHour": 6
              }
            }
        """.trimIndent()
        val legacyParsed = CustomFilterManager.parsePolicyJson(legacyJson)
        assertNotNull(legacyParsed)
        assertTrue("Legacy policy without targetedElementCover must default to true", legacyParsed!!.targetedElementCover)

        val disabledSnapshot = legacyParsed.copy(targetedElementCover = false)
        val serialized = CustomFilterManager.serializePolicyJson(disabledSnapshot, disabledSnapshot.exportedAtMs)
        val reparsed = CustomFilterManager.parsePolicyJson(serialized)
        assertNotNull(reparsed)
        assertFalse("Disabled targetedElementCover must round-trip as false", reparsed!!.targetedElementCover)
        assertEquals(disabledSnapshot, reparsed)
    }
}
