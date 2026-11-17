package com.sentinel.edge.decision

enum class UpstreamDnsProvider(
    val id: String,
    val label: String,
    val dohUrlTemplate: String,
    val dotHostTemplate: String,
    val udpFallbackIp: String
) {
    CLOUDFLARE_FAMILY(
        id = "cloudflare_family",
        label = "Cloudflare Family (1.1.1.3)",
        dohUrlTemplate = "https://family.cloudflare-dns.com/dns-query",
        dotHostTemplate = "family.cloudflare-dns.com",
        udpFallbackIp = "1.1.1.3"
    ),
    QUAD9(
        id = "quad9",
        label = "Quad9 Security (9.9.9.9)",
        dohUrlTemplate = "https://dns.quad9.net/dns-query",
        dotHostTemplate = "dns.quad9.net",
        udpFallbackIp = "9.9.9.9"
    ),
    ADGUARD_FAMILY(
        id = "adguard_family",
        label = "AdGuard Family",
        dohUrlTemplate = "https://family.adguard-dns.com/dns-query",
        dotHostTemplate = "family.adguard-dns.com",
        udpFallbackIp = "94.140.14.15"
    ),
    NEXTDNS(
        id = "nextdns",
        label = "NextDNS (Custom Profile)",
        dohUrlTemplate = "https://dns.nextdns.io/%s",
        dotHostTemplate = "%s.dns.nextdns.io",
        udpFallbackIp = "1.1.1.3"
    );

    companion object {
        fun fromId(id: String?): UpstreamDnsProvider {
            return values().firstOrNull { it.id == id } ?: CLOUDFLARE_FAMILY
        }
    }
}

enum class UpstreamDnsTransport(
    val id: String,
    val label: String
) {
    DOH("doh", "DNS-over-HTTPS (DoH)"),
    DOT("dot", "DNS-over-TLS (DoT :853)"),
    UDP("udp", "Plain UDP (:53 Legacy)");

    companion object {
        fun fromId(id: String?): UpstreamDnsTransport {
            return values().firstOrNull { it.id == id } ?: DOH
        }
    }
}

data class ResolvedUpstreamDns(
    val provider: UpstreamDnsProvider,
    val transport: UpstreamDnsTransport,
    val dohUrl: String,
    val dotHost: String,
    val dotPort: Int = 853,
    val udpFallbackIp: String,
    val allowUdpFallback: Boolean
)

object UpstreamDnsResolver {
    private val NEXTDNS_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,32}$")

    fun sanitizeNextDnsProfileId(raw: String): String? {
        var cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://dns.nextdns.io/")
            .removePrefix("http://dns.nextdns.io/")
            .removePrefix("dns.nextdns.io/")
            .removeSuffix(".dns.nextdns.io")
            .trim('/')
            .trim()
        return if (NEXTDNS_ID_REGEX.matches(cleaned)) cleaned else null
    }

    fun resolveEffectiveEndpoint(
        provider: UpstreamDnsProvider,
        transport: UpstreamDnsTransport,
        nextDnsProfileId: String,
        allowUdpFallback: Boolean = true
    ): ResolvedUpstreamDns {
        val effectiveProvider = if (provider == UpstreamDnsProvider.NEXTDNS) {
            val sanitized = sanitizeNextDnsProfileId(nextDnsProfileId)
            if (sanitized != null) {
                return ResolvedUpstreamDns(
                    provider = UpstreamDnsProvider.NEXTDNS,
                    transport = transport,
                    dohUrl = UpstreamDnsProvider.NEXTDNS.dohUrlTemplate.format(sanitized),
                    dotHost = UpstreamDnsProvider.NEXTDNS.dotHostTemplate.format(sanitized),
                    dotPort = 853,
                    udpFallbackIp = UpstreamDnsProvider.NEXTDNS.udpFallbackIp,
                    allowUdpFallback = allowUdpFallback
                )
            }
            UpstreamDnsProvider.CLOUDFLARE_FAMILY
        } else {
            provider
        }

        return ResolvedUpstreamDns(
            provider = effectiveProvider,
            transport = transport,
            dohUrl = effectiveProvider.dohUrlTemplate,
            dotHost = effectiveProvider.dotHostTemplate,
            dotPort = 853,
            udpFallbackIp = effectiveProvider.udpFallbackIp,
            allowUdpFallback = allowUdpFallback
        )
    }

    fun getPrivateDnsHostname(
        provider: UpstreamDnsProvider,
        nextDnsProfileId: String
    ): String {
        return resolveEffectiveEndpoint(
            provider = provider,
            transport = UpstreamDnsTransport.DOT,
            nextDnsProfileId = nextDnsProfileId,
            allowUdpFallback = true
        ).dotHost
    }
}
