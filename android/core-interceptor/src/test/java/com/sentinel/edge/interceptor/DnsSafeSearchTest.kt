package com.sentinel.edge.interceptor

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsSafeSearchTest {

    private fun buildDnsQuery(domain: String, qtype: Int): ByteArray {
        val labels = domain.split(".")
        val qnameBytes = mutableListOf<Byte>()
        for (label in labels) {
            qnameBytes.add(label.length.toByte())
            for (ch in label) {
                qnameBytes.add(ch.code.toByte())
            }
        }
        qnameBytes.add(0)

        val packet = ByteArray(12 + qnameBytes.size + 4)
        packet[0] = 0x12; packet[1] = 0x34 // Transaction ID
        packet[2] = 0x01; packet[3] = 0x00 // RD=1
        packet[4] = 0x00; packet[5] = 0x01 // QDCOUNT=1
        qnameBytes.forEachIndexed { i, b -> packet[12 + i] = b }
        val qtypeOffset = 12 + qnameBytes.size
        packet[qtypeOffset] = ((qtype ushr 8) and 0xFF).toByte()
        packet[qtypeOffset + 1] = (qtype and 0xFF).toByte()
        packet[qtypeOffset + 2] = 0x00
        packet[qtypeOffset + 3] = 0x01 // CLASS IN
        return packet
    }

    @Test
    fun `getSafeSearchVipIpv4 returns VIPs for Google, Bing, and DuckDuckGo`() {
        val googleVip = SentinelDnsVpnService.getSafeSearchVipIpv4("www.google.com")
        assertNotNull(googleVip)
        assertArrayEquals(byteArrayOf(216.toByte(), 239.toByte(), 38, 120), googleVip)

        val bingVip = SentinelDnsVpnService.getSafeSearchVipIpv4("bing.com")
        assertNotNull(bingVip)
        assertArrayEquals(byteArrayOf(204.toByte(), 79, 197.toByte(), 220.toByte()), bingVip)

        val ddgVip = SentinelDnsVpnService.getSafeSearchVipIpv4("duckduckgo.com")
        assertNotNull(ddgVip)
        assertArrayEquals(byteArrayOf(52, 142.toByte(), 124.toByte(), 215.toByte()), ddgVip)

        assertNull(SentinelDnsVpnService.getSafeSearchVipIpv4("reddit.com"))
    }

    @Test
    fun `buildSafeSearchResponse returns A record for QTYPE=1 and NODATA for AAAA`() {
        val googleVip = SentinelDnsVpnService.getSafeSearchVipIpv4("www.google.com")!!

        val aQuery = buildDnsQuery("www.google.com", qtype = 1)
        assertEquals(1, SentinelDnsVpnService.parseDnsQueryType(aQuery))
        val aResp = SentinelDnsVpnService.buildSafeSearchResponse(aQuery, googleVip, qtype = 1)
        assertEquals(1, aResp[7].toInt() and 0xFF) // ANCOUNT = 1
        assertEquals(0, aResp[3].toInt() and 0x0F) // RCODE = NOERROR (0)
        // Last 4 bytes must equal forcesafesearch.google.com VIP
        assertArrayEquals(googleVip, aResp.copyOfRange(aResp.size - 4, aResp.size))

        val aaaaQuery = buildDnsQuery("www.google.com", qtype = 28)
        assertEquals(28, SentinelDnsVpnService.parseDnsQueryType(aaaaQuery))
        val aaaaResp = SentinelDnsVpnService.buildSafeSearchResponse(aaaaQuery, googleVip, qtype = 28)
        assertEquals(0, aaaaResp[7].toInt() and 0xFF) // ANCOUNT = 0 (NODATA)
        assertEquals(0, aaaaResp[3].toInt() and 0x0F) // RCODE = NOERROR (0)
    }
}
