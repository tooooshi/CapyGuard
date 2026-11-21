package com.sentinel.edge.interceptor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.sentinel.edge.decision.CustomFilterManager
import com.sentinel.edge.decision.UpstreamDnsTransport
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * SentinelDnsVpnService
 *
 * Lightweight local DNS Sinkhole VpnService:
 * - Routes ONLY DNS queries (10.111.222.2/32) through the local tun0 interface; all normal
 *   HTTP/HTTPS/video traffic flows at 100% native Wi-Fi/5G speed without passing through the VPN.
 * - Blocks adult, cam, hentai, OnlyFans-leak, and user-custom-blocked domains at the DNS layer
 *   with an instant local NXDOMAIN response (< 0.1ms) — covering FLAG_SECURE apps & WebViews.
 * - Forwards allowed DNS queries via a protected socket to Cloudflare for Families (1.1.1.3:53)
 *   for secondary upstream adult/malware protection.
 */
class SentinelDnsVpnService : VpnService() {

    companion object {
        private const val TAG = "CapyGuardDnsVpn"
        const val ACTION_START = "com.sentinel.edge.DNS_VPN_START"
        const val ACTION_STOP = "com.sentinel.edge.DNS_VPN_STOP"

        private const val VPN_ADDRESS = "10.111.222.1"
        private const val VIRTUAL_DNS = "10.111.222.2"
        private const val CHANNEL_ID = "capyguard_dns_shield"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var isRunning: Boolean = false
            private set

        private val blockedCounter = AtomicInteger(0)
        fun getBlockedDnsCount(): Int = blockedCounter.get()

        const val PACKAGE_ANDROID_AUTO = "com.google.android.projection.gearhead"

        val DEFAULT_DISALLOWED_PACKAGES = listOf(
            PACKAGE_ANDROID_AUTO
        )

        fun getDisallowedPackages(appPackageName: String): List<String> {
            return listOf(appPackageName) + DEFAULT_DISALLOWED_PACKAGES
        }

        private val ADULT_DOMAIN_KEYWORDS = Regex(
            """(?i)(^|\.)(pornhub|xvideos|xnxx|redtube|xhamster|onlyfans|chaturbate|erome|rule34|nhentai|spankbang|youporn|beeg|eporner|tnaflix|hqporner|brazzers|bangbros|realitykings|naughtyamerica|stripchat|bongacams|camsoda|livejasmin|myfreecams|cam4|fapello|simpcity|coomer|kemono|hanime|hentaihaven|e-hentai|exhentai|hitomi|tsumino|fakku|motherless|xmovies8|txxx|hclips|upornia|vporn|drtuber|nuvid|keezmovies|extremetube|porntrex|thumbzilla|ixxx|porn300|fuq|sunporno|alohatube|tube8|xtube|pornmd|porndig|pornhd|pornerbros|spankwire|4tube|slutload|motherless|fux|ashemaletube|javhd|javlibrary|missav|jable|supjav|18comic|jmcomic|luscious|sankakucomplex|gelbooru|danbooru|yande\.re|konachan|literotica|sexstories|xnxx2|xvideos2|xvideos3|pornhubpremium|fansly|manyvids|clips4sale|iwantclips|chaturbate\.eu|stripchat\.com|jerkmate|flingster|omegle|camwhores|thothub|leakgirls|erothots|nsfwalbum|scrolller|redgifs|gfycat|exoclick|juicyads|trafficjunky|plugrush|ero-advertising|popads|propellerads|adsterra|clickadilla|hilltopads|crakrevenue|bongacash|stripcash|awempire|tsyndicate|realsrv|trafficstars|adxpansion)\."""
        )

        private val ADULT_DOMAIN_SUBSTRINGS = listOf(
            "porn", "xxx", "hentai", "nsfw", "camgirl", "stripchat", "chaturbate",
            "xvideos", "xnxx", "redtube", "xhamster", "spankbang", "onlyfans",
            "youporn", "brazzers", "erome", "nhentai", "rule34", "fapello", "redgifs",
            "exoclick", "juicyads", "trafficjunky", "crakrevenue", "bongacash", "stripcash"
        )

        // Bounded LRU cache for built-in adult domain regex/substring lookups
        private val builtInDomainCache = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
                return size > 512
            }
        }

        fun shouldBlockDomain(domain: String, customFilterManager: CustomFilterManager? = null): Boolean {
            val clean = domain.trim().lowercase().trimEnd('.')
            if (clean.isEmpty() || !clean.contains('.')) return false

            // 1. Respect user whitelist (in-memory cached in CustomFilterManager)
            val whitelisted = customFilterManager?.getWhitelistedDomains().orEmpty()
            if (whitelisted.any { w -> clean == w || clean.endsWith(".$w") }) {
                return false
            }

            // 2. Check user custom blocklist (in-memory cached in CustomFilterManager)
            val customBlocked = customFilterManager?.getCustomBlockedTerms().orEmpty()
            if (customBlocked.any { term -> term.isNotEmpty() && clean.contains(term) }) {
                return true
            }

            // 2B. Check subscribed Community Blocklist (O(1) HashSet lookup, after whitelist)
            if (customFilterManager?.isDomainInCommunityBlocklist(clean) == true) {
                return true
            }

            // 3. Built-in adult domain regex + substring match with O(1) LRU cache
            synchronized(builtInDomainCache) {
                builtInDomainCache[clean]?.let { return it }
            }

            val blocked = ADULT_DOMAIN_KEYWORDS.containsMatchIn(clean) ||
                    ADULT_DOMAIN_SUBSTRINGS.any { token -> clean.contains(token) }

            synchronized(builtInDomainCache) {
                builtInDomainCache[clean] = blocked
            }
            return blocked
        }

        private val SAFE_SEARCH_VIP_IPV4: Map<String, ByteArray> = mapOf(
            "google.com" to byteArrayOf(216.toByte(), 239.toByte(), 38, 120),
            "www.google.com" to byteArrayOf(216.toByte(), 239.toByte(), 38, 120),
            "m.google.com" to byteArrayOf(216.toByte(), 239.toByte(), 38, 120),
            "bing.com" to byteArrayOf(204.toByte(), 79, 197.toByte(), 220.toByte()),
            "www.bing.com" to byteArrayOf(204.toByte(), 79, 197.toByte(), 220.toByte()),
            "duckduckgo.com" to byteArrayOf(52, 142.toByte(), 124.toByte(), 215.toByte()),
            "www.duckduckgo.com" to byteArrayOf(52, 142.toByte(), 124.toByte(), 215.toByte())
        )

        fun getSafeSearchVipIpv4(domain: String): ByteArray? {
            val clean = domain.trim().lowercase().trimEnd('.')
            return SAFE_SEARCH_VIP_IPV4[clean]
        }

        internal fun findDnsQuestionEnd(dns: ByteArray): Int? {
            if (dns.size < 17) return null
            var idx = 12
            var safety = 0
            while (idx < dns.size && safety < 64) {
                safety++
                val labelLen = dns[idx].toInt() and 0xFF
                if (labelLen == 0) {
                    idx++
                    break
                }
                if ((labelLen and 0xC0) != 0) {
                    idx += 2
                    break
                }
                idx += 1 + labelLen
            }
            return if (idx + 4 <= dns.size) idx + 4 else null
        }

        fun parseDnsQueryType(dns: ByteArray): Int? {
            val qEnd = findDnsQuestionEnd(dns) ?: return null
            val qTypeOffset = qEnd - 4
            return ((dns[qTypeOffset].toInt() and 0xFF) shl 8) or (dns[qTypeOffset + 1].toInt() and 0xFF)
        }

        fun buildSafeSearchResponse(query: ByteArray, ipv4: ByteArray, qtype: Int): ByteArray {
            val qEnd = findDnsQuestionEnd(query)
            if (qEnd == null || ipv4.size != 4) {
                val resp = query.copyOf()
                if (resp.size >= 12) {
                    val rd = resp[2].toInt() and 0x01
                    resp[2] = (0x80 or rd).toByte()
                    resp[3] = 0x80.toByte()
                    resp[6] = 0; resp[7] = 0
                    resp[8] = 0; resp[9] = 0
                    resp[10] = 0; resp[11] = 0
                }
                return resp
            }

            if (qtype != 1) {
                // Return NOERROR with 0 answers (NODATA) for AAAA/HTTPS so browser uses IPv4 SafeSearch VIP
                val resp = query.copyOfRange(0, qEnd)
                val rd = resp[2].toInt() and 0x01
                resp[2] = (0x80 or rd).toByte()
                resp[3] = 0x80.toByte()
                resp[6] = 0; resp[7] = 0
                resp[8] = 0; resp[9] = 0
                resp[10] = 0; resp[11] = 0
                return resp
            }

            val resp = ByteArray(qEnd + 16)
            System.arraycopy(query, 0, resp, 0, qEnd)
            val rd = resp[2].toInt() and 0x01
            resp[2] = (0x80 or rd).toByte()
            resp[3] = 0x80.toByte() // RA=1, RCODE=0 (NOERROR)
            resp[6] = 0; resp[7] = 1 // ANCOUNT = 1
            resp[8] = 0; resp[9] = 0
            resp[10] = 0; resp[11] = 0

            // Answer RR: Name ptr (0xC00C), TYPE=A (1), CLASS=IN (1), TTL=300s, RDLENGTH=4, RDATA=ipv4
            resp[qEnd] = 0xC0.toByte()
            resp[qEnd + 1] = 0x0C
            resp[qEnd + 2] = 0x00
            resp[qEnd + 3] = 0x01
            resp[qEnd + 4] = 0x00
            resp[qEnd + 5] = 0x01
            resp[qEnd + 6] = 0x00
            resp[qEnd + 7] = 0x00
            resp[qEnd + 8] = 0x01
            resp[qEnd + 9] = 0x2C
            resp[qEnd + 10] = 0x00
            resp[qEnd + 11] = 0x04
            System.arraycopy(ipv4, 0, resp, qEnd + 12, 4)
            return resp
        }
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var workerThread: Thread? = null
    private var forwardPool: ExecutorService? = null
    private lateinit var customFilterManager: CustomFilterManager

    override fun onCreate() {
        super.onCreate()
        customFilterManager = CustomFilterManager(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopDnsVpn()
            return START_NOT_STICKY
        }

        if (customFilterManager.isVpnCoexistenceModeEnabled()) {
            Log.i(TAG, "VPN Coexistence Mode enabled — skipping local VpnService")
            startForegroundNotification()
            stopDnsVpn()
            return START_NOT_STICKY
        }

        if (!isRunning) {
            startForegroundNotification()
            startDnsVpn()
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "CapyGuard DNS Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Local zero-telemetry DNS adult content sinkhole"
            }
            manager.createNotificationChannel(channel)
        }

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = if (launchIntent != null) {
            PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else null

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val resolved = customFilterManager.getResolvedUpstreamDns()
        val transportLabel = when (resolved.transport) {
            UpstreamDnsTransport.DOH -> "Encrypted DoH"
            UpstreamDnsTransport.DOT -> "Encrypted DoT :853"
            UpstreamDnsTransport.UDP -> "UDP :53"
        }

        val notification = builder
            .setContentTitle("CapyGuard DNS Shield Active")
            .setContentText("$transportLabel via ${resolved.provider.label}")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .apply {
                if (pendingIntent != null) setContentIntent(pendingIntent)
            }
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun startDnsVpn() {
        try {
            val builder = Builder()
                .setSession("CapyGuard Local DNS Shield")
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(VIRTUAL_DNS)
                .addRoute(VIRTUAL_DNS, 32)
                .setMtu(1500)
                .setBlocking(true)
                .allowBypass()

            // Exclude CapyGuard itself and services requiring local Wi-Fi Direct (e.g. Android Auto error 21)
            for (pkg in getDisallowedPackages(packageName)) {
                try {
                    builder.addDisallowedApplication(pkg)
                } catch (_: Exception) {
                    // Package not installed on device or disallowed failed; safely ignore
                }
            }

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                Log.w(TAG, "Failed to establish VpnService interface (user may not have granted permission).")
                stopSelf()
                return
            }

            isRunning = true
            forwardPool = Executors.newFixedThreadPool(4)

            val tunFd = vpnInterface!!
            workerThread = Thread({
                runPacketLoop(tunFd)
            }, "CapyGuardDnsLoop").apply { start() }

            Log.i(TAG, "CapyGuard Local DNS Sinkhole VPN started.")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting DNS VPN", e)
            stopDnsVpn()
        }
    }

    private fun runPacketLoop(tunFd: ParcelFileDescriptor) {
        val input = FileInputStream(tunFd.fileDescriptor)
        val output = FileOutputStream(tunFd.fileDescriptor)
        val buffer = ByteArray(32767)

        while (isRunning && !Thread.currentThread().isInterrupted) {
            try {
                val length = input.read(buffer)
                if (length <= 0) continue

                val packet = buffer.copyOf(length)
                // Must be IPv4 (version == 4) and UDP (protocol == 17)
                if (length < 28) continue
                val version = (packet[0].toInt() ushr 4) and 0x0F
                if (version != 4) continue

                val ihl = (packet[0].toInt() and 0x0F) * 4
                if (ihl < 20 || length < ihl + 8) continue
                val protocol = packet[9].toInt() and 0xFF
                if (protocol != 17) continue // UDP only

                val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
                if (dstPort != 53) continue // DNS only

                val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or (packet[ihl + 5].toInt() and 0xFF)
                val dnsOffset = ihl + 8
                val dnsLen = minOf(udpLen - 8, length - dnsOffset)
                if (dnsLen < 12) continue

                val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLen)
                val domain = parseDnsQueryDomain(dnsPayload)

                if (domain != null && shouldBlockDomain(domain, customFilterManager)) {
                    blockedCounter.incrementAndGet()
                    customFilterManager.recordInterception()
                    Log.w(TAG, "DNS Sinkhole blocked domain: $domain")
                    val nxDomain = buildNxDomainResponse(dnsPayload)
                    val responsePacket = wrapUdpIpv4Response(packet, ihl, nxDomain)
                    synchronized(output) {
                        output.write(responsePacket)
                    }
                } else {
                    val safeSearchVip = domain?.let { getSafeSearchVipIpv4(it) }
                    if (safeSearchVip != null) {
                        val qtype = parseDnsQueryType(dnsPayload) ?: 1
                        val safeResp = buildSafeSearchResponse(dnsPayload, safeSearchVip, qtype)
                        val responsePacket = wrapUdpIpv4Response(packet, ihl, safeResp)
                        synchronized(output) {
                            output.write(responsePacket)
                        }
                    } else {
                        forwardPool?.execute {
                            val upstreamResp = forwardDnsToUpstream(dnsPayload)
                            if (upstreamResp != null && isRunning) {
                                val responsePacket = wrapUdpIpv4Response(packet, ihl, upstreamResp)
                                try {
                                    synchronized(output) {
                                        output.write(responsePacket)
                                    }
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                if (isRunning) {
                    Log.w(TAG, "DNS packet loop exception: ${e.message}")
                }
                break
            }
        }
    }

    private fun parseDnsQueryDomain(dns: ByteArray): String? {
        if (dns.size < 13) return null
        val qdCount = ((dns[4].toInt() and 0xFF) shl 8) or (dns[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        val sb = StringBuilder()
        var idx = 12
        var safety = 0
        while (idx < dns.size && safety < 64) {
            safety++
            val labelLen = dns[idx].toInt() and 0xFF
            if (labelLen == 0) break
            if ((labelLen and 0xC0) != 0) break // compression pointer
            idx++
            if (idx + labelLen > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                sb.append((dns[idx + i].toInt() and 0xFF).toChar())
            }
            idx += labelLen
        }
        return sb.toString().ifEmpty { null }
    }

    private fun buildNxDomainResponse(query: ByteArray): ByteArray {
        val resp = query.copyOf()
        if (resp.size >= 12) {
            // QR=1 (0x80), preserve RD (0x01)
            val rd = resp[2].toInt() and 0x01
            resp[2] = (0x80 or rd).toByte()
            // RA=1 (0x80), RCODE=3 (NXDOMAIN)
            resp[3] = (0x80 or 0x03).toByte()
            // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
            resp[6] = 0; resp[7] = 0
            resp[8] = 0; resp[9] = 0
            resp[10] = 0; resp[11] = 0
        }
        return resp
    }

    private fun forwardDnsToUpstream(dnsQuery: ByteArray): ByteArray? {
        val endpoint = customFilterManager.getResolvedUpstreamDns()
        return DnsUpstreamClient.forward(
            dnsQuery = dnsQuery,
            endpoint = endpoint,
            udpSocketProtector = { socket -> protect(socket) },
            tcpSocketProtector = { socket -> protect(socket) }
        )
    }

    private fun wrapUdpIpv4Response(requestPacket: ByteArray, reqIhl: Int, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLen = ipHeaderLen + udpHeaderLen + dnsResponse.size
        val out = ByteArray(totalLen)

        // IPv4 Header
        out[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        out[1] = 0x00
        out[2] = ((totalLen ushr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[4] = requestPacket[4]
        out[5] = requestPacket[5]
        out[6] = 0x40 // Don't fragment
        out[7] = 0x00
        out[8] = 64   // TTL
        out[9] = 17   // UDP
        out[10] = 0
        out[11] = 0

        // Swap src and dst IP addresses
        System.arraycopy(requestPacket, 16, out, 12, 4) // new src = old dst
        System.arraycopy(requestPacket, 12, out, 16, 4) // new dst = old src

        // Compute IPv4 Header Checksum
        var sum = 0
        for (i in 0 until ipHeaderLen step 2) {
            val word = ((out[i].toInt() and 0xFF) shl 8) or (out[i + 1].toInt() and 0xFF)
            sum += word
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val checksum = sum.inv() and 0xFFFF
        out[10] = ((checksum ushr 8) and 0xFF).toByte()
        out[11] = (checksum and 0xFF).toByte()

        // UDP Header: Swap src and dst ports
        out[20] = requestPacket[reqIhl + 2]
        out[21] = requestPacket[reqIhl + 3]
        out[22] = requestPacket[reqIhl]
        out[23] = requestPacket[reqIhl + 1]

        val udpLen = udpHeaderLen + dnsResponse.size
        out[24] = ((udpLen ushr 8) and 0xFF).toByte()
        out[25] = (udpLen and 0xFF).toByte()
        out[26] = 0 // Checksum 0 is valid in IPv4 UDP
        out[27] = 0

        System.arraycopy(dnsResponse, 0, out, ipHeaderLen + udpHeaderLen, dnsResponse.size)
        return out
    }

    private fun stopDnsVpn() {
        isRunning = false
        try {
            workerThread?.interrupt()
            workerThread = null
        } catch (_: Exception) {
        }
        try {
            forwardPool?.shutdownNow()
            forwardPool = null
        } catch (_: Exception) {
        }
        try {
            vpnInterface?.close()
            vpnInterface = null
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopDnsVpn()
        super.onDestroy()
    }
}
