package com.sentinel.edge.decision

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class DevotionalCatalogItem(
    val id: String,
    val title: String,
    val author: String,
    val editionNote: String,
    val expectedDays: Int,
    val downloadUrl: String
)

data class DevotionalEntry(
    val day: Int,
    val title: String,
    val scriptureRef: String,
    val body: String
)

data class DevotionalPack(
    val id: String,
    val title: String,
    val author: String,
    val editionNote: String,
    val entries: List<DevotionalEntry>,
    val isCustom: Boolean = false
)

/**
 * Manages curated public-domain devotionals and custom JSON / HTTPS URL devotional packs,
 * cached offline in `context.filesDir/devotionals/`.
 */
class DevotionalRepository(private val context: Context) {

    private val devotionalsDir: File by lazy {
        File(context.filesDir, DEVOTIONALS_DIR_NAME).apply { mkdirs() }
    }

    fun getCuratedCatalog(): List<DevotionalCatalogItem> = CURATED_CATALOG

    fun getDownloadedPackIds(): Set<String> {
        val files = devotionalsDir.listFiles() ?: return emptySet()
        return files
            .filter { it.isFile && it.name.endsWith(".json") }
            .map { it.name.removeSuffix(".json") }
            .toSet()
    }

    fun isPackDownloaded(packId: String): Boolean = packFile(packId).exists()

    fun getInstalledPacks(): List<DevotionalPack> {
        val files = devotionalsDir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.endsWith(".json") }
            .sortedBy { it.name }
            .mapNotNull { file ->
                try {
                    parseAndValidatePackJson(file.readText(Charsets.UTF_8))
                } catch (_: Exception) {
                    null
                }
            }
    }

    fun getPack(packId: String): DevotionalPack? {
        val file = packFile(packId)
        if (!file.exists()) return null
        return try {
            parseAndValidatePackJson(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    fun getEntry(packId: String, entryIndex: Int): DevotionalEntry? {
        val pack = getPack(packId) ?: return null
        if (pack.entries.isEmpty()) return null
        val safeIdx = entryIndex.coerceAtLeast(0) % pack.entries.size
        return pack.entries[safeIdx]
    }

    fun importFromJson(rawJson: String, markAsCustom: Boolean = true): Result<DevotionalPack> {
        return try {
            val pack = parseAndValidatePackJson(rawJson, forceCustom = markAsCustom)
            savePack(pack)
            Result.success(pack)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importFromUrl(rawUrl: String): Result<DevotionalPack> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException("Devotional URL must start with https://")
            )
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", HTTP_USER_AGENT)
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("Download failed (HTTP $code)")
                )
            }
            val rawJson = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192)
                val sb = StringBuilder()
                while (true) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    if (sb.length + read > MAX_PACK_CHARS) {
                        throw IllegalArgumentException("Devotional pack exceeds 5 MB limit")
                    }
                    sb.appendRange(buffer, 0, read)
                }
                sb.toString()
            }
            val pack = parseAndValidatePackJson(rawJson, forceCustom = true)
            savePack(pack)
            Result.success(pack)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadCuratedPack(packId: String): Result<DevotionalPack> = withContext(Dispatchers.IO) {
        val item = CURATED_CATALOG.firstOrNull { it.id == packId }
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown devotional pack: $packId"))
        var conn: HttpURLConnection? = null
        var networkFailure: Exception? = null
        try {
            conn = (URL(item.downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", HTTP_USER_AGENT)
                instanceFollowRedirects = true
            }
            if (conn.responseCode in 200..299) {
                val rawJson = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val pack = parseAndValidatePackJson(rawJson, forceCustom = false)
                savePack(pack)
                return@withContext Result.success(pack)
            } else {
                networkFailure = IllegalStateException("Pack unavailable (HTTP ${conn.responseCode})")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            networkFailure = e
        } finally {
            conn?.disconnect()
        }

        // Gracefully fallback to bundled offline asset if network download failed or is offline
        val bundled = loadBundledCuratedPack(packId)
        if (bundled != null) {
            savePack(bundled)
            return@withContext Result.success(bundled)
        }

        Result.failure(networkFailure ?: IllegalStateException("Pack unavailable offline"))
    }

    fun loadBundledCuratedPack(packId: String): DevotionalPack? {
        val sanitized = sanitizePackId(packId)
        // 1. Try reading from Android application assets
        try {
            val assetStream = context.assets?.open("devotionals/$sanitized.json")
            if (assetStream != null) {
                val rawJson = assetStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return parseAndValidatePackJson(rawJson, forceCustom = false)
            }
        } catch (_: Throwable) {
            // Asset not found or context does not have an AssetManager
        }

        // 2. Try ClassLoader resources
        try {
            val resStream = javaClass.classLoader?.getResourceAsStream("assets/devotionals/$sanitized.json")
                ?: javaClass.classLoader?.getResourceAsStream("devotionals/$sanitized.json")
            if (resStream != null) {
                val rawJson = resStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return parseAndValidatePackJson(rawJson, forceCustom = false)
            }
        } catch (_: Throwable) {
            // Resource not found
        }

        // 3. Try local repository / test asset candidates
        try {
            val localCandidates = listOf(
                File("src/main/assets/devotionals/$sanitized.json"),
                File("../core-decision/src/main/assets/devotionals/$sanitized.json"),
                File("../../assets/devotionals/$sanitized.json"),
                File("assets/devotionals/$sanitized.json")
            )
            val match = localCandidates.firstOrNull { it.exists() && it.isFile }
            if (match != null) {
                return parseAndValidatePackJson(match.readText(Charsets.UTF_8), forceCustom = false)
            }
        } catch (_: Throwable) {
            // Local file lookup failed
        }

        return null
    }

    fun removePack(packId: String): Boolean {
        val file = packFile(packId)
        return !file.exists() || file.delete()
    }

    private fun savePack(pack: DevotionalPack) {
        devotionalsDir.mkdirs()
        val obj = JSONObject()
        obj.put("id", pack.id)
        obj.put("title", pack.title)
        obj.put("author", pack.author)
        obj.put("editionNote", pack.editionNote)
        obj.put("isCustom", pack.isCustom)
        val entriesArr = JSONArray()
        for (entry in pack.entries) {
            val eObj = JSONObject()
            eObj.put("day", entry.day)
            eObj.put("title", entry.title)
            eObj.put("scriptureRef", entry.scriptureRef)
            eObj.put("body", entry.body)
            entriesArr.put(eObj)
        }
        obj.put("entries", entriesArr)

        val target = packFile(pack.id)
        val tmp = File(devotionalsDir, "${target.name}.tmp")
        tmp.writeText(obj.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(obj.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun packFile(packId: String): File = File(devotionalsDir, "${sanitizePackId(packId)}.json")

    companion object {
        private const val DEVOTIONALS_DIR_NAME = "devotionals"
        private const val HTTP_TIMEOUT_MS = 15_000
        private const val HTTP_USER_AGENT = "CapyGuard-Android"
        private const val MAX_PACK_CHARS = 5 * 1024 * 1024
        private const val CURATED_CDN_BASE =
            "https://raw.githubusercontent.com/tooooshi/Antidegen/main/assets/devotionals"

        val CURATED_CATALOG: List<DevotionalCatalogItem> = listOf(
            DevotionalCatalogItem(
                id = "spurgeon_morning_evening",
                title = "Morning & Evening",
                author = "C.H. Spurgeon",
                editionNote = "Public Domain (19th Century)",
                expectedDays = 366,
                downloadUrl = "$CURATED_CDN_BASE/spurgeon_morning_evening.json"
            ),
            DevotionalCatalogItem(
                id = "spurgeon_faiths_checkbook",
                title = "Faith's Checkbook",
                author = "C.H. Spurgeon",
                editionNote = "Public Domain",
                expectedDays = 366,
                downloadUrl = "$CURATED_CDN_BASE/spurgeon_faiths_checkbook.json"
            ),
            DevotionalCatalogItem(
                id = "daily_light_1875",
                title = "Daily Light on the Daily Path",
                author = "Samuel Bagster (1875)",
                editionNote = "Public Domain (1875 Edition)",
                expectedDays = 366,
                downloadUrl = "$CURATED_CDN_BASE/daily_light_1875.json"
            ),
            DevotionalCatalogItem(
                id = "streams_in_the_desert_1925",
                title = "Streams in the Desert",
                author = "Lettie B. Cowman",
                editionNote = "1925 Original Public Domain Edition",
                expectedDays = 366,
                downloadUrl = "$CURATED_CDN_BASE/streams_in_the_desert_1925.json"
            )
        )

        private val STOP_WORDS = setOf(
            "about", "after", "again", "against", "among", "because", "before",
            "being", "between", "could", "every", "first", "found", "great",
            "having", "heart", "other", "people", "place", "shall", "should",
            "since", "still", "their", "there", "these", "thing", "things",
            "think", "those", "though", "through", "under", "until", "where",
            "which", "while", "whose", "without", "would", "years"
        )

        private val DISTRACTORS = listOf(
            "grace", "peace", "faith", "trust", "mercy", "strength", "truth", "light"
        )

        fun sanitizePackId(rawId: String): String {
            val cleaned = rawId.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9_-]"), "_")
                .trim('_')
            return cleaned.ifEmpty { "custom_devotional" }
        }

        fun parseAndValidatePackJson(rawJson: String, forceCustom: Boolean? = null): DevotionalPack {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) {
                throw IllegalArgumentException("Devotional JSON is empty")
            }
            val obj = JSONObject(trimmed)
            val rawId = obj.optString("id", "").trim()
            val title = obj.optString("title", "").trim()
            if (rawId.isEmpty()) {
                throw IllegalArgumentException("Missing required field: id")
            }
            if (title.isEmpty()) {
                throw IllegalArgumentException("Missing required field: title")
            }
            val author = obj.optString("author", "Unknown").trim().ifEmpty { "Unknown" }
            val editionNote = obj.optString("editionNote", "").trim()
            val isCustom = forceCustom ?: obj.optBoolean("isCustom", false)

            val entriesArr = obj.optJSONArray("entries")
                ?: throw IllegalArgumentException("Missing required field: entries")
            if (entriesArr.length() == 0) {
                throw IllegalArgumentException("Devotional entries list cannot be empty")
            }

            val entries = ArrayList<DevotionalEntry>(entriesArr.length())
            for (i in 0 until entriesArr.length()) {
                val eObj = entriesArr.optJSONObject(i)
                    ?: throw IllegalArgumentException("Invalid entry at index $i")
                val day = eObj.optInt("day", i + 1).coerceAtLeast(1)
                val eTitle = eObj.optString("title", "").trim()
                val ref = eObj.optString("scriptureRef", "").trim()
                val body = eObj.optString("body", "").trim()
                if (eTitle.isEmpty() || body.isEmpty()) {
                    throw IllegalArgumentException("Entry ${i + 1} must have non-empty title and body")
                }
                entries.add(DevotionalEntry(day = day, title = eTitle, scriptureRef = ref, body = body))
            }

            return DevotionalPack(
                id = sanitizePackId(rawId),
                title = title,
                author = author,
                editionNote = editionNote,
                entries = entries,
                isCustom = isCustom
            )
        }

        fun buildComprehensionChallenge(entry: DevotionalEntry): ComprehensionChallenge? {
            val wordRegex = Regex("[A-Za-z]{5,}")
            val candidates = wordRegex.findAll(entry.body)
                .map { it.value }
                .filter { word ->
                    val lower = word.lowercase(Locale.ROOT)
                    lower !in STOP_WORDS && word.first().isLowerCase()
                }
                .toList()
            if (candidates.isEmpty()) return null
            val chosen = candidates[candidates.size / 2]
            val chosenLower = chosen.lowercase(Locale.ROOT)
            val blanked = entry.body.replaceFirst(chosen, "______")
            val distractors = DISTRACTORS.filter { it != chosenLower }.take(3)
            val options = (listOf(chosenLower) + distractors).sortedBy { it.hashCode() }
            return ComprehensionChallenge(
                verseNumber = entry.day,
                promptWithBlank = blanked.take(220),
                correctWord = chosenLower,
                options = options
            )
        }
    }
}
