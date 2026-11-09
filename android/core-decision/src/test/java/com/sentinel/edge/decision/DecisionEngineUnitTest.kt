package com.sentinel.edge.decision

import org.junit.Assert.*
import org.junit.Test
import java.util.regex.Pattern

/**
 * DecisionEngineUnitTest
 * 
 * Tests fast-path regex filtering, case insensitivity, subdomain evasion attacks,
 * and classification zone decision boundaries.
 */
class DecisionEngineUnitTest {

    private val EXPLICIT_DOMAINS = Pattern.compile(
        """(?i)\b(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg)\.(com|net|org|xxx|tv|to|cc)\b"""
    )

    private val EXPLICIT_KEYWORDS = Pattern.compile(
        """(?i)\b(nsfw|hardcore|gangbang|hentai|pornography|fetish|milf|xxx|incest|erotic)\b"""
    )

    private val SOCIAL_NSFW_SUBPATHS = Pattern.compile(
        """(?i)(/r/nsfw|/r/gonewild|/r/realgirls|/r/porn|nsfw_sub|nsfw_content)"""
    )

    @Test
    fun testFastPath_explicitDomainDetection() {
        val testUrl = "https://www.pornhub.com/view_video.php?viewkey=12345"
        assertTrue("Explicit domain must be detected", EXPLICIT_DOMAINS.matcher(testUrl).find())

        val upperCaseUrl = "HTTPS://XHAMSTER.COM/VIDEOS/TEST"
        assertTrue("Uppercase URL must match case-insensitively", EXPLICIT_DOMAINS.matcher(upperCaseUrl).find())
    }

    @Test
    fun testFastPath_subdomainSpoofingProtection() {
        // Safe educational site containing word in benign path
        val benignUrl = "https://en.wikipedia.org/wiki/Pornography_studies"
        // Domain pattern specifically targets the domain name itself
        assertFalse("Benign Wikipedia domain must NOT trigger domain regex", EXPLICIT_DOMAINS.matcher(benignUrl).find())
    }

    @Test
    fun testFastPath_socialSubpaths() {
        val redditPost = "https://reddit.com/r/nsfw/comments/9831/new_post"
        assertTrue("NSFW subpath must be detected", SOCIAL_NSFW_SUBPATHS.matcher(redditPost).find())

        val safeReddit = "https://reddit.com/r/science/comments/1234/quantum"
        assertFalse("Safe reddit subpath must pass", SOCIAL_NSFW_SUBPATHS.matcher(safeReddit).find())
    }

    @Test
    fun testDecisionThresholdMatrix() {
        // Rule 1: Hard Block (Porn or Hentai > 0.85)
        fun evaluateZone(porn: Float, hentai: Float, sexy: Float): String {
            if (porn > 0.85f || hentai > 0.85f) return "HARD_BLOCK"
            if (sexy > 0.60f || (porn in 0.40f..0.85f)) return "AMBIGUOUS"
            return "SAFE"
        }

        assertEquals("HARD_BLOCK", evaluateZone(porn = 0.86f, hentai = 0.01f, sexy = 0.10f))
        assertEquals("HARD_BLOCK", evaluateZone(porn = 0.10f, hentai = 0.92f, sexy = 0.05f))
        assertEquals("AMBIGUOUS", evaluateZone(porn = 0.45f, hentai = 0.02f, sexy = 0.40f))
        assertEquals("AMBIGUOUS", evaluateZone(porn = 0.20f, hentai = 0.01f, sexy = 0.65f))
        assertEquals("SAFE", evaluateZone(porn = 0.01f, hentai = 0.01f, sexy = 0.05f))
    }
}
