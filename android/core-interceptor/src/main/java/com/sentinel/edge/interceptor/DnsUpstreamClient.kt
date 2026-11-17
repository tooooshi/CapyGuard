package com.sentinel.edge.interceptor

import com.sentinel.edge.decision.ResolvedUpstreamDns
import com.sentinel.edge.decision.UpstreamDnsTransport
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Zero-dependency encrypted upstream DNS client supporting:
 * - RFC 8484 DNS-over-HTTPS (DoH) via HttpsURLConnection (POST application/dns-message)
 * - RFC 7858 DNS-over-TLS (DoT :853) via SSLSocketFactory with 2-byte length framing
 * - Legacy UDP/53 forwarding & optional fallback
 */
object DnsUpstreamClient {

    private const val MIN_DNS_PACKET_BYTES = 12
    private const val MAX_DNS_PACKET_BYTES = 65535
    private const val UDP_BUFFER_BYTES = 4096

    fun frameDotQuery(dnsQuery: ByteArray): ByteArray {
        val len = dnsQuery.size
        val framed = ByteArray(2 + len)
        framed[0] = ((len ushr 8) and 0xFF).toByte()
        framed[1] = (len and 0xFF).toByte()
        System.arraycopy(dnsQuery, 0, framed, 2, len)
        return framed
    }

    fun readDotResponse(input: InputStream): ByteArray? {
        return try {
            val dis = DataInputStream(input)
            val b0 = dis.readUnsignedByte()
            val b1 = dis.readUnsignedByte()
            val len = (b0 shl 8) or b1
            if (len !in MIN_DNS_PACKET_BYTES..MAX_DNS_PACKET_BYTES) {
                return null
            }
            val buf = ByteArray(len)
            dis.readFully(buf)
            buf
        } catch (_: EOFException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isValidDoHUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun forwardDoH(
        dnsQuery: ByteArray,
        dohUrl: String,
        timeoutMs: Int = 2500
    ): ByteArray? {
        if (dnsQuery.size < MIN_DNS_PACKET_BYTES || !isValidDoHUrl(dohUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(dohUrl)
            conn = (url.openConnection() as? HttpsURLConnection)
                ?: (url.openConnection() as? HttpURLConnection)
                ?: return null
            conn.requestMethod = "POST"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.doOutput = true
            conn.useCaches = false
            conn.setRequestProperty("Content-Type", "application/dns-message")
            conn.setRequestProperty("Accept", "application/dns-message")
            conn.setFixedLengthStreamingMode(dnsQuery.size)

            conn.outputStream.use { out ->
                out.write(dnsQuery)
                out.flush()
            }

            if (conn.responseCode !in 200..299) {
                return null
            }
            val resp = conn.inputStream.use { it.readBytes() }
            if (resp.size >= MIN_DNS_PACKET_BYTES) resp else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun forwardDoT(
        dnsQuery: ByteArray,
        host: String,
        port: Int = 853,
        timeoutMs: Int = 2500,
        socketProtector: ((Socket) -> Boolean)? = null
    ): ByteArray? {
        if (dnsQuery.size < MIN_DNS_PACKET_BYTES || host.isBlank()) return null
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            rawSocket = Socket()
            socketProtector?.invoke(rawSocket)
            rawSocket.connect(InetSocketAddress(host, port), timeoutMs)
            rawSocket.soTimeout = timeoutMs

            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            sslSocket = factory.createSocket(rawSocket, host, port, true) as SSLSocket
            sslSocket.soTimeout = timeoutMs
            sslSocket.sslParameters = sslSocket.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
            }
            sslSocket.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, sslSocket.session)) {
                return null
            }

            val framed = frameDotQuery(dnsQuery)
            val out = sslSocket.outputStream
            out.write(framed)
            out.flush()

            readDotResponse(sslSocket.inputStream)
        } catch (_: Exception) {
            null
        } finally {
            try {
                sslSocket?.close()
            } catch (_: Exception) {
            }
            try {
                rawSocket?.close()
            } catch (_: Exception) {
            }
        }
    }

    fun forwardUdp(
        dnsQuery: ByteArray,
        ip: String,
        port: Int = 53,
        timeoutMs: Int = 2500,
        socketProtector: ((DatagramSocket) -> Boolean)? = null
    ): ByteArray? {
        if (dnsQuery.size < MIN_DNS_PACKET_BYTES || ip.isBlank()) return null
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            socketProtector?.invoke(socket)
            socket.soTimeout = timeoutMs
            val addr = InetAddress.getByName(ip)
            val outPacket = DatagramPacket(dnsQuery, dnsQuery.size, addr, port)
            socket.send(outPacket)

            val respBuf = ByteArray(UDP_BUFFER_BYTES)
            val inPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(inPacket)
            if (inPacket.length >= MIN_DNS_PACKET_BYTES) {
                respBuf.copyOf(inPacket.length)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            socket?.close()
        }
    }

    fun forward(
        dnsQuery: ByteArray,
        endpoint: ResolvedUpstreamDns,
        timeoutMs: Int = 2500,
        udpSocketProtector: ((DatagramSocket) -> Boolean)? = null,
        tcpSocketProtector: ((Socket) -> Boolean)? = null
    ): ByteArray? {
        val primary = when (endpoint.transport) {
            UpstreamDnsTransport.DOH -> forwardDoH(dnsQuery, endpoint.dohUrl, timeoutMs)
            UpstreamDnsTransport.DOT -> forwardDoT(
                dnsQuery = dnsQuery,
                host = endpoint.dotHost,
                port = endpoint.dotPort,
                timeoutMs = timeoutMs,
                socketProtector = tcpSocketProtector
            )
            UpstreamDnsTransport.UDP -> forwardUdp(
                dnsQuery = dnsQuery,
                ip = endpoint.udpFallbackIp,
                timeoutMs = timeoutMs,
                socketProtector = udpSocketProtector
            )
        }
        if (primary != null) return primary

        return if (endpoint.transport != UpstreamDnsTransport.UDP && endpoint.allowUdpFallback) {
            forwardUdp(
                dnsQuery = dnsQuery,
                ip = endpoint.udpFallbackIp,
                timeoutMs = timeoutMs,
                socketProtector = udpSocketProtector
            )
        } else {
            null
        }
    }
}
