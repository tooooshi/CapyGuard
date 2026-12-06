package com.sentinel.edge.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class CapyGuardUrlsTest {

    @Test
    fun capyGuardUrls_areValidHttpsUrls() {
        val urls = listOf(
            CapyGuardUrls.REPO_URL,
            CapyGuardUrls.ISSUES_URL,
            CapyGuardUrls.ISSUE_VOICE_URL,
            CapyGuardUrls.ISSUE_CHOOSE_URL
        )

        for (url in urls) {
            val uri = URI.create(url)
            assertEquals("https", uri.scheme)
            assertEquals("github.com", uri.host)
            assertTrue("Expected URI path to start with /tooooshi/CapyGuard", uri.path.startsWith("/tooooshi/CapyGuard"))
        }
    }

    @Test
    fun issueUrls_targetExpectedEndpointsAndTemplates() {
        assertEquals("https://github.com/tooooshi/CapyGuard/issues", CapyGuardUrls.ISSUES_URL)
        assertEquals("https://github.com/tooooshi/CapyGuard/issues/new?template=quick_voice_bug.yml", CapyGuardUrls.ISSUE_VOICE_URL)
        assertEquals("https://github.com/tooooshi/CapyGuard/issues/new/choose", CapyGuardUrls.ISSUE_CHOOSE_URL)

        val voiceUri = URI.create(CapyGuardUrls.ISSUE_VOICE_URL)
        assertEquals("template=quick_voice_bug.yml", voiceUri.query)
    }
}
