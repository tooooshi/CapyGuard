package com.sentinel.edge.interceptor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockOverlayPolicyTest {

    @Test
    fun isHighConfidenceBlock_locksDeterministicRulesAndAllowsVisualMlFalsePositiveEscape() {
        val deterministicReasons = listOf(
            "Explicit Domain: pornhub.com",
            "Explicit Search/URL: porn",
            "Explicit Content Phrase: free porn videos",
            "Explicit Content Density (nsfw, hentai, xxx)",
            "Social NSFW Subpath: /r/nsfw",
            "Reddit NSFW Guard: over18=1",
            "Custom Block Rule: badword",
            "Custom Blocked Website: example.org",
            "🕵️ Incognito / Private Tab Blocked by CapyGuard Zen Shield"
        )
        for (reason in deterministicReasons) {
            assertTrue("Expected deterministic block to stay locked: $reason", BlockOverlayManager.isHighConfidenceBlock(reason))
        }

        val probabilisticMlReasons = listOf(
            "Visual Model: Porn confidence 98%",
            "Visual Model: Hentai confidence 91%",
            "👙 Social Feed Shield (Instagram/Social Feed): Revealing skin-cluster exposure (62%) paused",
            "Vector Memory Match: 92% similarity to learned pattern",
            "🌙 Night Owl Zen Guard: High visual skin exposure (74%) paused during late-night hours"
        )
        for (reason in probabilisticMlReasons) {
            assertFalse("Expected probabilistic ML block to allow Not NSFW (Allow) bypass: $reason", BlockOverlayManager.isHighConfidenceBlock(reason))
        }
    }
}
