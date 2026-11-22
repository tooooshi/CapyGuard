package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ScriptureGateUnitTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = HashMap<String, Any?>()
        private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) =
                apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                val changedKeys = pending.keys.toList()
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
                for (listener in listeners) {
                    for (k in changedKeys) {
                        listener.onSharedPreferenceChanged(this@InMemorySharedPreferences, k)
                    }
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.remove(listener)
        }
    }

    private fun createManager(): ScriptureGateManager {
        // Context is unused when prefsOverride is provided, so a minimal proxy/null-safe wrapper isn't needed;
        // Android unitTests.isReturnDefaultValues = true allows passing a Mockito-free Context stub? No, Context is abstract.
        // We'll use a Proxy on Context? No, Context is an abstract class, not interface. Let's check how other tests do it,
        // or pass a minimal ContextWrapper(null).
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        return ScriptureGateManager(fakeContext, InMemorySharedPreferences())
    }

    @Test
    fun gateBlocksSelectedAppUntilTimeBoxedPassGranted() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        val ig = "com.instagram.android"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(ig)
        manager.setPassDurationMinutes(15)

        assertTrue(manager.shouldGatePackage(ig, now))
        assertFalse(manager.shouldGatePackage("com.sentinel.edge", now))
        assertFalse(manager.shouldGatePackage("com.android.settings", now))

        manager.grantUnlockPass(ig, now)
        assertFalse(manager.shouldGatePackage(ig, now + 60_000L))
        assertTrue(manager.isAppCurrentlyUnlocked(ig, now + 60_000L))
        assertTrue(manager.getRemainingUnlockSeconds(ig, now + 60_000L) > 800)

        // Expires after 15 minutes
        val afterExpiry = now + (15 * 60_000L) + 1L
        assertTrue(manager.shouldGatePackage(ig, afterExpiry))
        assertFalse(manager.isAppCurrentlyUnlocked(ig, afterExpiry))
    }

    @Test
    fun revokeAllPassesImmediatelyReLocksApps() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        val tiktok = "com.zhiliaoapp.musically"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(tiktok)
        manager.grantUnlockPass(tiktok, now)
        assertFalse(manager.shouldGatePackage(tiktok, now + 1000L))

        manager.revokeAllPasses()
        assertTrue(manager.shouldGatePackage(tiktok, now + 1000L))
    }

    @Test
    fun advancePassageWrapsChaptersAndBooks() {
        val manager = createManager()
        manager.setReadingPosition(bookIndex = 19, chapterIndex = 0, verseOffset = 20)
        // Chapter has 25 verses, read 5 -> should advance to chapter 1, verse 0
        manager.advancePassage(
            versesRead = 5,
            totalVersesInChapter = 25,
            currentBookChaptersCount = 31,
            totalBooksCount = 66,
            nowMs = 1_700_000_000_000L
        )
        assertEquals(19, manager.getCurrentBookIndex())
        assertEquals(1, manager.getCurrentChapterIndex())
        assertEquals(0, manager.getCurrentVerseOffset())
        assertEquals(1, manager.getTodayPassagesCompleted(1_700_000_000_000L))
        assertEquals(1, manager.getTotalPassagesCompleted())
    }

    @Test
    fun parseBibleAndBuildComprehensionChallenge() {
        val sampleJson = """
            [
              {
                "abbrev": "prv",
                "name": "Proverbs",
                "chapters": [
                  [
                    "The fear of the Lord is the start of knowledge.",
                    "My son, keep the teaching of your father."
                  ]
                ]
              }
            ]
        """.trimIndent()

        val books = BibleRepository.parseBibleJsonStream(
            ByteArrayInputStream(sampleJson.toByteArray(Charsets.UTF_8))
        )
        assertEquals(1, books.size)
        assertEquals("Proverbs", books[0].name)

        val passage = ScripturePassage(
            bookIndex = 0,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 2,
            verses = listOf(
                ScriptureVerse(1, books[0].chapters[0][0]),
                ScriptureVerse(2, books[0].chapters[0][1])
            ),
            totalVersesInChapter = 2
        )
        val challenge = BibleRepository.buildComprehensionChallenge(passage)
        assertNotNull(challenge)
        assertTrue(challenge!!.promptWithBlank.contains("______"))
        assertTrue(challenge.options.contains(challenge.correctWord))
        assertEquals(4, challenge.options.size)
    }

    @Test
    fun translationCatalogAndPersistenceSupportPdAndEsvByok() {
        val ids = ScriptureTranslationCatalog.ALL.map { it.id }
        assertEquals(listOf("bbe", "bsb", "web", "kjv", "asv", "esv"), ids)
        assertFalse(ids.contains("niv"))
        assertFalse(ids.contains("nlt"))
        assertFalse(ids.contains("nkjv"))

        val manager = createManager()
        assertEquals("bbe", manager.getSelectedTranslationId())
        manager.setSelectedTranslationId("BSB")
        assertEquals("bsb", manager.getSelectedTranslationId())

        manager.setSelectedTranslationId("unknown_xyz")
        assertEquals("bbe", manager.getSelectedTranslationId())

        manager.setEsvApiKey("  my-secret-esv-token  ")
        assertEquals("my-secret-esv-token", manager.getEsvApiKey())
    }

    @Test
    fun esvVerseCacheEnforcesFiveHundredVerseCap() {
        val tempFile = java.io.File.createTempFile("esv_cache_test", ".json")
        tempFile.deleteOnExit()
        val store = EsvVerseCacheStore(tempFile)

        // Insert 4 chapters of 150 verses each (600 total) -> must evict oldest to stay <= 500
        val verses150 = (1..150).map { "Verse text $it" }
        store.putChapter(bookIndex = 18, chapterIndex = 0, verses = verses150, nowMs = 100L)
        store.putChapter(bookIndex = 18, chapterIndex = 1, verses = verses150, nowMs = 200L)
        store.putChapter(bookIndex = 18, chapterIndex = 2, verses = verses150, nowMs = 300L)
        assertEquals(450, store.getTotalCachedVerses())

        store.putChapter(bookIndex = 18, chapterIndex = 3, verses = verses150, nowMs = 400L)
        assertTrue(store.getTotalCachedVerses() <= ScriptureTranslationCatalog.ESV_MAX_CACHED_VERSES)
        assertEquals(450, store.getTotalCachedVerses())
        // Oldest chapter (chapterIndex = 0) should have been evicted
        assertEquals(null, store.getChapter(18, 0, nowMs = 500L))
        assertNotNull(store.getChapter(18, 3, nowMs = 500L))
        assertTrue(ScriptureTranslationCatalog.ESV_COPYRIGHT_NOTICE.contains("www.esv.org"))
    }

    @Test
    fun parseHelloAoAndEsvResponses() {
        val helloAoJson = """
            {
              "chapter": {
                "number": 1,
                "content": [
                  { "type": "verse", "number": 1, "content": ["In the beginning ", { "text": "God created." }] },
                  { "type": "verse", "number": 2, "content": ["And the earth was without form."] }
                ]
              }
            }
        """.trimIndent()
        val helloVerses = BibleRepository.parseHelloAoChapterJson(helloAoJson)
        assertNotNull(helloVerses)
        assertEquals(2, helloVerses!!.size)
        assertEquals("In the beginning God created.", helloVerses[0])

        val esvJson = """
            {
              "passages": [
                "  [1] The proverbs of Solomon, son of David.  [2] To know wisdom and instruction. "
              ]
            }
        """.trimIndent()
        val esvVerses = BibleRepository.parseEsvPassageResponse(esvJson)
        assertNotNull(esvVerses)
        assertEquals(2, esvVerses!!.size)
        assertEquals("The proverbs of Solomon, son of David.", esvVerses[0])
        assertEquals("To know wisdom and instruction.", esvVerses[1])
    }

    @Test
    fun downloadTranslationRejectsNonDownloadableTranslations() = runBlocking {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        val repo = BibleRepository(fakeContext)
        val bbeRes = repo.downloadTranslation(ScriptureTranslationCatalog.ID_BBE)
        assertTrue(bbeRes.isFailure)
        assertTrue(bbeRes.exceptionOrNull() is IllegalArgumentException)

        val esvRes = repo.downloadTranslation(ScriptureTranslationCatalog.ID_ESV)
        assertTrue(esvRes.isFailure)
        assertTrue(esvRes.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun parseBibleTsvStreamLoadsProverbs() {
        val tsv = """
            B	0	gn	Genesis
            V	0	0	In the beginning.
            B	19	prv	Proverbs
            V	19	0	The proverbs of Solomon.
            V	19	0	To know wisdom and instruction.
        """.trimIndent()
        val books = BibleRepository.parseBibleTsvStream(
            ByteArrayInputStream(tsv.toByteArray(Charsets.UTF_8))
        )
        assertEquals(2, books.size)
        assertEquals("Proverbs", books[1].name)
        assertEquals(2, books[1].chapters[0].size)
    }
}
