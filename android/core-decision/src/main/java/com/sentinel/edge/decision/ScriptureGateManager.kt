package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import com.sentinel.edge.common.EncryptedPrefsStore
import org.json.JSONObject
import java.util.Locale

data class SuggestedDistractionApp(
    val packageName: String,
    val displayName: String
)

/**
 * ScriptureGateManager
 *
 * Manages the Scripture-Gated App Blocker:
 * - User-selected gated app packages (with system-critical exclusions)
 * - Time-boxed per-app unlock passes persisted across process death
 * - Sequential offline Bible reading progress & daily completion telemetry
 */
class ScriptureGateManager(
    context: Context,
    prefsOverride: SharedPreferences? = null
) {

    companion object {
        private const val PREFS_NAME = "capyguard_scripture_gate"
        private const val ENCRYPTED_PREFS_NAME = "capyguard_scripture_gate_enc"

        private const val KEY_GATE_ENABLED = "scripture_gate_enabled"
        private const val KEY_GATED_PACKAGES = "scripture_gated_packages"
        private const val KEY_PASS_DURATION_MIN = "scripture_pass_duration_min"
        private const val KEY_MIN_READ_SECONDS = "scripture_min_read_seconds"
        private const val KEY_UNLOCK_EXPIRATIONS_JSON = "scripture_unlock_expirations_json"

        private const val KEY_BOOK_INDEX = "scripture_book_index"
        private const val KEY_CHAPTER_INDEX = "scripture_chapter_index"
        private const val KEY_VERSE_OFFSET = "scripture_verse_offset"
        private const val KEY_TOTAL_PASSAGES = "scripture_total_passages"
        private const val KEY_TODAY_PASSAGES = "scripture_today_passages"
        private const val KEY_LAST_DAY_BUCKET = "scripture_last_day_bucket"

        private const val KEY_SELECTED_TRANSLATION = "scripture_selected_translation"
        private const val KEY_ESV_API_KEY = "scripture_esv_api_key"
        private const val KEY_READING_MODE = "scripture_reading_mode"
        private const val KEY_SELECTED_DEVOTIONAL_ID = "scripture_selected_devotional_id"
        private const val KEY_DEVOTIONAL_ENTRY_INDEX = "scripture_devotional_entry_index"

        const val MODE_BIBLE = "bible"
        const val MODE_DEVOTIONAL = "devotional"

        const val DEFAULT_PASS_DURATION_MINUTES = 15
        const val MIN_PASS_DURATION_MINUTES = 5
        const val MAX_PASS_DURATION_MINUTES = 60

        const val DEFAULT_MIN_READ_SECONDS = 30
        const val MIN_READ_SECONDS = 15
        const val MAX_READ_SECONDS = 120

        const val DEFAULT_BOOK_INDEX = BibleRepository.DEFAULT_BOOK_INDEX_PROVERBS

        private const val MILLIS_PER_MINUTE = 60_000L
        private const val MILLIS_PER_DAY = 86_400_000L

        private val PROTECTED_SYSTEM_PACKAGES = setOf(
            "com.sentinel.edge",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.vending"
        )

        val SUGGESTED_DISTRACTION_APPS = listOf(
            SuggestedDistractionApp("com.instagram.android", "Instagram"),
            SuggestedDistractionApp("com.zhiliaoapp.musically", "TikTok"),
            SuggestedDistractionApp("com.ss.android.ugc.trill", "TikTok (Global)"),
            SuggestedDistractionApp("com.twitter.android", "X (Twitter)"),
            SuggestedDistractionApp("com.reddit.frontpage", "Reddit"),
            SuggestedDistractionApp("com.google.android.youtube", "YouTube"),
            SuggestedDistractionApp("com.facebook.katana", "Facebook"),
            SuggestedDistractionApp("com.snapchat.android", "Snapchat"),
            SuggestedDistractionApp("com.instagram.barcelona", "Threads"),
            SuggestedDistractionApp("com.discord", "Discord"),
            SuggestedDistractionApp("tv.twitch.android.app", "Twitch")
        )

        fun isProtectedPackage(packageName: String): Boolean {
            val normalized = packageName.trim().lowercase(Locale.ROOT)
            return normalized.isEmpty() || normalized in PROTECTED_SYSTEM_PACKAGES
        }
    }

    private val prefs: SharedPreferences = prefsOverride
        ?: EncryptedPrefsStore.openEncryptedPrefs(
            context = context.applicationContext,
            legacyPrefsName = PREFS_NAME,
            encryptedPrefsName = ENCRYPTED_PREFS_NAME
        )

    @Volatile
    private var cachedGatedPackages: Set<String>? = null

    @Volatile
    private var cachedExpirations: Map<String, Long>? = null

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_GATED_PACKAGES -> cachedGatedPackages = null
            KEY_UNLOCK_EXPIRATIONS_JSON -> cachedExpirations = null
        }
    }

    init {
        if (!prefs.contains(KEY_BOOK_INDEX)) {
            prefs.edit()
                .putBoolean(KEY_GATE_ENABLED, false)
                .putInt(KEY_PASS_DURATION_MIN, DEFAULT_PASS_DURATION_MINUTES)
                .putInt(KEY_MIN_READ_SECONDS, DEFAULT_MIN_READ_SECONDS)
                .putInt(KEY_BOOK_INDEX, DEFAULT_BOOK_INDEX)
                .putInt(KEY_CHAPTER_INDEX, 0)
                .putInt(KEY_VERSE_OFFSET, 0)
                .apply()
        }
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    fun isScriptureGateEnabled(): Boolean = prefs.getBoolean(KEY_GATE_ENABLED, false)

    @Synchronized
    fun setScriptureGateEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GATE_ENABLED, enabled).apply()
    }

    fun getPassDurationMinutes(): Int =
        prefs.getInt(KEY_PASS_DURATION_MIN, DEFAULT_PASS_DURATION_MINUTES)
            .coerceIn(MIN_PASS_DURATION_MINUTES, MAX_PASS_DURATION_MINUTES)

    @Synchronized
    fun setPassDurationMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(MIN_PASS_DURATION_MINUTES, MAX_PASS_DURATION_MINUTES)
        prefs.edit().putInt(KEY_PASS_DURATION_MIN, clamped).apply()
    }

    fun getMinReadSeconds(): Int =
        prefs.getInt(KEY_MIN_READ_SECONDS, DEFAULT_MIN_READ_SECONDS)
            .coerceIn(MIN_READ_SECONDS, MAX_READ_SECONDS)

    @Synchronized
    fun setMinReadSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(MIN_READ_SECONDS, MAX_READ_SECONDS)
        prefs.edit().putInt(KEY_MIN_READ_SECONDS, clamped).apply()
    }

    fun getGatedPackages(): Set<String> {
        cachedGatedPackages?.let { return it }
        return synchronized(this) {
            cachedGatedPackages?.let { return it }
            val loaded = (prefs.getStringSet(KEY_GATED_PACKAGES, emptySet()) ?: emptySet())
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { !isProtectedPackage(it) }
                .toSet()
            cachedGatedPackages = loaded
            loaded
        }
    }

    @Synchronized
    fun addGatedPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned)) return
        val updated = getGatedPackages().toMutableSet().apply { add(cleaned) }
        cachedGatedPackages = updated
        prefs.edit().putStringSet(KEY_GATED_PACKAGES, updated).apply()
    }

    @Synchronized
    fun removeGatedPackage(packageName: String) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        val updated = getGatedPackages().toMutableSet().apply { remove(cleaned) }
        cachedGatedPackages = updated
        prefs.edit().putStringSet(KEY_GATED_PACKAGES, updated).apply()
    }

    fun isPackageGated(packageName: String): Boolean {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        return cleaned in getGatedPackages()
    }

    fun shouldGatePackage(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isScriptureGateEnabled()) return false
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned) || cleaned !in getGatedPackages()) return false
        return !isAppCurrentlyUnlocked(cleaned, nowMs)
    }

    private fun getExpirationsMap(): Map<String, Long> {
        cachedExpirations?.let { return it }
        return synchronized(this) {
            cachedExpirations?.let { return it }
            val raw = prefs.getString(KEY_UNLOCK_EXPIRATIONS_JSON, null)
            val map = if (raw.isNullOrBlank()) {
                emptyMap()
            } else {
                try {
                    val obj = JSONObject(raw)
                    val parsed = HashMap<String, Long>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        parsed[k] = obj.optLong(k, 0L)
                    }
                    parsed
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            cachedExpirations = map
            map
        }
    }

    fun isAppCurrentlyUnlocked(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        val expiresAt = getExpirationsMap()[cleaned] ?: return false
        return nowMs < expiresAt
    }

    fun getRemainingUnlockSeconds(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        val expiresAt = getExpirationsMap()[cleaned] ?: return 0
        val diff = expiresAt - nowMs
        return if (diff <= 0L) 0 else ((diff + 999L) / 1000L).toInt()
    }

    @Synchronized
    fun grantUnlockPass(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned)) return
        val durationMs = getPassDurationMinutes().toLong() * MILLIS_PER_MINUTE
        val updated = getExpirationsMap()
            .filterValues { it > nowMs }
            .toMutableMap()
        updated[cleaned] = nowMs + durationMs
        saveExpirationsMap(updated)
    }

    @Synchronized
    fun revokeAllPasses() {
        saveExpirationsMap(emptyMap())
    }

    private fun saveExpirationsMap(map: Map<String, Long>) {
        cachedExpirations = map
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        prefs.edit().putString(KEY_UNLOCK_EXPIRATIONS_JSON, obj.toString()).apply()
    }

    // --- Reading Plan Position & Telemetry ---

    fun getCurrentBookIndex(): Int = prefs.getInt(KEY_BOOK_INDEX, DEFAULT_BOOK_INDEX).coerceAtLeast(0)

    fun getCurrentChapterIndex(bookIndex: Int = getCurrentBookIndex()): Int {
        val legacy = if (bookIndex == prefs.getInt(KEY_BOOK_INDEX, DEFAULT_BOOK_INDEX)) prefs.getInt(KEY_CHAPTER_INDEX, 0) else 0
        return prefs.getInt("${KEY_CHAPTER_INDEX}_$bookIndex", legacy).coerceAtLeast(0)
    }

    fun getCurrentVerseOffset(bookIndex: Int = getCurrentBookIndex()): Int {
        val legacy = if (bookIndex == prefs.getInt(KEY_BOOK_INDEX, DEFAULT_BOOK_INDEX)) prefs.getInt(KEY_VERSE_OFFSET, 0) else 0
        return prefs.getInt("${KEY_VERSE_OFFSET}_$bookIndex", legacy).coerceAtLeast(0)
    }

    @Synchronized
    fun setReadingPosition(bookIndex: Int, chapterIndex: Int, verseOffset: Int = 0) {
        prefs.edit()
            .putInt(KEY_BOOK_INDEX, bookIndex.coerceAtLeast(0))
            .putInt("${KEY_CHAPTER_INDEX}_$bookIndex", chapterIndex.coerceAtLeast(0))
            .putInt("${KEY_VERSE_OFFSET}_$bookIndex", verseOffset.coerceAtLeast(0))
            .putInt(KEY_CHAPTER_INDEX, chapterIndex.coerceAtLeast(0))
            .putInt(KEY_VERSE_OFFSET, verseOffset.coerceAtLeast(0))
            .apply()
    }

    @Synchronized
    fun advancePassage(
        versesRead: Int,
        totalVersesInChapter: Int,
        currentBookChaptersCount: Int,
        totalBooksCount: Int = 66,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val curBook = getCurrentBookIndex()
        val curChap = getCurrentChapterIndex(curBook)
        val curVerse = getCurrentVerseOffset(curBook)
        val nextVerse = curVerse + versesRead.coerceAtLeast(1)

        var nextBook = curBook
        var nextChap = curChap
        var finalVerse = nextVerse

        if (nextVerse >= totalVersesInChapter) {
            finalVerse = 0
            nextChap = curChap + 1
            if (nextChap >= currentBookChaptersCount.coerceAtLeast(1)) {
                nextChap = 0
                nextBook = (curBook + 1) % totalBooksCount.coerceAtLeast(1)
            }
        }

        val todayBucket = nowMs / MILLIS_PER_DAY
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        val prevToday = if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_PASSAGES, 0) else 0
        val total = prefs.getInt(KEY_TOTAL_PASSAGES, 0) + 1

        prefs.edit()
            .putInt(KEY_BOOK_INDEX, nextBook)
            .putInt("${KEY_CHAPTER_INDEX}_$nextBook", nextChap)
            .putInt("${KEY_VERSE_OFFSET}_$nextBook", finalVerse)
            .putInt(KEY_CHAPTER_INDEX, nextChap)
            .putInt(KEY_VERSE_OFFSET, finalVerse)
            .putLong(KEY_LAST_DAY_BUCKET, todayBucket)
            .putInt(KEY_TODAY_PASSAGES, prevToday + 1)
            .putInt(KEY_TOTAL_PASSAGES, total)
            .apply()
    }

    fun getTodayPassagesCompleted(nowMs: Long = System.currentTimeMillis()): Int {
        val todayBucket = nowMs / MILLIS_PER_DAY
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        return if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_PASSAGES, 0) else 0
    }

    fun getTotalPassagesCompleted(): Int = prefs.getInt(KEY_TOTAL_PASSAGES, 0)

    // --- Translation & ESV BYOK Key ---

    fun getSelectedTranslationId(): String {
        val raw = prefs.getString(KEY_SELECTED_TRANSLATION, ScriptureTranslationCatalog.ID_BBE)
        return ScriptureTranslationCatalog.findById(raw).id
    }

    @Synchronized
    fun setSelectedTranslationId(translationId: String) {
        val canonical = ScriptureTranslationCatalog.findById(translationId).id
        prefs.edit().putString(KEY_SELECTED_TRANSLATION, canonical).apply()
    }

    fun getEsvApiKey(): String = prefs.getString(KEY_ESV_API_KEY, "")?.trim().orEmpty()

    @Synchronized
    fun setEsvApiKey(apiKey: String) {
        prefs.edit().putString(KEY_ESV_API_KEY, apiKey.trim()).apply()
    }

    // --- Devotional Reading Mode & Progress ---

    fun getReadingMode(): String {
        val raw = prefs.getString(KEY_READING_MODE, MODE_BIBLE)
        return if (raw == MODE_DEVOTIONAL) MODE_DEVOTIONAL else MODE_BIBLE
    }

    @Synchronized
    fun setReadingMode(mode: String) {
        val safeMode = if (mode == MODE_DEVOTIONAL) MODE_DEVOTIONAL else MODE_BIBLE
        prefs.edit().putString(KEY_READING_MODE, safeMode).apply()
    }

    fun getSelectedDevotionalId(): String =
        prefs.getString(KEY_SELECTED_DEVOTIONAL_ID, "")?.trim().orEmpty()

    @Synchronized
    fun setSelectedDevotionalId(packId: String) {
        prefs.edit().putString(KEY_SELECTED_DEVOTIONAL_ID, packId.trim()).apply()
    }

    fun getDevotionalEntryIndex(): Int = prefs.getInt(KEY_DEVOTIONAL_ENTRY_INDEX, 0).coerceAtLeast(0)

    @Synchronized
    fun setDevotionalEntryIndex(index: Int) {
        prefs.edit().putInt(KEY_DEVOTIONAL_ENTRY_INDEX, index.coerceAtLeast(0)).apply()
    }

    @Synchronized
    fun advanceDevotionalEntry(
        totalEntries: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val nextIndex = if (totalEntries > 0) {
            (getDevotionalEntryIndex() + 1) % totalEntries
        } else {
            0
        }
        val todayBucket = nowMs / MILLIS_PER_DAY
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        val prevToday = if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_PASSAGES, 0) else 0
        val total = prefs.getInt(KEY_TOTAL_PASSAGES, 0) + 1

        prefs.edit()
            .putInt(KEY_DEVOTIONAL_ENTRY_INDEX, nextIndex)
            .putLong(KEY_LAST_DAY_BUCKET, todayBucket)
            .putInt(KEY_TODAY_PASSAGES, prevToday + 1)
            .putInt(KEY_TOTAL_PASSAGES, total)
            .apply()
    }
}
