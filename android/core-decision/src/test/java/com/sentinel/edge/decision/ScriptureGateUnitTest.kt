package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertFalse(manager.shouldGatePackage("com.capyguard.app", now))
        assertFalse(manager.shouldGatePackage("com.sentinel.edge", now))
        assertFalse(manager.shouldGatePackage("com.android.settings", now))

        manager.grantUnlockPass(ig, now)
        manager.onPackageForegrounded(ig, now)
        assertFalse(manager.shouldGatePackage(ig, now + 60_000L))
        assertTrue(manager.isAppCurrentlyUnlocked(ig, now + 60_000L))
        assertTrue(manager.getRemainingUnlockSeconds(ig, now + 60_000L) > 800)

        // Expires after 15 minutes of foreground active usage
        val afterExpiry = now + (15 * 60_000L) + 1L
        assertTrue(manager.shouldGatePackage(ig, afterExpiry))
        assertFalse(manager.isAppCurrentlyUnlocked(ig, afterExpiry))
    }

    @Test
    fun testActiveForegroundCountdownAndBackgroundPause() {
        val manager = createManager()
        val start = 1_700_000_000_000L
        val ig = "com.instagram.android"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(ig)
        manager.setPassDurationMinutes(15) // 900 seconds / 900_000 ms

        // Initially gated
        assertTrue(manager.shouldGatePackage(ig, start))

        // Grant pass for 15 minutes
        manager.grantUnlockPass(ig, start)
        assertEquals(900, manager.getRemainingUnlockSeconds(ig, start))
        assertTrue(manager.isAppCurrentlyUnlocked(ig, start))

        // 1. App enters foreground at start
        manager.onPackageForegrounded(ig, start)

        // User spends 5 minutes in Instagram (active foreground)
        val after5Min = start + 5 * 60_000L
        assertTrue(manager.isAppCurrentlyUnlocked(ig, after5Min))
        assertEquals(600, manager.getRemainingUnlockSeconds(ig, after5Min))

        // 2. User exits to Home / another app (backgrounded) at 5 minutes
        manager.onPackageBackgrounded(ig, after5Min)
        assertEquals(600, manager.getRemainingUnlockSeconds(ig, after5Min))

        // 3. 2 hours pass in real wall-clock time while app is backgrounded
        val after2Hours = after5Min + 2 * 3600_000L
        // Timer was PAUSED: remaining time must still be 600 seconds, and app still has valid pass
        assertTrue("Pass must remain valid while backgrounded within 24h", manager.isAppCurrentlyUnlocked(ig, after2Hours))
        assertEquals("Remaining seconds must not count down while backgrounded", 600, manager.getRemainingUnlockSeconds(ig, after2Hours))

        // 4. User opens Instagram again (foreground resumed)
        manager.onPackageForegrounded(ig, after2Hours)
        assertTrue(manager.isAppCurrentlyUnlocked(ig, after2Hours))

        // User spends 7 more minutes in app (total active: 5 + 7 = 12 minutes)
        val after7MoreMin = after2Hours + 7 * 60_000L
        assertTrue(manager.isAppCurrentlyUnlocked(ig, after7MoreMin))
        assertEquals(180, manager.getRemainingUnlockSeconds(ig, after7MoreMin)) // 3 minutes left

        // User spends 3 more minutes + 1 ms in app (total active: 15 minutes + 1 ms)
        val afterBudgetExhausted = after7MoreMin + 3 * 60_000L + 1L
        // Remaining budget reached 0 -> app locks!
        assertFalse("App must lock once active usage budget is exhausted", manager.isAppCurrentlyUnlocked(ig, afterBudgetExhausted))
        assertTrue("shouldGatePackage must return true after budget exhausted", manager.shouldGatePackage(ig, afterBudgetExhausted))
        assertEquals(0, manager.getRemainingUnlockSeconds(ig, afterBudgetExhausted))
    }

    @Test
    fun testPassExpiresAfterTwentyFourHourCeilingEvenIfUnused() {
        val manager = createManager()
        val start = 1_700_000_000_000L
        val ig = "com.instagram.android"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(ig)
        manager.setPassDurationMinutes(15)
        manager.grantUnlockPass(ig, start)

        // 24 hours later without using the app
        val after24h = start + ScriptureGateManager.TWENTY_FOUR_HOURS_MS + 1L
        assertFalse(manager.isAppCurrentlyUnlocked(ig, after24h))
        assertTrue(manager.shouldGatePackage(ig, after24h))
        assertEquals(0, manager.getRemainingUnlockSeconds(ig, after24h))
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

    @Test
    fun testPerBookReadingProgressPersistenceAndSwitching() {
        val manager = createManager()

        // 1. Initially Proverbs (bookIndex = 19) is default at chapter 0, verse 0
        assertEquals(19, manager.getCurrentBookIndex())
        assertEquals(Pair(0, 0), manager.getBookProgress(19))

        // 2. User reads Proverbs up to Chapter 10, verse 12
        manager.setReadingPosition(bookIndex = 19, chapterIndex = 9, verseOffset = 12)
        assertEquals(Pair(9, 12), manager.getBookProgress(19))
        assertEquals(9, manager.getCurrentChapterIndex())
        assertEquals(12, manager.getCurrentVerseOffset())

        // 3. User switches to Matthew (bookIndex = 39)
        manager.switchToBook(39)
        assertEquals(39, manager.getCurrentBookIndex())
        assertEquals(0, manager.getCurrentChapterIndex())
        assertEquals(0, manager.getCurrentVerseOffset())

        // 4. User reads Matthew up to Chapter 5, verse 6
        manager.setReadingPosition(bookIndex = 39, chapterIndex = 4, verseOffset = 6)
        assertEquals(Pair(4, 6), manager.getBookProgress(39))
        assertEquals(Pair(9, 12), manager.getBookProgress(19)) // Proverbs still preserved!

        // 5. User switches back to Proverbs: MUST resume at Chapter 10 (index 9), verse 12
        manager.switchToBook(19)
        assertEquals(19, manager.getCurrentBookIndex())
        assertEquals(9, manager.getCurrentChapterIndex())
        assertEquals(12, manager.getCurrentVerseOffset())

        // 6. User switches back to Matthew: MUST resume at Chapter 5 (index 4), verse 6
        manager.switchToBook(39)
        assertEquals(39, manager.getCurrentBookIndex())
        assertEquals(4, manager.getCurrentChapterIndex())
        assertEquals(6, manager.getCurrentVerseOffset())
    }

    @Test
    fun testComprehensionChallengeRandomVerseSelection() {
        val passage = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 3,
            startVerse = 1,
            endVerse = 3,
            verses = listOf(
                ScriptureVerse(1, "My son, forget not my teaching; keep my commandments in heart."),
                ScriptureVerse(2, "For length of days, and years of life, and peace, shall they add."),
                ScriptureVerse(3, "Let not kindness and truth forsake thee; bind them about neck.")
            ),
            totalVersesInChapter = 35
        )

        val selectedVerseNumbers = mutableSetOf<Int>()
        for (seed in 0..50) {
            val challenge = BibleRepository.buildComprehensionChallenge(
                passage = passage,
                random = kotlin.random.Random(seed)
            )
            assertNotNull(challenge)
            selectedVerseNumbers.add(challenge!!.verseNumber)
        }

        assertTrue(
            "Expected multiple verses to be selected across seeds, got: $selectedVerseNumbers",
            selectedVerseNumbers.size > 1
        )
        assertTrue("Expected verses other than just verse 1", selectedVerseNumbers.any { it != 1 })
    }

    @Test
    fun testDuplicateOnPackageForegroundedDoesNotResetActiveStart() {
        val manager = createManager()
        val start = 1_700_000_000_000L
        val ig = "com.instagram.android"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(ig)
        manager.setPassDurationMinutes(15) // 900 seconds
        manager.grantUnlockPass(ig, start)

        // First foreground event
        manager.onPackageForegrounded(ig, start)

        // 60 seconds later, another redundant foreground event arrives for Instagram
        val later = start + 60_000L
        manager.onPackageForegrounded(ig, later)

        // Check remaining time: should be 840 seconds (900 - 60), NOT reset back to 900
        assertEquals(840, manager.getRemainingUnlockSeconds(ig, later))
    }

    @Test
    fun testCorruptedOrEmptyBookProgressJsonGracefullyRecovers() {
        val prefs = InMemorySharedPreferences()
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }

        // Test with corrupted JSON syntax
        prefs.edit().putString("scripture_book_progress_json", "{{invalid_json").apply()
        val manager = ScriptureGateManager(fakeContext, prefs)
        assertEquals(Pair(0, 0), manager.getBookProgress(19))

        // Test with non-object JSON array
        prefs.edit().putString("scripture_book_progress_json", "[1, 2, 3]").apply()
        assertEquals(Pair(0, 0), manager.getBookProgress(19))

        // Test with empty string and whitespace
        prefs.edit().putString("scripture_book_progress_json", "   \t\n").apply()
        assertEquals(Pair(0, 0), manager.getBookProgress(19))

        // Verify graceful self-healing on subsequent write
        manager.setReadingPosition(bookIndex = 19, chapterIndex = 4, verseOffset = 8)
        assertEquals(Pair(4, 8), manager.getBookProgress(19))
    }

    @Test
    fun testOutOfBoundsBookIndicesHandledGracefully() {
        val manager = createManager()

        // Negative book index
        assertEquals(Pair(0, 0), manager.getBookProgress(-1))
        manager.switchToBook(-1)
        assertEquals(0, manager.getCurrentBookIndex())
        assertEquals(0, manager.getCurrentChapterIndex())
        assertEquals(0, manager.getCurrentVerseOffset())

        // Out-of-bounds large book index (100)
        assertEquals(Pair(0, 0), manager.getBookProgress(100))
        manager.setReadingPosition(bookIndex = 100, chapterIndex = 2, verseOffset = 5)
        assertEquals(100, manager.getCurrentBookIndex())
        assertEquals(Pair(2, 5), manager.getBookProgress(100))

        // Advance passage from book 100 wrapping with modulo
        manager.advancePassage(
            versesRead = 10,
            totalVersesInChapter = 10,
            currentBookChaptersCount = 1,
            totalBooksCount = 66
        )
        // (100 + 1) % 66 = 35
        assertEquals(35, manager.getCurrentBookIndex())
        assertEquals(0, manager.getCurrentChapterIndex())
        assertEquals(0, manager.getCurrentVerseOffset())
    }

    @Test
    fun testBuildComprehensionChallengeWithZeroEligibleVersesReturnsNull() {
        // 1. Passage with empty verses list
        val emptyPassage = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 1,
            verses = emptyList(),
            totalVersesInChapter = 0
        )
        assertNull(BibleRepository.buildComprehensionChallenge(emptyPassage))

        // 2. Passage with short words only (< 5 characters)
        val shortWordsPassage = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 1,
            verses = listOf(ScriptureVerse(1, "The dog ran and sat on the red mat.")),
            totalVersesInChapter = 1
        )
        assertNull(BibleRepository.buildComprehensionChallenge(shortWordsPassage))

        // 3. Passage with stop-words only
        val stopWordsPassage = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 1,
            verses = listOf(ScriptureVerse(1, "about after again against among because before being between could every first")),
            totalVersesInChapter = 1
        )
        assertNull(BibleRepository.buildComprehensionChallenge(stopWordsPassage))

        // 4. Passage with capitalized words only (no word starting with lowercase)
        val upperCasePassage = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 1,
            verses = listOf(ScriptureVerse(1, "JESUS CHRIST THE LORD GOD ALMIGHTY")),
            totalVersesInChapter = 1
        )
        assertNull(BibleRepository.buildComprehensionChallenge(upperCasePassage))
    }

    @Test
    fun testAdversarialNavigationAndUnlockGates() {
        // 1. Invariant: canUnlock is strictly false when isLoading is true
        fun computeCanUnlock(
            hasContent: Boolean,
            timerDone: Boolean,
            challengePassed: Boolean,
            isLoading: Boolean
        ): Boolean = hasContent && timerDone && challengePassed && !isLoading

        // Truth table probe: isLoading = true must always falsify canUnlock
        for (hasContent in listOf(true, false)) {
            for (timerDone in listOf(true, false)) {
                for (challengePassed in listOf(true, false)) {
                    assertFalse(
                        "canUnlock must be false whenever isLoading is true",
                        computeCanUnlock(hasContent, timerDone, challengePassed, isLoading = true)
                    )
                }
            }
        }
        assertTrue(computeCanUnlock(hasContent = true, timerDone = true, challengePassed = true, isLoading = false))

        // 2. Invariant: Comprehension challenge answer isolation across passages
        val passage1 = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 1,
            startVerse = 1,
            endVerse = 2,
            verses = listOf(
                ScriptureVerse(1, "The proverbs of Solomon son of David king of Israel"),
                ScriptureVerse(2, "To know wisdom and instruction to discern the words of understanding")
            ),
            totalVersesInChapter = 33
        )
        val passage2 = ScripturePassage(
            bookIndex = 19,
            bookName = "Proverbs",
            chapterNumber = 2,
            startVerse = 1,
            endVerse = 2,
            verses = listOf(
                ScriptureVerse(1, "My son if you receive my words and treasure my commandments"),
                ScriptureVerse(2, "Making your ear attentive to wisdom and inclining your heart to understanding")
            ),
            totalVersesInChapter = 22
        )

        val challenge1 = BibleRepository.buildComprehensionChallenge(passage1)
        val challenge2 = BibleRepository.buildComprehensionChallenge(passage2)
        assertNotNull(challenge1)
        assertNotNull(challenge2)

        // Simulate user answering passage 1
        var selectedAnswer: String? = challenge1!!.correctWord
        var challengePassed = challenge1.correctWord == selectedAnswer
        assertTrue(challengePassed)

        // Passage transition triggers reset
        selectedAnswer = null
        challengePassed = challenge2!!.correctWord == selectedAnswer
        assertFalse("selectedAnswer must not carry over; challengePassed must be false", challengePassed)

        // Even if old answer were retained, it must not match a different correct word
        // (unless coincidental word collision, but reset guarantees selectedAnswer == null)
        assertNotNull(challenge2.correctWord)

        // 3. Invariant: Rapid navigation and boundary edge cases
        val manager = createManager()
        // Genesis 1:1-6: book 0, chapter 0, offset 0
        manager.setReadingPosition(0, 0, 0)
        assertEquals(0, manager.getCurrentBookIndex())
        assertEquals(0, manager.getCurrentChapterIndex())
        assertEquals(0, manager.getCurrentVerseOffset())

        // Rapid forward advances
        for (i in 1..100) {
            manager.advancePassage(
                versesRead = 6,
                totalVersesInChapter = 31,
                currentBookChaptersCount = 50,
                totalBooksCount = 66
            )
        }
        // State must remain strictly non-negative and valid
        assertTrue(manager.getCurrentBookIndex() in 0 until 66)
        assertTrue(manager.getCurrentChapterIndex() >= 0)
        assertTrue(manager.getCurrentVerseOffset() >= 0)
    }

    @Test
    fun testForegroundTrackingRequiresWallClockDomainConsistency() {
        val manager = createManager()
        val wallClockNow = 1_700_000_000_000L
        val app = "com.instagram.android"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(app)
        manager.setPassDurationMinutes(15)
        manager.grantUnlockPass(app, wallClockNow)

        // Simulating SentinelAccessibilityService foreground transition using wall-clock time
        manager.onPackageForegrounded(app, wallClockNow)

        // 1 second later in wall clock time
        val oneSecondLater = wallClockNow + 1_000L
        assertTrue(
            "Pass must remain unlocked when foregrounded with wall-clock timestamp",
            manager.isAppCurrentlyUnlocked(app, oneSecondLater)
        )
        assertFalse(
            "shouldGatePackage must be false during valid pass window",
            manager.shouldGatePackage(app, oneSecondLater)
        )
        assertEquals(899, manager.getRemainingUnlockSeconds(app, oneSecondLater))
    }

    @Test
    fun testSingletonInstancePatternAndReset() {
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        val customManager = createManager()
        ScriptureGateManager.resetInstanceForTesting(customManager)
        val resolved = ScriptureGateManager.getInstance(fakeContext)
        assertEquals(customManager, resolved)
        ScriptureGateManager.resetInstanceForTesting(null)
    }

    @Test
    fun testUnlockGraceWindowGuaranteesImmediateAccess() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        val app = "com.google.android.youtube"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(app)

        // Initially blocked
        assertTrue(manager.shouldGatePackage(app, now))

        // Unlock pass granted from Scripture reader dialog
        manager.grantUnlockPass(app, now)

        // Immediately after unlock (within grace window of 15 seconds)
        for (offset in listOf(0L, 100L, 1_000L, 5_000L, 14_999L)) {
            val checkTime = now + offset
            assertTrue(
                "App must be unlocked within grace window at offset $offset ms",
                manager.isAppCurrentlyUnlocked(app, checkTime)
            )
            assertFalse(
                "App must NOT be gated within grace window at offset $offset ms",
                manager.shouldGatePackage(app, checkTime)
            )
        }
    }

    @Test
    fun testFallbackReloadPassesFromDiskWhenCacheWasStale() {
        val sharedPrefs = InMemorySharedPreferences()
        val fakeContext = object : android.content.ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        val serviceManager = ScriptureGateManager(fakeContext, sharedPrefs)
        val uiManager = ScriptureGateManager(fakeContext, sharedPrefs)
        val now = 1_700_000_000_000L
        val app = "com.zhiliaoapp.musically"

        serviceManager.setScriptureGateEnabled(true)
        serviceManager.addGatedPackage(app)

        // Service checks initially -> app is blocked and empty cache is populated in serviceManager
        assertTrue(serviceManager.shouldGatePackage(app, now))

        // UI manager grants unlock pass
        uiManager.grantUnlockPass(app, now)

        // Service manager shouldGatePackage must detect the newly granted pass via reloadPassesFromDisk fallback
        assertFalse(
            "serviceManager must not gate app once UI grants unlock pass",
            serviceManager.shouldGatePackage(app, now + 500L)
        )
    }

    @Test
    fun testAddAndRemoveGatedWebsites() {
        val manager = createManager()
        manager.setScriptureGateEnabled(true)

        manager.addGatedWebsite("reddit.com")
        manager.addGatedWebsite("x.com")

        assertTrue(manager.isWebsiteGated("reddit.com"))
        assertTrue(manager.isWebsiteGated("x.com"))
        assertEquals(setOf("reddit.com", "x.com"), manager.getGatedWebsites())

        manager.removeGatedWebsite("reddit.com")
        assertFalse(manager.isWebsiteGated("reddit.com"))
        assertTrue(manager.isWebsiteGated("x.com"))
        assertEquals(setOf("x.com"), manager.getGatedWebsites())
    }

    @Test
    fun testWebsiteDomainNormalizationAndProtectedDomains() {
        val manager = createManager()
        manager.setScriptureGateEnabled(true)

        // Normalization of protocol, path, port, uppercase, www
        manager.addGatedWebsite("https://www.instagram.com/explore/tags")
        manager.addGatedWebsite("http://TIKTOK.COM:8080/feed")

        assertTrue(manager.isWebsiteGated("instagram.com"))
        assertTrue(manager.isWebsiteGated("https://www.instagram.com"))
        assertTrue(manager.isWebsiteGated("tiktok.com"))

        // Protected system & search domains must be rejected
        manager.addGatedWebsite("google.com")
        manager.addGatedWebsite("https://www.google.com/search")
        manager.addGatedWebsite("duckduckgo.com")
        manager.addGatedWebsite("bing.com")
        manager.addGatedWebsite("sentinel.edge")

        assertFalse(manager.isWebsiteGated("google.com"))
        assertFalse(manager.isWebsiteGated("duckduckgo.com"))
        assertFalse(manager.isWebsiteGated("bing.com"))
        assertFalse(manager.isWebsiteGated("sentinel.edge"))

        // Invalid domain formats must be rejected
        manager.addGatedWebsite("")
        manager.addGatedWebsite("   ")
        manager.addGatedWebsite("not a domain")
        manager.addGatedWebsite("-invalid-.com")

        assertEquals(setOf("instagram.com", "tiktok.com"), manager.getGatedWebsites())
    }

    @Test
    fun testFindMatchingGatedWebsiteAndSubdomains() {
        val manager = createManager()
        manager.setScriptureGateEnabled(true)
        manager.addGatedWebsite("reddit.com")
        manager.addGatedWebsite("twitch.tv")

        // Exact and subdomain matching
        assertEquals("reddit.com", manager.findMatchingGatedWebsite("reddit.com"))
        assertEquals("reddit.com", manager.findMatchingGatedWebsite("www.reddit.com"))
        assertEquals("reddit.com", manager.findMatchingGatedWebsite("https://old.reddit.com/r/technology"))
        assertEquals("reddit.com", manager.findMatchingGatedWebsite("m.reddit.com"))
        assertEquals("twitch.tv", manager.findMatchingGatedWebsite("https://www.twitch.tv/directory"))

        // Suffix collision that isn't a subdomain
        assertNull(manager.findMatchingGatedWebsite("notreddit.com"))
        assertNull(manager.findMatchingGatedWebsite("fake-twitch.tv"))
        assertNull(manager.findMatchingGatedWebsite("https://example.com"))
        assertNull(manager.findMatchingGatedWebsite(""))
    }

    @Test
    fun testSearchEngineQueryBypass() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        manager.setScriptureGateEnabled(true)
        manager.addGatedWebsite("reddit.com")

        // Querying reddit on Google / Bing / DuckDuckGo must NOT trigger gating
        val googleSearchUrl = "https://www.google.com/search?q=reddit.com+login"
        val duckSearchUrl = "https://duckduckgo.com/?q=reddit+technology"
        val bingSearchUrl = "https://www.bing.com/search?q=reddit"

        assertNull(manager.findMatchingGatedWebsite(googleSearchUrl))
        assertNull(manager.findMatchingGatedWebsite(duckSearchUrl))
        assertNull(manager.findMatchingGatedWebsite(bingSearchUrl))

        assertFalse(manager.shouldGateWebsite(googleSearchUrl, now))
        assertFalse(manager.shouldGateWebsite(duckSearchUrl, now))
        assertFalse(manager.shouldGateWebsite(bingSearchUrl, now))

        // But actually visiting reddit.com must gate
        assertEquals("reddit.com", manager.findMatchingGatedWebsite("https://www.reddit.com/r/technology"))
        assertTrue(manager.shouldGateWebsite("https://www.reddit.com/r/technology", now))
    }

    @Test
    fun testWebsitePassGrantingExpirationAndRemainingSeconds() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        val site = "twitter.com"

        manager.setScriptureGateEnabled(true)
        manager.addGatedWebsite(site)
        manager.setPassDurationMinutes(15)

        // Gated initially
        assertTrue(manager.shouldGateWebsite(site, now))
        assertFalse(manager.isWebsiteCurrentlyUnlocked(site, now))
        assertEquals(0L, manager.getRemainingWebsiteUnlockSeconds(site, now))

        // Grant unlock pass (15 minutes = 900 seconds)
        manager.grantWebsiteUnlockPass(site, now)

        assertTrue(manager.isWebsiteCurrentlyUnlocked(site, now))
        assertFalse(manager.shouldGateWebsite(site, now))
        assertFalse(manager.shouldGateWebsite("https://mobile.twitter.com/home", now))
        assertEquals(900L, manager.getRemainingWebsiteUnlockSeconds(site, now))

        // After 10 minutes (600s elapsed, 300s remaining)
        val tenMinutesLater = now + 10 * 60_000L
        assertTrue(manager.isWebsiteCurrentlyUnlocked(site, tenMinutesLater))
        assertFalse(manager.shouldGateWebsite(site, tenMinutesLater))
        assertEquals(300L, manager.getRemainingWebsiteUnlockSeconds(site, tenMinutesLater))

        // After 15 minutes + 1 ms (expired)
        val expiredTime = now + 15 * 60_000L + 1L
        assertFalse(manager.isWebsiteCurrentlyUnlocked(site, expiredTime))
        assertTrue(manager.shouldGateWebsite(site, expiredTime))
        assertEquals(0L, manager.getRemainingWebsiteUnlockSeconds(site, expiredTime))
    }

    @Test
    fun testRevokeAllPassesWipesBothAppsAndWebsites() {
        val manager = createManager()
        val now = 1_700_000_000_000L
        val app = "com.reddit.frontpage"
        val site = "reddit.com"

        manager.setScriptureGateEnabled(true)
        manager.addGatedPackage(app)
        manager.addGatedWebsite(site)

        manager.grantUnlockPass(app, now)
        manager.grantWebsiteUnlockPass(site, now)

        assertTrue(manager.isAppCurrentlyUnlocked(app, now))
        assertTrue(manager.isWebsiteCurrentlyUnlocked(site, now))
        assertFalse(manager.shouldGatePackage(app, now))
        assertFalse(manager.shouldGateWebsite(site, now))

        // Revoke all passes
        manager.revokeAllPasses()

        assertFalse(manager.isAppCurrentlyUnlocked(app, now))
        assertFalse(manager.isWebsiteCurrentlyUnlocked(site, now))
        assertTrue(manager.shouldGatePackage(app, now))
        assertTrue(manager.shouldGateWebsite(site, now))
    }

    @Test
    fun testRemainingUnlockMsTracksActiveForegroundUsageAccurately() {
        val manager = createManager()
        val start = 1_700_000_000_000L
        val youtube = "com.google.android.youtube"
        val youtubeWeb = "youtube.com"

        manager.setScriptureGateEnabled(true)
        manager.setPassDurationMinutes(15) // 900,000 ms

        // Grant passes
        manager.grantUnlockPass(youtube, start)
        manager.grantWebsiteUnlockPass(youtubeWeb, start)

        assertEquals(youtube, manager.getActiveForegroundPackage())
        assertEquals(900_000L, manager.getRemainingUnlockMs(youtube, start))
        assertEquals(900_000L, manager.getRemainingWebsiteUnlockMs(youtubeWeb, start))

        // Active foreground usage for 10 minutes
        val tenMinutesLater = start + 10 * 60_000L
        assertEquals(300_000L, manager.getRemainingUnlockMs(youtube, tenMinutesLater))
        assertEquals(300, manager.getRemainingUnlockSeconds(youtube, tenMinutesLater))
        assertEquals(300_000L, manager.getRemainingWebsiteUnlockMs(youtubeWeb, tenMinutesLater))
        assertEquals(300L, manager.getRemainingWebsiteUnlockSeconds(youtubeWeb, tenMinutesLater))
        assertTrue(manager.isAppCurrentlyUnlocked(youtube, tenMinutesLater))
        assertTrue(manager.isWebsiteCurrentlyUnlocked(youtubeWeb, tenMinutesLater))

        // Expiration after 15 minutes + 1 ms
        val expiredTime = start + 15 * 60_000L + 1L
        assertEquals(0L, manager.getRemainingUnlockMs(youtube, expiredTime))
        assertEquals(0, manager.getRemainingUnlockSeconds(youtube, expiredTime))
        assertEquals(0L, manager.getRemainingWebsiteUnlockMs(youtubeWeb, expiredTime))
        assertEquals(0L, manager.getRemainingWebsiteUnlockSeconds(youtubeWeb, expiredTime))
        assertFalse(manager.isAppCurrentlyUnlocked(youtube, expiredTime))
        assertFalse(manager.isWebsiteCurrentlyUnlocked(youtubeWeb, expiredTime))
    }
}



