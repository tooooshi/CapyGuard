package com.sentinel.edge.decision

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

enum class CommunityBlocklistPreset(
    val id: String,
    val label: String,
    val url: String?
) {
    NONE("none", "Off (Built-in rules only)", null),
    HAGEZI_NSFW(
        "hagezi_nsfw",
        "HaGeZi NSFW / Adult",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/domains/nsfw.txt"
    ),
    STEVENBLACK_PORN(
        "stevenblack_porn",
        "StevenBlack Adult Hosts",
        "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn/hosts"
    ),
    HAGEZI_LIGHT(
        "hagezi_light",
        "HaGeZi Light (Ads & Trackers)",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/domains/light.txt"
    ),
    CUSTOM("custom", "Custom HTTPS URL", null);

    companion object {
        fun fromId(id: String?): CommunityBlocklistPreset {
            return entries.firstOrNull { it.id == id } ?: NONE
        }
    }
}

object CommunityBlocklistParser {
    const val MAX_DOMAINS = 150_000
    const val MAX_DOWNLOAD_BYTES = 15 * 1024 * 1024L // 15 MB

    private val IGNORED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "local",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback"
    )

    private val IP_LITERAL_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
    private val DOMAIN_LABEL_REGEX = Regex("^[a-z0-9-]+$")
    private val URL_TOKEN_REGEX = Regex("""(?i)\b(?:https?://)?([a-z0-9.-]+\.[a-z]{2,})(?::\d+)?(?:/[^\s]*)?""")

    fun parseLine(rawLine: String): String? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("#") || trimmed.startsWith("!") || trimmed.startsWith("[")) return null
        if (trimmed.startsWith("@@")) return null
        if (trimmed.contains("##") || trimmed.contains("#@#") || trimmed.contains("#?#")) return null

        val noInlineComment = trimmed.substringBefore('#').trim()
        if (noInlineComment.isEmpty()) return null

        var token = noInlineComment
        // Hosts format: e.g. "0.0.0.0 bad.com" or "127.0.0.1 bad.com" or "::1 bad.com"
        val parts = noInlineComment.split(Regex("\\s+"))
        if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::1" || parts[0] == "::")) {
            token = parts[1]
        } else if (parts.size > 1) {
            // Unexpected multi-token line
            return null
        }

        // AdBlock format: ||domain.com^ or ||domain.com^$third-party
        if (token.startsWith("||")) {
            token = token.removePrefix("||")
                .substringBefore('^')
                .substringBefore('$')
                .trimEnd('|')
        }

        // Scheme / wildcard / path / port cleanup
        token = token.lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("*.")
            .removePrefix(".")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')
            .trimEnd('.')

        if (token.length !in 3..253) return null
        if (token in IGNORED_HOSTS) return null
        if (IP_LITERAL_REGEX.matches(token)) return null
        if (!token.contains('.')) return null

        val labels = token.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || !DOMAIN_LABEL_REGEX.matches(it) }) {
            return null
        }
        return token
    }

    fun parseStream(reader: BufferedReader, maxDomains: Int = MAX_DOMAINS): Set<String> {
        val result = HashSet<String>(minOf(maxDomains, 16_384))
        reader.forEachLine { line ->
            if (result.size >= maxDomains) return@forEachLine
            val domain = parseLine(line)
            if (domain != null) {
                result.add(domain)
            }
        }
        return result
    }

    fun isDomainBlocked(domain: String, blockedSet: Set<String>): Boolean {
        if (blockedSet.isEmpty()) return false
        val clean = domain.trim().lowercase().trimEnd('.')
        if (clean.isEmpty() || !clean.contains('.')) return false

        var candidate = clean
        while (true) {
            if (candidate in blockedSet) return true
            val dot = candidate.indexOf('.')
            if (dot < 0) break
            candidate = candidate.substring(dot + 1)
            if (!candidate.contains('.')) break
        }
        return false
    }

    fun extractCandidateHosts(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val hosts = ArrayList<String>(4)
        for (match in URL_TOKEN_REGEX.findAll(text)) {
            val host = match.groupValues[1].lowercase().trimEnd('.')
            if (host.isNotEmpty() && host.contains('.')) {
                hosts.add(host)
            }
        }
        return hosts
    }
}

class CommunityBlocklistStore(context: Context) {
    private val appContext = context.applicationContext
    private val blocklistFile: File
        get() = File(appContext.filesDir, "subscribed_blocklist.txt")

    fun loadFromDisk(): Set<String> {
        val file = blocklistFile
        if (!file.exists()) return emptySet()
        return try {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val set = HashSet<String>(16_384)
                reader.forEachLine { line ->
                    if (set.size >= CommunityBlocklistParser.MAX_DOMAINS) return@forEachLine
                    val clean = line.trim().lowercase()
                    if (clean.isNotEmpty()) set.add(clean)
                }
                set
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    suspend fun downloadAndSave(url: String): Result<Int> = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Community blocklist URL must use HTTPS"))
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CapyGuard/1.0")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IOException("HTTP $code"))
            }

            val domains = connection.inputStream.use { raw ->
                val bounded = BoundedInputStream(raw, CommunityBlocklistParser.MAX_DOWNLOAD_BYTES)
                BufferedReader(InputStreamReader(bounded, Charsets.UTF_8)).use { reader ->
                    CommunityBlocklistParser.parseStream(reader, CommunityBlocklistParser.MAX_DOMAINS)
                }
            }

            val tmpFile = File(appContext.filesDir, "subscribed_blocklist.tmp")
            tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                for (domain in domains) {
                    writer.write(domain)
                    writer.newLine()
                }
            }
            val target = blocklistFile
            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }

            Result.success(domains.size)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun clear() {
        val file = blocklistFile
        if (file.exists()) {
            file.delete()
        }
    }

    private class BoundedInputStream(
        input: InputStream,
        private val maxBytes: Long
    ) : FilterInputStream(input) {
        private var bytesRead: Long = 0L

        override fun read(): Int {
            if (bytesRead >= maxBytes) return -1
            val b = super.read()
            if (b >= 0) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val remaining = maxBytes - bytesRead
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = super.read(b, off, toRead)
            if (count > 0) bytesRead += count
            return count
        }
    }
}
