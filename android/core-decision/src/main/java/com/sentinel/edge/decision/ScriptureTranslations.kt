package com.sentinel.edge.decision

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class ScriptureTranslationSource {
    BUNDLED_ASSET,
    PUBLIC_DOMAIN_DOWNLOAD,
    ESV_BYOK_API
}

data class ScriptureTranslationInfo(
    val id: String,
    val code: String,
    val name: String,
    val licenseNote: String,
    val source: ScriptureTranslationSource,
    val helloAoCandidateIds: List<String> = emptyList()
)

object ScriptureTranslationCatalog {
    const val ID_BBE = "bbe"
    const val ID_BSB = "bsb"
    const val ID_WEB = "web"
    const val ID_KJV = "kjv"
    const val ID_ASV = "asv"
    const val ID_ESV = "esv"

    const val ESV_MAX_CACHED_VERSES = 500
    const val ESV_COPYRIGHT_NOTICE =
        "Scripture quotations are from the ESV® Bible (The Holy Bible, English Standard Version®), " +
            "© 2001 by Crossway, a publishing ministry of Good News Publishers. " +
            "Used by permission. All rights reserved. www.esv.org"

    val ALL: List<ScriptureTranslationInfo> = listOf(
        ScriptureTranslationInfo(
            id = ID_BBE,
            code = "BBE",
            name = "Bible in Basic English",
            licenseNote = "Public Domain (Bundled Offline)",
            source = ScriptureTranslationSource.BUNDLED_ASSET
        ),
        ScriptureTranslationInfo(
            id = ID_BSB,
            code = "BSB",
            name = "Berean Standard Bible",
            licenseNote = "Public Domain (CC0)",
            source = ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD,
            helloAoCandidateIds = listOf("BSB")
        ),
        ScriptureTranslationInfo(
            id = ID_WEB,
            code = "WEB",
            name = "World English Bible",
            licenseNote = "Public Domain",
            source = ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD,
            helloAoCandidateIds = listOf("ENGWEBP", "WEB")
        ),
        ScriptureTranslationInfo(
            id = ID_KJV,
            code = "KJV",
            name = "King James Version",
            licenseNote = "Public Domain (US)",
            source = ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD,
            helloAoCandidateIds = listOf("eng_kjv", "KJV")
        ),
        ScriptureTranslationInfo(
            id = ID_ASV,
            code = "ASV",
            name = "American Standard Version (1901)",
            licenseNote = "Public Domain",
            source = ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD,
            helloAoCandidateIds = listOf("eng_asv", "ASV")
        ),
        ScriptureTranslationInfo(
            id = ID_ESV,
            code = "ESV",
            name = "English Standard Version (BYOK)",
            licenseNote = "Crossway API (User Key, ≤500-verse cache)",
            source = ScriptureTranslationSource.ESV_BYOK_API
        )
    )

    fun findById(id: String?): ScriptureTranslationInfo {
        val normalized = id?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return ALL.firstOrNull { it.id == normalized } ?: ALL.first()
    }
}

/**
 * Manages the <= 500-verse local cache for Crossway ESV API responses using LRU/FIFO eviction.
 * Stored as a JSON array of chapter entries in `esv_cache.json`.
 */
internal class EsvVerseCacheStore(private val cacheFile: File) {

    private data class CachedChapterEntry(
        val key: String,
        val verses: List<String>,
        var lastAccessedMs: Long
    )

    @Synchronized
    fun getChapter(bookIndex: Int, chapterIndex: Int, nowMs: Long = System.currentTimeMillis()): List<String>? {
        val entries = loadEntries()
        val key = makeKey(bookIndex, chapterIndex)
        val match = entries.firstOrNull { it.key == key } ?: return null
        match.lastAccessedMs = nowMs
        saveEntries(entries)
        return match.verses
    }

    @Synchronized
    fun putChapter(
        bookIndex: Int,
        chapterIndex: Int,
        verses: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (verses.isEmpty()) return
        val entries = loadEntries().toMutableList()
        val key = makeKey(bookIndex, chapterIndex)
        entries.removeAll { it.key == key }
        entries.add(CachedChapterEntry(key = key, verses = verses, lastAccessedMs = nowMs))
        enforceVerseCap(entries)
        saveEntries(entries)
    }

    @Synchronized
    fun getTotalCachedVerses(): Int = loadEntries().sumOf { it.verses.size }

    @Synchronized
    fun clear() {
        if (cacheFile.exists()) {
            cacheFile.delete()
        }
    }

    private fun enforceVerseCap(entries: MutableList<CachedChapterEntry>) {
        var total = entries.sumOf { it.verses.size }
        while (total > ScriptureTranslationCatalog.ESV_MAX_CACHED_VERSES && entries.size > 1) {
            val oldestIdx = entries.indices.minByOrNull { entries[it].lastAccessedMs } ?: 0
            total -= entries[oldestIdx].verses.size
            entries.removeAt(oldestIdx)
        }
        if (total > ScriptureTranslationCatalog.ESV_MAX_CACHED_VERSES && entries.size == 1) {
            val only = entries[0]
            val trimmed = only.verses.take(ScriptureTranslationCatalog.ESV_MAX_CACHED_VERSES)
            entries[0] = only.copy(verses = trimmed)
        }
    }

    private fun loadEntries(): List<CachedChapterEntry> {
        if (!cacheFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
            val result = ArrayList<CachedChapterEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val key = obj.optString("key", "")
                val lastAccessedMs = obj.optLong("lastAccessedMs", 0L)
                val versesArr = obj.getJSONArray("verses")
                val verses = ArrayList<String>(versesArr.length())
                for (v in 0 until versesArr.length()) {
                    verses.add(versesArr.getString(v))
                }
                if (key.isNotEmpty() && verses.isNotEmpty()) {
                    result.add(CachedChapterEntry(key, verses, lastAccessedMs))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveEntries(entries: List<CachedChapterEntry>) {
        cacheFile.parentFile?.mkdirs()
        val arr = JSONArray()
        for (entry in entries) {
            val obj = JSONObject()
            obj.put("key", entry.key)
            obj.put("lastAccessedMs", entry.lastAccessedMs)
            val versesArr = JSONArray()
            for (v in entry.verses) {
                versesArr.put(v)
            }
            obj.put("verses", versesArr)
            arr.put(obj)
        }
        val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(cacheFile)) {
            cacheFile.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private fun makeKey(bookIndex: Int, chapterIndex: Int): String = "$bookIndex:$chapterIndex"
    }
}

internal object ScriptureRemoteParsers {
    const val HELLO_AO_BASE = "https://bible.helloao.org/api"
    private const val ESV_API_URL = "https://api.esv.org/v3/passage/text/"
    private const val HTTP_TIMEOUT_MS = 12_000

    val USFM_BOOK_IDS = listOf(
        "GEN", "EXO", "LEV", "NUM", "DEU", "JOS", "JDG", "RUT", "1SA", "2SA",
        "1KI", "2KI", "1CH", "2CH", "EZR", "NEH", "EST", "JOB", "PSA", "PRO",
        "ECC", "SNG", "ISA", "JER", "LAM", "EZK", "DAN", "HOS", "JOL", "AMO",
        "OBA", "JON", "MIC", "NAM", "HAB", "ZEP", "HAG", "ZEC", "MAL",
        "MAT", "MRK", "LUK", "JHN", "ACT", "ROM", "1CO", "2CO", "GAL", "EPH",
        "PHP", "COL", "1TH", "2TH", "1TI", "2TI", "TIT", "PHM", "HEB", "JAS",
        "1PE", "2PE", "1JN", "2JN", "3JN", "JUD", "REV"
    )

    fun resolveHelloAoTranslationId(info: ScriptureTranslationInfo): String? {
        for (candidate in info.helloAoCandidateIds) {
            val test = httpGetText("$HELLO_AO_BASE/$candidate/books.json")
            if (!test.isNullOrBlank()) return candidate
        }
        return null
    }

    fun fetchHelloAoBooks(resolvedId: String): List<Pair<String, Int>> {
        val raw = httpGetText("$HELLO_AO_BASE/$resolvedId/books.json") ?: return emptyList()
        return try {
            val arr = JSONObject(raw).getJSONArray("books")
            val result = ArrayList<Pair<String, Int>>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "")
                val count = obj.optInt("numberOfChapters", 0)
                if (id.isNotEmpty() && count > 0) result.add(id to count)
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun fetchHelloAoChapterVerses(url: String): List<String>? {
        val raw = httpGetText(url) ?: return null
        return parseHelloAoChapterJson(raw)
    }

    fun fetchEsvChapterFromApi(bookName: String, chapterNumber: Int, apiKey: String): List<String>? {
        val query = java.net.URLEncoder.encode("$bookName $chapterNumber", "UTF-8")
        val urlStr = "$ESV_API_URL?q=$query&include-verse-numbers=true" +
            "&include-headings=false&include-footnotes=false" +
            "&include-short-copyright=false&include-copyright=false" +
            "&include-passage-references=false"
        val raw = httpGetText(urlStr, mapOf("Authorization" to "Token $apiKey")) ?: return null
        return parseEsvPassageResponse(raw)
    }

    fun httpGetText(urlStr: String, headers: Map<String, String> = emptyMap()): String? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            conn = (java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun parseHelloAoChapterJson(rawJson: String): List<String>? {
        return try {
            val content = JSONObject(rawJson).getJSONObject("chapter").getJSONArray("content")
            val verses = mutableListOf<String>()
            for (i in 0 until content.length()) {
                val item = content.optJSONObject(i) ?: continue
                if (item.optString("type") == "verse") {
                    val parts = item.optJSONArray("content") ?: continue
                    val sb = StringBuilder()
                    for (p in 0 until parts.length()) {
                        val token = parts.opt(p)
                        when (token) {
                            is String -> sb.append(token)
                            is JSONObject -> {
                                val textVal = token.optString("text", "")
                                if (textVal.isNotEmpty()) sb.append(textVal)
                            }
                        }
                    }
                    val cleaned = sb.toString().replace(Regex("\\s+"), " ").trim()
                    if (cleaned.isNotEmpty()) verses.add(cleaned)
                }
            }
            verses.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    fun parseEsvPassageResponse(rawJson: String): List<String>? {
        return try {
            val passages = JSONObject(rawJson).optJSONArray("passages") ?: return null
            if (passages.length() == 0) return null
            val combined = passages.optString(0, "").trim()
            if (combined.isEmpty()) return null
            val markerRegex = Regex("\\[(\\d+)]\\s*")
            val matches = markerRegex.findAll(combined).toList()
            if (matches.isEmpty()) return listOf(combined)
            val verses = ArrayList<String>(matches.size)
            for (i in matches.indices) {
                val start = matches[i].range.last + 1
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else combined.length
                val text = combined.substring(start, end).replace(Regex("\\s+"), " ").trim()
                if (text.isNotEmpty()) verses.add(text)
            }
            verses.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }
}
