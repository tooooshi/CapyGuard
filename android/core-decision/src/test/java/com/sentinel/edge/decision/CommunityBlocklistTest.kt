package com.sentinel.edge.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader

class CommunityBlocklistTest {

    @Test
    fun parsesHostsPlainAdBlockAndDeduplicates() {
        val raw = """
            # Comment line
            ! AdBlock comment
            [Adblock Plus 2.0]
            127.0.0.1 localhost
            ::1 ip6-localhost
            0.0.0.0 bad-hosts.com # inline comment
            127.0.0.1 BAD-HOSTS.COM
            *.wildcard-bad.org
            .leadingdot.net
            ||adblock-domain.io^
            ||adblock-options.tv^${'$'}third-party
            @@||exception-allow.com^
            example.com##.ad-banner
            https://PathStrip.org/foo/bar
        """.trimIndent()

        val parsed = CommunityBlocklistParser.parseStream(BufferedReader(StringReader(raw)))
        assertEquals(
            setOf(
                "bad-hosts.com",
                "wildcard-bad.org",
                "leadingdot.net",
                "adblock-domain.io",
                "adblock-options.tv",
                "pathstrip.org"
            ),
            parsed
        )
        assertNull(CommunityBlocklistParser.parseLine("127.0.0.1 localhost"))
        assertNull(CommunityBlocklistParser.parseLine("@@||allow.com^"))
        assertNull(CommunityBlocklistParser.parseLine("site.com##.cosmetic"))
    }

    @Test
    fun subdomainMatchingAndNonSuffixSafety() {
        val set = setOf("bad.com", "sub.evil.org")
        assertTrue(CommunityBlocklistParser.isDomainBlocked("bad.com", set))
        assertTrue(CommunityBlocklistParser.isDomainBlocked("cdn.sub.bad.com.", set))
        assertTrue(CommunityBlocklistParser.isDomainBlocked("a.sub.evil.org", set))
        assertFalse(CommunityBlocklistParser.isDomainBlocked("notbad.com", set))
        assertFalse(CommunityBlocklistParser.isDomainBlocked("evil.org", set))
    }

    @Test
    fun enforcesMaxDomainsMemoryBound() {
        val sb = StringBuilder()
        for (i in 0 until 200) {
            sb.append("domain").append(i).append(".example\n")
        }
        val parsed = CommunityBlocklistParser.parseStream(
            BufferedReader(StringReader(sb.toString())),
            maxDomains = 50
        )
        assertEquals(50, parsed.size)
    }

    @Test
    fun lookupPerformanceUnder1MsWith100kDomains() {
        val set = HashSet<String>(131_072)
        for (i in 0 until 100_000) {
            set.add("blocked-$i.example.com")
        }
        val queries = Array(1000) { idx ->
            when (idx % 3) {
                0 -> "blocked-${idx * 50}.example.com"
                1 -> "cdn.sub.blocked-${idx * 50}.example.com"
                else -> "safe-$idx.wikipedia.org"
            }
        }
        val startNs = System.nanoTime()
        var hits = 0
        for (q in queries) {
            if (CommunityBlocklistParser.isDomainBlocked(q, set)) hits++
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertTrue("Expected hits > 0", hits > 0)
        assertTrue("1000 lookups took ${elapsedMs}ms (>1000ms budget)", elapsedMs < 1000.0)
    }
}
