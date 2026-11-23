package com.sentinel.edge.decision

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.coroutineContext

data class BibleBook(
    val index: Int,
    val name: String,
    val abbrev: String,
    val chapters: List<List<String>>
)

data class ScriptureVerse(
    val number: Int,
    val text: String
)

data class ScripturePassage(
    val bookIndex: Int,
    val bookName: String,
    val chapterNumber: Int,
    val startVerse: Int,
    val endVerse: Int,
    val verses: List<ScriptureVerse>,
    val totalVersesInChapter: Int,
    val translationId: String = ScriptureTranslationCatalog.ID_BBE,
    val translationCode: String = "BBE",
    val attribution: String? = null,
    val isFallback: Boolean = false,
    val fallbackNote: String? = null
)

data class ComprehensionChallenge(
    val verseNumber: Int,
    val promptWithBlank: String,
    val correctWord: String,
    val options: List<String>
)

/**
 * Loads and serves the bundled offline public-domain Bible (BBE) from `assets/bible_bbe.json.gz`,
 * manages downloadable public-domain translations (BSB, WEB, KJV, ASV) in app-private storage,
 * and supports optional ESV BYOK (`api.esv.org`) with a strict <= 500-verse local cache.
 */
class BibleRepository(private val context: Context) {

    @Volatile
    private var cachedBbeBooks: List<BibleBook>? = null
    private val cachedDownloadedBooks = ConcurrentHashMap<String, List<BibleBook>>()

    private val translationsDir: File by lazy {
        File(context.filesDir, TRANSLATIONS_DIR_NAME).apply { mkdirs() }
    }

    private val esvCacheStore: EsvVerseCacheStore by lazy {
        EsvVerseCacheStore(File(translationsDir, ESV_CACHE_FILE_NAME))
    }

    fun getBooks(translationId: String = ScriptureTranslationCatalog.ID_BBE): List<BibleBook> {
        val normalized = ScriptureTranslationCatalog.findById(translationId).id
        if (normalized == ScriptureTranslationCatalog.ID_BBE ||
            normalized == ScriptureTranslationCatalog.ID_ESV
        ) {
            return getBbeBooks()
        }
        cachedDownloadedBooks[normalized]?.let { return it }
        val localFile = translationFile(normalized)
        if (localFile.exists()) {
            val loaded = try {
                localFile.inputStream().use { raw ->
                    GZIPInputStream(raw).use { gz -> parseBibleJsonStream(gz) }
                }
            } catch (_: Exception) {
                null
            }
            if (!loaded.isNullOrEmpty()) {
                cachedDownloadedBooks[normalized] = loaded
                return loaded
            }
        }
        return getBbeBooks()
    }

    @Volatile
    var lastAssetError: String? = null
        private set

    private fun getBbeBooks(): List<BibleBook> {
        cachedBbeBooks?.let { return it }
        return synchronized(this) {
            cachedBbeBooks?.let { return it }
            val loaded = try {
                context.assets.open(ASSET_BIBLE_TSV_GZ).use { raw ->
                    GZIPInputStream(raw).use { gz -> parseBibleTsvStream(gz) }
                }
            } catch (e: Throwable) {
                lastAssetError = "${e.javaClass.simpleName}: ${e.message}"
                emptyList()
            }
            if (loaded.isNotEmpty()) {
                lastAssetError = null
                cachedBbeBooks = loaded
            }
            loaded
        }
    }

    fun getDownloadedTranslationIds(): Set<String> {
        val result = mutableSetOf(ScriptureTranslationCatalog.ID_BBE)
        for (info in ScriptureTranslationCatalog.ALL) {
            if (info.source == ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD &&
                translationFile(info.id).exists()
            ) {
                result.add(info.id)
            }
        }
        return result
    }

    fun isTranslationAvailableOffline(translationId: String): Boolean {
        val info = ScriptureTranslationCatalog.findById(translationId)
        return when (info.source) {
            ScriptureTranslationSource.BUNDLED_ASSET -> true
            ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD -> translationFile(info.id).exists()
            ScriptureTranslationSource.ESV_BYOK_API -> false
        }
    }

    fun removeDownloadedTranslation(translationId: String): Boolean {
        val info = ScriptureTranslationCatalog.findById(translationId)
        if (info.source != ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD) return false
        cachedDownloadedBooks.remove(info.id)
        val chapDir = File(translationsDir, "${info.id}_chapters")
        if (chapDir.exists()) chapDir.deleteRecursively()
        val file = translationFile(info.id)
        return !file.exists() || file.delete()
    }

    fun getEsvCachedVerseCount(): Int = esvCacheStore.getTotalCachedVerses()

    fun clearEsvCache() {
        esvCacheStore.clear()
    }

    fun getPassage(
        bookIndex: Int,
        chapterIndex: Int,
        startVerseIndex: Int,
        maxVerses: Int = DEFAULT_VERSES_PER_PASSAGE,
        translationId: String = ScriptureTranslationCatalog.ID_BBE
    ): ScripturePassage? {
        val info = ScriptureTranslationCatalog.findById(translationId)
        val books = getBooks(info.id)
        val hasOffline = isTranslationAvailableOffline(info.id)
        val effectiveCode = if (hasOffline) info.code else "BBE"
        val effectiveId = if (hasOffline) info.id else ScriptureTranslationCatalog.ID_BBE
        return buildPassageFromBooks(
            books = books,
            bookIndex = bookIndex,
            chapterIndex = chapterIndex,
            startVerseIndex = startVerseIndex,
            maxVerses = maxVerses,
            translationId = effectiveId,
            translationCode = effectiveCode,
            isFallback = !hasOffline && info.id != ScriptureTranslationCatalog.ID_BBE,
            fallbackNote = if (!hasOffline && info.id != ScriptureTranslationCatalog.ID_BBE) {
                "${info.code} not downloaded — showing offline BBE"
            } else {
                null
            }
        )
    }

    suspend fun getPassageAsync(
        bookIndex: Int,
        chapterIndex: Int,
        startVerseIndex: Int,
        maxVerses: Int = DEFAULT_VERSES_PER_PASSAGE,
        translationId: String = ScriptureTranslationCatalog.ID_BBE,
        esvApiKey: String = ""
    ): ScripturePassage? = withContext(Dispatchers.IO) {
        val info = ScriptureTranslationCatalog.findById(translationId)
        when (info.source) {
            ScriptureTranslationSource.BUNDLED_ASSET ->
                getPassage(bookIndex, chapterIndex, startVerseIndex, maxVerses, info.id)

            ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD ->
                loadPublicDomainPassage(info, bookIndex, chapterIndex, startVerseIndex, maxVerses)

            ScriptureTranslationSource.ESV_BYOK_API ->
                loadEsvPassage(bookIndex, chapterIndex, startVerseIndex, maxVerses, esvApiKey)
        }
    }

    private suspend fun loadPublicDomainPassage(
        info: ScriptureTranslationInfo,
        bookIndex: Int,
        chapterIndex: Int,
        startVerseIndex: Int,
        maxVerses: Int
    ): ScripturePassage? {
        if (isTranslationAvailableOffline(info.id)) {
            return getPassage(bookIndex, chapterIndex, startVerseIndex, maxVerses, info.id)
        }
        val bbeBooks = getBbeBooks()
        if (bbeBooks.isEmpty()) return null
        val safeBook = bookIndex.coerceIn(0, bbeBooks.lastIndex)
        val book = bbeBooks[safeBook]
        val safeChap = chapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val cachedVerses = loadOrFetchHelloAoChapter(info, safeBook, safeChap)
        if (!cachedVerses.isNullOrEmpty()) {
            return sliceChapterVerses(
                bookIndex = safeBook,
                bookName = book.name,
                chapterIndex = safeChap,
                chapterVerses = cachedVerses,
                startVerseIndex = startVerseIndex,
                maxVerses = maxVerses,
                translationId = info.id,
                translationCode = info.code
            )
        }
        return buildPassageFromBooks(
            books = bbeBooks,
            bookIndex = safeBook,
            chapterIndex = safeChap,
            startVerseIndex = startVerseIndex,
            maxVerses = maxVerses,
            translationId = ScriptureTranslationCatalog.ID_BBE,
            translationCode = "BBE",
            isFallback = true,
            fallbackNote = "${info.code} unavailable offline — showing BBE"
        )
    }

    private fun loadEsvPassage(
        bookIndex: Int,
        chapterIndex: Int,
        startVerseIndex: Int,
        maxVerses: Int,
        esvApiKey: String
    ): ScripturePassage? {
        val bbeBooks = getBbeBooks()
        if (bbeBooks.isEmpty()) return null
        val safeBook = bookIndex.coerceIn(0, bbeBooks.lastIndex)
        val book = bbeBooks[safeBook]
        val safeChap = chapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))

        val cached = esvCacheStore.getChapter(safeBook, safeChap)
        if (!cached.isNullOrEmpty()) {
            return sliceChapterVerses(
                bookIndex = safeBook,
                bookName = book.name,
                chapterIndex = safeChap,
                chapterVerses = cached,
                startVerseIndex = startVerseIndex,
                maxVerses = maxVerses,
                translationId = ScriptureTranslationCatalog.ID_ESV,
                translationCode = "ESV",
                attribution = ScriptureTranslationCatalog.ESV_COPYRIGHT_NOTICE
            )
        }

        val trimmedKey = esvApiKey.trim()
        if (trimmedKey.isNotEmpty()) {
            val fetched = ScriptureRemoteParsers.fetchEsvChapterFromApi(book.name, safeChap + 1, trimmedKey)
            if (!fetched.isNullOrEmpty()) {
                esvCacheStore.putChapter(safeBook, safeChap, fetched)
                return sliceChapterVerses(
                    bookIndex = safeBook,
                    bookName = book.name,
                    chapterIndex = safeChap,
                    chapterVerses = fetched,
                    startVerseIndex = startVerseIndex,
                    maxVerses = maxVerses,
                    translationId = ScriptureTranslationCatalog.ID_ESV,
                    translationCode = "ESV",
                    attribution = ScriptureTranslationCatalog.ESV_COPYRIGHT_NOTICE
                )
            }
        }

        val note = if (trimmedKey.isEmpty()) {
            "ESV API key not set — showing offline BBE"
        } else {
            "ESV API unreachable offline — showing BBE"
        }
        return buildPassageFromBooks(
            books = bbeBooks,
            bookIndex = safeBook,
            chapterIndex = safeChap,
            startVerseIndex = startVerseIndex,
            maxVerses = maxVerses,
            translationId = ScriptureTranslationCatalog.ID_BBE,
            translationCode = "BBE",
            isFallback = true,
            fallbackNote = note
        )
    }

    suspend fun downloadTranslation(
        translationId: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val info = ScriptureTranslationCatalog.findById(translationId)
        if (info.source != ScriptureTranslationSource.PUBLIC_DOMAIN_DOWNLOAD) {
            return@withContext Result.failure(
                IllegalArgumentException("${info.code} is not a downloadable public-domain pack.")
            )
        }
        try {
            val bbeBooks = getBbeBooks()
            val resolvedId = ScriptureRemoteParsers.resolveHelloAoTranslationId(info)
                ?: return@withContext Result.failure(
                    IllegalStateException("Could not resolve ${info.code} on bible.helloao.org")
                )
            val booksMeta = ScriptureRemoteParsers.fetchHelloAoBooks(resolvedId)
            if (booksMeta.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No books returned for ${info.code}"))
            }

            val totalBooks = booksMeta.size.coerceAtMost(bbeBooks.size)
            val builtBooks = ArrayList<BibleBook>(totalBooks)
            for (bIdx in 0 until totalBooks) {
                coroutineContext.ensureActive()
                val (helloBookId, chapCount) = booksMeta[bIdx]
                val bbeBook = bbeBooks[bIdx]
                val chapters = ArrayList<List<String>>(chapCount)
                for (c in 1..chapCount) {
                    coroutineContext.ensureActive()
                    val url = "${ScriptureRemoteParsers.HELLO_AO_BASE}/$resolvedId/$helloBookId/$c.json"
                    val verses = ScriptureRemoteParsers.fetchHelloAoChapterVerses(url)
                    if (verses.isNullOrEmpty()) {
                        return@withContext Result.failure(
                            IOException("Failed to download ${bbeBook.name} chapter $c for ${info.code}")
                        )
                    }
                    chapters.add(verses)
                }
                builtBooks.add(BibleBook(bIdx, bbeBook.name, bbeBook.abbrev, chapters))
                withContext(Dispatchers.Main) {
                    onProgress(bIdx + 1, totalBooks)
                }
            }

            writeBooksGzip(translationFile(info.id), builtBooks)
            cachedDownloadedBooks[info.id] = builtBooks
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun loadOrFetchHelloAoChapter(
        info: ScriptureTranslationInfo,
        bookIndex: Int,
        chapterIndex: Int
    ): List<String>? {
        val chapDir = File(translationsDir, "${info.id}_chapters").apply { mkdirs() }
        val chapFile = File(chapDir, "${bookIndex}_$chapterIndex.json")
        if (chapFile.exists()) {
            return try {
                val arr = JSONArray(chapFile.readText(Charsets.UTF_8))
                List(arr.length()) { idx -> arr.getString(idx) }
            } catch (_: Exception) {
                null
            }
        }
        val helloBookId = ScriptureRemoteParsers.USFM_BOOK_IDS.getOrNull(bookIndex) ?: return null
        for (candidate in info.helloAoCandidateIds) {
            coroutineContext.ensureActive()
            val url = "${ScriptureRemoteParsers.HELLO_AO_BASE}/$candidate/$helloBookId/${chapterIndex + 1}.json"
            val verses = ScriptureRemoteParsers.fetchHelloAoChapterVerses(url)
            if (!verses.isNullOrEmpty()) {
                val arr = JSONArray()
                for (v in verses) arr.put(v)
                chapFile.writeText(arr.toString(), Charsets.UTF_8)
                return verses
            }
        }
        return null
    }

    private fun writeBooksGzip(targetFile: File, books: List<BibleBook>) {
        val root = JSONArray()
        for (book in books) {
            val obj = JSONObject()
            obj.put("name", book.name)
            obj.put("abbrev", book.abbrev)
            val chaps = JSONArray()
            for (chap in book.chapters) {
                val vs = JSONArray()
                for (v in chap) vs.put(v)
                chaps.put(vs)
            }
            obj.put("chapters", chaps)
            root.put(obj)
        }
        val tmp = File(translationsDir, "${targetFile.name}.tmp")
        tmp.outputStream().use { raw ->
            GZIPOutputStream(raw).use { gz ->
                gz.write(root.toString().toByteArray(Charsets.UTF_8))
            }
        }
        if (!tmp.renameTo(targetFile)) {
            targetFile.writeBytes(tmp.readBytes())
            tmp.delete()
        }
    }

    private fun translationFile(id: String): File = File(translationsDir, "$id.json.gz")

    private fun buildPassageFromBooks(
        books: List<BibleBook>,
        bookIndex: Int,
        chapterIndex: Int,
        startVerseIndex: Int,
        maxVerses: Int,
        translationId: String,
        translationCode: String,
        attribution: String? = null,
        isFallback: Boolean = false,
        fallbackNote: String? = null
    ): ScripturePassage? {
        if (books.isEmpty()) return null
        val safeBookIdx = bookIndex.coerceIn(0, books.lastIndex)
        val book = books[safeBookIdx]
        if (book.chapters.isEmpty()) return null
        val safeChapIdx = chapterIndex.coerceIn(0, book.chapters.lastIndex)
        val chapter = book.chapters[safeChapIdx]
        if (chapter.isEmpty()) return null
        return sliceChapterVerses(
            bookIndex = safeBookIdx,
            bookName = book.name,
            chapterIndex = safeChapIdx,
            chapterVerses = chapter,
            startVerseIndex = startVerseIndex,
            maxVerses = maxVerses,
            translationId = translationId,
            translationCode = translationCode,
            attribution = attribution,
            isFallback = isFallback,
            fallbackNote = fallbackNote
        )
    }

    private fun sliceChapterVerses(
        bookIndex: Int,
        bookName: String,
        chapterIndex: Int,
        chapterVerses: List<String>,
        startVerseIndex: Int,
        maxVerses: Int,
        translationId: String,
        translationCode: String,
        attribution: String? = null,
        isFallback: Boolean = false,
        fallbackNote: String? = null
    ): ScripturePassage {
        val safeStart = startVerseIndex.coerceIn(0, chapterVerses.lastIndex)
        val safeEnd = (safeStart + maxVerses.coerceAtLeast(1)).coerceAtMost(chapterVerses.size)
        val verses = (safeStart until safeEnd).map { idx ->
            ScriptureVerse(number = idx + 1, text = chapterVerses[idx])
        }
        return ScripturePassage(
            bookIndex = bookIndex,
            bookName = bookName,
            chapterNumber = chapterIndex + 1,
            startVerse = safeStart + 1,
            endVerse = safeEnd,
            verses = verses,
            totalVersesInChapter = chapterVerses.size,
            translationId = translationId,
            translationCode = translationCode,
            attribution = attribution,
            isFallback = isFallback,
            fallbackNote = fallbackNote
        )
    }

    companion object {
        const val ASSET_BIBLE_GZ = "bible_bbe.json.gz"
        const val ASSET_BIBLE_TSV_GZ = "bible_bbe.bin"
        const val DEFAULT_VERSES_PER_PASSAGE = 6
        const val DEFAULT_BOOK_INDEX_PROVERBS = 19

        private const val TRANSLATIONS_DIR_NAME = "scripture_translations"
        private const val ESV_CACHE_FILE_NAME = "esv_cache.json"

        private val STOP_WORDS = setOf(
            "about", "after", "again", "against", "among", "because", "before",
            "being", "between", "could", "every", "first", "found", "great",
            "having", "heart", "house", "other", "people", "place", "shall",
            "should", "since", "still", "their", "there", "these", "thing",
            "things", "think", "those", "though", "through", "under", "until",
            "where", "which", "while", "whose", "without", "would", "years"
        )

        private val FALLBACK_DISTRACTORS = listOf(
            "wisdom", "strength", "peace", "truth", "light", "grace",
            "honor", "spirit", "mercy", "faith", "justice", "courage"
        )

        fun parseBibleTsvStream(inputStream: InputStream): List<BibleBook> {
            val bookNames = ArrayList<Triple<Int, String, String>>(66)
            val bookChapters = HashMap<Int, ArrayList<ArrayList<String>>>()
            inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (line.isEmpty()) continue
                    val parts = line.split('\t', limit = 4)
                    if (parts.size < 4) continue
                    when (parts[0]) {
                        "B" -> {
                            val idx = parts[1].toIntOrNull() ?: continue
                            bookNames.add(Triple(idx, parts[2], parts[3]))
                            bookChapters[idx] = ArrayList()
                        }
                        "V" -> {
                            val bIdx = parts[1].toIntOrNull() ?: continue
                            val cIdx = parts[2].toIntOrNull() ?: continue
                            val chapters = bookChapters[bIdx] ?: continue
                            while (chapters.size <= cIdx) {
                                chapters.add(ArrayList())
                            }
                            chapters[cIdx].add(parts[3])
                        }
                    }
                }
            }
            return bookNames.map { (idx, abbrev, name) ->
                BibleBook(
                    index = idx,
                    name = name,
                    abbrev = abbrev,
                    chapters = bookChapters[idx] ?: emptyList()
                )
            }
        }

        fun parseBibleJsonStream(inputStream: InputStream): List<BibleBook> {
            val jsonText = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONArray(jsonText)
            val books = ArrayList<BibleBook>(root.length())
            for (i in 0 until root.length()) {
                val obj = root.getJSONObject(i)
                val name = obj.optString("name", "Book ${i + 1}")
                val abbrev = obj.optString("abbrev", "")
                val chaptersArr = obj.getJSONArray("chapters")
                val chapters = ArrayList<List<String>>(chaptersArr.length())
                for (c in 0 until chaptersArr.length()) {
                    val versesArr = chaptersArr.getJSONArray(c)
                    val verses = ArrayList<String>(versesArr.length())
                    for (v in 0 until versesArr.length()) {
                        verses.add(versesArr.getString(v))
                    }
                    chapters.add(verses)
                }
                books.add(BibleBook(index = i, name = name, abbrev = abbrev, chapters = chapters))
            }
            return books
        }

        fun parseHelloAoChapterJson(rawJson: String): List<String>? =
            ScriptureRemoteParsers.parseHelloAoChapterJson(rawJson)

        fun parseEsvPassageResponse(rawJson: String): List<String>? =
            ScriptureRemoteParsers.parseEsvPassageResponse(rawJson)

        fun buildComprehensionChallenge(
            passage: ScripturePassage,
            random: kotlin.random.Random = kotlin.random.Random.Default
        ): ComprehensionChallenge? {
            if (passage.verses.isEmpty()) return null
            val wordRegex = Regex("[A-Za-z]{5,}")
            val eligible = passage.verses.mapNotNull { verse ->
                val candidates = wordRegex.findAll(verse.text)
                    .map { it.value }
                    .filter { word ->
                        val lower = word.lowercase(Locale.ROOT)
                        lower !in STOP_WORDS && word.first().isLowerCase()
                    }
                    .toList()
                if (candidates.isNotEmpty()) verse to candidates else null
            }
            if (eligible.isEmpty()) return null
            val (chosenVerse, candidates) = eligible.random(random)
            val chosen = candidates[candidates.size / 2]
            val chosenLower = chosen.lowercase(Locale.ROOT)
            val blanked = chosenVerse.text.replaceFirst(chosen, "______")
            val distractors = FALLBACK_DISTRACTORS.filter { it != chosenLower }.take(3)
            val options = (listOf(chosenLower) + distractors).sortedBy { it.hashCode() }
            return ComprehensionChallenge(
                verseNumber = chosenVerse.number,
                promptWithBlank = blanked,
                correctWord = chosenLower,
                options = options
            )
        }
    }
}
