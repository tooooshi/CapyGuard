package com.sentinel.edge.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpstreamDnsConfigTest {

    @Test
    fun sanitizeNextDnsProfileId_acceptsValidAndStripsUrls() {
        assertEquals("abc123", UpstreamDnsResolver.sanitizeNextDnsProfileId("abc123"))
        assertEquals("my-id_99", UpstreamDnsResolver.sanitizeNextDnsProfileId("  my-id_99  "))
        assertEquals("ab12cd", UpstreamDnsResolver.sanitizeNextDnsProfileId("https://dns.nextdns.io/ab12cd"))
        assertEquals("ab12cd", UpstreamDnsResolver.sanitizeNextDnsProfileId("ab12cd.dns.nextdns.io"))
    }

    @Test
    fun sanitizeNextDnsProfileId_rejectsInvalidOrInjectionInputs() {
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId(""))
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId("   "))
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId("ab"))
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId("abc/def"))
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId("abc?foo=bar"))
        assertNull(UpstreamDnsResolver.sanitizeNextDnsProfileId("a".repeat(33)))
    }

    @Test
    fun resolveEffectiveEndpoint_fallsBackToCloudflareWhenNextDnsIdInvalid() {
        val resolved = UpstreamDnsResolver.resolveEffectiveEndpoint(
            provider = UpstreamDnsProvider.NEXTDNS,
            transport = UpstreamDnsTransport.DOH,
            nextDnsProfileId = "bad/id",
            allowUdpFallback = true
        )
        assertEquals(UpstreamDnsProvider.CLOUDFLARE_FAMILY, resolved.provider)
        assertEquals("https://family.cloudflare-dns.com/dns-query", resolved.dohUrl)
        assertEquals("family.cloudflare-dns.com", resolved.dotHost)
        assertEquals("1.1.1.3", resolved.udpFallbackIp)
    }

    @Test
    fun resolveEffectiveEndpoint_formatsValidNextDnsEndpoints() {
        val resolved = UpstreamDnsResolver.resolveEffectiveEndpoint(
            provider = UpstreamDnsProvider.NEXTDNS,
            transport = UpstreamDnsTransport.DOT,
            nextDnsProfileId = "https://dns.nextdns.io/xyz789",
            allowUdpFallback = false
        )
        assertEquals(UpstreamDnsProvider.NEXTDNS, resolved.provider)
        assertEquals(UpstreamDnsTransport.DOT, resolved.transport)
        assertEquals("https://dns.nextdns.io/xyz789", resolved.dohUrl)
        assertEquals("xyz789.dns.nextdns.io", resolved.dotHost)
        assertEquals(853, resolved.dotPort)
        assertEquals(false, resolved.allowUdpFallback)
    }

    @Test
    fun getPrivateDnsHostname_returnsExpectedHostForAllProviders() {
        assertEquals(
            "family.cloudflare-dns.com",
            UpstreamDnsResolver.getPrivateDnsHostname(UpstreamDnsProvider.CLOUDFLARE_FAMILY, "")
        )
        assertEquals(
            "dns.quad9.net",
            UpstreamDnsResolver.getPrivateDnsHostname(UpstreamDnsProvider.QUAD9, "")
        )
        assertEquals(
            "family.adguard-dns.com",
            UpstreamDnsResolver.getPrivateDnsHostname(UpstreamDnsProvider.ADGUARD_FAMILY, "")
        )
        assertEquals(
            "cafe42.dns.nextdns.io",
            UpstreamDnsResolver.getPrivateDnsHostname(UpstreamDnsProvider.NEXTDNS, "cafe42")
        )
    }
}
