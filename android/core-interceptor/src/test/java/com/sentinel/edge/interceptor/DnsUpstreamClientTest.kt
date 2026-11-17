package com.sentinel.edge.interceptor

import com.sentinel.edge.decision.ResolvedUpstreamDns
import com.sentinel.edge.decision.UpstreamDnsProvider
import com.sentinel.edge.decision.UpstreamDnsTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

class DnsUpstreamClientTest {

    private fun sampleDnsQuery(): ByteArray = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(), 0x03, 'c'.code.toByte(),
        'o'.code.toByte(), 'm'.code.toByte(), 0x00, 0x00, 0x01, 0x00, 0x01
    )

    @Test
    fun frameDotQuery_prependsBigEndianTwoByteLength() {
        val query = sampleDnsQuery()
        val framed = DnsUpstreamClient.frameDotQuery(query)
        assertEquals(2 + query.size, framed.size)
        val encodedLen = ((framed[0].toInt() and 0xFF) shl 8) or (framed[1].toInt() and 0xFF)
        assertEquals(query.size, encodedLen)
        assertArrayEquals(query, framed.copyOfRange(2, framed.size))
    }

    @Test
    fun readDotResponse_parsesValidAndRejectsInvalidFrames() {
        val payload = sampleDnsQuery()
        val framed = DnsUpstreamClient.frameDotQuery(payload)
        val parsed = DnsUpstreamClient.readDotResponse(ByteArrayInputStream(framed))
        assertNotNull(parsed)
        assertArrayEquals(payload, parsed)

        // Length < 12 is invalid DNS packet
        val tooShort = byteArrayOf(0x00, 0x05, 1, 2, 3, 4, 5)
        assertNull(DnsUpstreamClient.readDotResponse(ByteArrayInputStream(tooShort)))

        // Truncated stream
        val truncated = byteArrayOf(0x00, 0x10, 1, 2, 3)
        assertNull(DnsUpstreamClient.readDotResponse(ByteArrayInputStream(truncated)))
    }

    @Test
    fun isValidDoHUrl_requiresHttpsAndHost() {
        assertTrue(DnsUpstreamClient.isValidDoHUrl("https://family.cloudflare-dns.com/dns-query"))
        assertTrue(DnsUpstreamClient.isValidDoHUrl("https://dns.nextdns.io/abc123"))
        assertFalse(DnsUpstreamClient.isValidDoHUrl("http://family.cloudflare-dns.com/dns-query"))
        assertFalse(DnsUpstreamClient.isValidDoHUrl("https:///dns-query"))
        assertFalse(DnsUpstreamClient.isValidDoHUrl(""))
    }

    @Test
    fun forwardUdp_roundTripsLocalDatagramServer() {
        val query = sampleDnsQuery()
        val expectedResp = query.copyOf().apply { this[2] = 0x81.toByte() }
        val serverSocket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val executor = Executors.newSingleThreadExecutor()
        try {
            executor.submit {
                val buf = ByteArray(512)
                val packet = DatagramPacket(buf, buf.size)
                serverSocket.receive(packet)
                val reply = DatagramPacket(expectedResp, expectedResp.size, packet.address, packet.port)
                serverSocket.send(reply)
            }
            var protectorCalled = false
            val actual = DnsUpstreamClient.forwardUdp(
                dnsQuery = query,
                ip = "127.0.0.1",
                port = port,
                timeoutMs = 1500,
                socketProtector = {
                    protectorCalled = true
                    true
                }
            )
            assertTrue(protectorCalled)
            assertNotNull(actual)
            assertArrayEquals(expectedResp, actual)
        } finally {
            serverSocket.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun forward_respectsUdpFallbackFlagWhenEncryptedFails() {
        val query = sampleDnsQuery()
        val endpointNoFallback = ResolvedUpstreamDns(
            provider = UpstreamDnsProvider.CLOUDFLARE_FAMILY,
            transport = UpstreamDnsTransport.DOH,
            dohUrl = "http://invalid-scheme.local/dns-query",
            dotHost = "127.0.0.1",
            dotPort = 1,
            udpFallbackIp = "127.0.0.1",
            allowUdpFallback = false
        )
        assertNull(DnsUpstreamClient.forward(query, endpointNoFallback, timeoutMs = 200))
    }
}
