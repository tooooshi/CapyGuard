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

data class SuggestedDistractionWebsite(
    val domain: String,
    val displayName: String
)

data class AppUnlockPass(
    val remainingUsageMs: Long,
    val grantedAtMs: Long
) {
    val absoluteExpiryMs: Long get() = grantedAtMs + ScriptureGateManager.TWENTY_FOUR_HOURS_MS
    fun isExpired(nowMs: Long): Boolean = remainingUsageMs <= 0L || nowMs >= absoluteExpiryMs
}

private object BookProgressSerializer {
    fun parse(raw: String?): Map<Int, Pair<Int, Int>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val parsed = HashMap<Int, Pair<Int, Int>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val bookIdx = k.toIntOrNull() ?: continue
                val entry = obj.getJSONObject(k)
                val c = entry.optInt("c", 0)
                val v = entry.optInt("v", 0)
                parsed[bookIdx] = Pair(c, v)
            }
            parsed
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun serialize(map: Map<Int, Pair<Int, Int>>): String {
        val obj = JSONObject()
        for ((b, cv) in map) {
            val entry = JSONObject().apply {
                put("c", cv.first)
                put("v", cv.second)
            }
            obj.put(b.toString(), entry)
        }
        return obj.toString()
    }
}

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
        private const val KEY_GATED_WEBSITES = "scripture_gated_websites"
        private const val KEY_PASS_DURATION_MIN = "scripture_pass_duration_min"
        private const val KEY_MIN_READ_SECONDS = "scripture_min_read_seconds"
        private const val KEY_UNLOCK_EXPIRATIONS_JSON = "scripture_unlock_expirations_json"
        private const val KEY_WEBSITE_UNLOCK_EXPIRATIONS_JSON = "scripture_website_unlock_expirations_json"
        private const val KEY_BOOK_PROGRESS_JSON = "scripture_book_progress_json"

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
        const val TWENTY_FOUR_HOURS_MS = MILLIS_PER_DAY

        private val PROTECTED_SYSTEM_PACKAGES = setOf(
            "com.capyguard.app",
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

        val SUGGESTED_DISTRACTION_WEBSITES = listOf(
            SuggestedDistractionWebsite("reddit.com", "Reddit"),
            SuggestedDistractionWebsite("x.com", "X"),
            SuggestedDistractionWebsite("twitter.com", "Twitter"),
            SuggestedDistractionWebsite("instagram.com", "Instagram"),
            SuggestedDistractionWebsite("tiktok.com", "TikTok"),
            SuggestedDistractionWebsite("youtube.com", "YouTube"),
            SuggestedDistractionWebsite("twitch.tv", "Twitch"),
            SuggestedDistractionWebsite("facebook.com", "Facebook"),
            SuggestedDistractionWebsite("threads.net", "Threads"),
            SuggestedDistractionWebsite("discord.com", "Discord")
        )

        private val PROTECTED_SYSTEM_DOMAINS = setOf(
            "google.com",
            "bing.com",
            "duckduckgo.com",
            "sentinel.edge"
        )

        const val UNLOCK_GRACE_WINDOW_MS = 15_000L

        @Volatile
        private var instance: ScriptureGateManager? = null

        fun getInstance(context: Context): ScriptureGateManager {
            return instance ?: synchronized(this) {
                instance ?: ScriptureGateManager(context.applicationContext).also { instance = it }
            }
        }

        fun resetInstanceForTesting(testInstance: ScriptureGateManager? = null) {
            instance = testInstance
        }

        fun isProtectedPackage(packageName: String): Boolean {
            val normalized = packageName.trim().lowercase(Locale.ROOT)
            return normalized.isEmpty() || normalized in PROTECTED_SYSTEM_PACKAGES
        }

        fun isProtectedWebsite(domain: String): Boolean {
            val normalized = CustomFilterManager.normalizeDomain(domain)
            if (normalized.isEmpty()) return true
            return PROTECTED_SYSTEM_DOMAINS.any { protected ->
                normalized == protected || normalized.endsWith(".$protected")
            }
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
    private var cachedGatedWebsites: Set<String>? = null

    @Volatile
    private var cachedPasses: Map<String, AppUnlockPass>? = null

    @Volatile
    private var cachedWebsitePasses: Map<String, AppUnlockPass>? = null

    @Volatile
    private var cachedBookProgress: Map<Int, Pair<Int, Int>>? = null

    @Volatile
    private var activeForegroundPackage: String? = null

    @Volatile
    private var activeForegroundStartTimeMs: Long = 0L

    @Volatile
    private var lastUnlockGrantedAtMs: Long = 0L

    @Volatile
    private var lastUnlockedPackage: String? = null

    @Volatile
    private var lastUnlockedWebsite: String? = null

    @Volatile
    private var lastWebsiteUnlockGrantedAtMs: Long = 0L

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_GATED_PACKAGES -> cachedGatedPackages = null
            KEY_GATED_WEBSITES -> cachedGatedWebsites = null
            KEY_UNLOCK_EXPIRATIONS_JSON -> cachedPasses = null
            KEY_WEBSITE_UNLOCK_EXPIRATIONS_JSON -> cachedWebsitePasses = null
            KEY_BOOK_PROGRESS_JSON -> cachedBookProgress = null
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
        if (isProtectedPackage(cleaned)) return false
        return cleaned in getGatedPackages()
    }

    fun shouldGatePackage(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isScriptureGateEnabled()) return false
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned) || cleaned !in getGatedPackages()) return false
        if (isAppCurrentlyUnlocked(cleaned, nowMs)) return false
        reloadPassesFromDisk()
        return !isAppCurrentlyUnlocked(cleaned, nowMs)
    }

    fun getGatedWebsites(): Set<String> {
        cachedGatedWebsites?.let { return it }
        return synchronized(this) {
            cachedGatedWebsites?.let { return it }
            val loaded = (prefs.getStringSet(KEY_GATED_WEBSITES, emptySet()) ?: emptySet())
                .map { CustomFilterManager.normalizeDomain(it) }
                .filter { !isProtectedWebsite(it) && CustomFilterManager.isDomainFormat(it) }
                .toSet()
            cachedGatedWebsites = loaded
            loaded
        }
    }

    @Synchronized
    fun addGatedWebsite(domain: String) {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        if (isProtectedWebsite(cleaned) || !CustomFilterManager.isDomainFormat(cleaned)) return
        val updated = getGatedWebsites().toMutableSet().apply { add(cleaned) }
        cachedGatedWebsites = updated
        prefs.edit().putStringSet(KEY_GATED_WEBSITES, updated).apply()
    }

    @Synchronized
    fun removeGatedWebsite(domain: String) {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        val updated = getGatedWebsites().toMutableSet().apply { remove(cleaned) }
        cachedGatedWebsites = updated
        prefs.edit().putStringSet(KEY_GATED_WEBSITES, updated).apply()
    }

    fun isWebsiteGated(domain: String): Boolean {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        if (isProtectedWebsite(cleaned) || !CustomFilterManager.isDomainFormat(cleaned)) return false
        return cleaned in getGatedWebsites()
    }

    fun findMatchingGatedWebsite(urlOrHost: String): String? {
        if (urlOrHost.isBlank()) return null
        if (DecisionPatterns.isSearchEngineQueryOrMediaUrl(urlOrHost)) return null
        val gated = getGatedWebsites()
        if (gated.isEmpty()) return null

        val rawHosts = DecisionPatterns.extractHostsFromText(urlOrHost)
        val directHost = CustomFilterManager.normalizeDomain(urlOrHost)
        val candidateHosts = LinkedHashSet<String>().apply {
            addAll(rawHosts)
            if (directHost.isNotEmpty()) add(directHost)
        }

        for (host in candidateHosts) {
            val cleanHost = host.removePrefix("www.").trimEnd('.')
            val matched = gated.firstOrNull { domain ->
                cleanHost == domain || cleanHost.endsWith(".$domain") || host == domain || host.endsWith(".$domain")
            }
            if (matched != null) return matched
        }
        return null
    }

    fun shouldGateWebsite(
        urlOrHost: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isScriptureGateEnabled()) return false
        val matched = findMatchingGatedWebsite(urlOrHost) ?: return false
        if (isProtectedWebsite(matched)) return false
        if (isWebsiteCurrentlyUnlocked(matched, nowMs)) return false
        reloadWebsitePassesFromDisk()
        return !isWebsiteCurrentlyUnlocked(matched, nowMs)
    }

    @Synchronized
    fun reloadPassesFromDisk(): Map<String, AppUnlockPass> {
        cachedPasses = null
        return getPassesMap()
    }

    private fun getPassesMap(): Map<String, AppUnlockPass> {
        cachedPasses?.let { return it }
        return synchronized(this) {
            cachedPasses?.let { return it }
            val raw = prefs.getString(KEY_UNLOCK_EXPIRATIONS_JSON, null)
            val map = if (raw.isNullOrBlank()) {
                emptyMap()
            } else {
                try {
                    val obj = JSONObject(raw)
                    val parsed = HashMap<String, AppUnlockPass>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val passObj = obj.optJSONObject(k)
                        if (passObj != null) {
                            val remaining = passObj.optLong("remainingUsageMs", 0L)
                            val grantedAt = passObj.optLong("grantedAtMs", 0L)
                            parsed[k] = AppUnlockPass(remainingUsageMs = remaining, grantedAtMs = grantedAt)
                        } else {
                            val legacyExpiresAt = obj.optLong(k, 0L)
                            if (legacyExpiresAt > 0L) {
                                val remaining = (legacyExpiresAt - System.currentTimeMillis()).coerceAtLeast(0L)
                                parsed[k] = AppUnlockPass(
                                    remainingUsageMs = remaining,
                                    grantedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                    parsed
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            cachedPasses = map
            map
        }
    }

    @Synchronized
    fun onPackageForegrounded(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned)) return
        if (activeForegroundPackage == cleaned) {
            return
        }

        val currentActive = activeForegroundPackage
        if (currentActive != null && currentActive != cleaned) {
            internalBackgroundPackage(currentActive, nowMs)
        }

        val passes = getPassesMap()
        val pass = passes[cleaned]
        if (pass != null) {
            if (pass.isExpired(nowMs)) {
                val updated = passes.toMutableMap()
                updated.remove(cleaned)
                savePassesMap(updated)
                activeForegroundPackage = null
                activeForegroundStartTimeMs = 0L
            } else {
                activeForegroundPackage = cleaned
                activeForegroundStartTimeMs = nowMs
            }
        }
    }

    @Synchronized
    fun onPackageBackgrounded(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        internalBackgroundPackage(cleaned, nowMs)
    }

    private fun internalBackgroundPackage(cleaned: String, nowMs: Long) {
        if (activeForegroundPackage == cleaned) {
            val elapsed = (nowMs - activeForegroundStartTimeMs).coerceAtLeast(0L)
            val passes = getPassesMap().toMutableMap()
            val pass = passes[cleaned]
            if (pass != null) {
                val newRemaining = pass.remainingUsageMs - elapsed
                if (newRemaining <= 0L || nowMs >= pass.absoluteExpiryMs) {
                    passes.remove(cleaned)
                } else {
                    passes[cleaned] = pass.copy(remainingUsageMs = newRemaining)
                }
                savePassesMap(passes)
            }
            activeForegroundPackage = null
            activeForegroundStartTimeMs = 0L
        }
    }

    @Synchronized
    fun isAppCurrentlyUnlocked(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (cleaned == lastUnlockedPackage && (nowMs - lastUnlockGrantedAtMs) in 0L..UNLOCK_GRACE_WINDOW_MS) {
            return true
        }
        val passes = getPassesMap()
        val pass = passes[cleaned] ?: return false

        if (nowMs >= pass.absoluteExpiryMs) {
            val updated = passes.toMutableMap()
            updated.remove(cleaned)
            if (activeForegroundPackage == cleaned) {
                activeForegroundPackage = null
                activeForegroundStartTimeMs = 0L
            }
            savePassesMap(updated)
            return false
        }

        return if (activeForegroundPackage == cleaned) {
            val elapsed = (nowMs - activeForegroundStartTimeMs).coerceAtLeast(0L)
            val effectiveRemaining = pass.remainingUsageMs - elapsed
            if (effectiveRemaining <= 0L) {
                val updated = passes.toMutableMap()
                updated.remove(cleaned)
                activeForegroundPackage = null
                activeForegroundStartTimeMs = 0L
                savePassesMap(updated)
                false
            } else {
                true
            }
        } else {
            pass.remainingUsageMs > 0L
        }
    }

    fun getActiveForegroundPackage(): String? = activeForegroundPackage

    @Synchronized
    fun getRemainingUnlockMs(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        val pass = getPassesMap()[cleaned] ?: return 0L
        if (nowMs >= pass.absoluteExpiryMs) return 0L

        val remainingMs = if (activeForegroundPackage == cleaned) {
            val elapsed = (nowMs - activeForegroundStartTimeMs).coerceAtLeast(0L)
            (pass.remainingUsageMs - elapsed).coerceAtLeast(0L)
        } else {
            pass.remainingUsageMs
        }

        return remainingMs.coerceAtLeast(0L)
    }

    @Synchronized
    fun getRemainingUnlockSeconds(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val remainingMs = getRemainingUnlockMs(packageName, nowMs)
        return if (remainingMs <= 0L) 0 else ((remainingMs + 999L) / 1000L).toInt()
    }

    @Synchronized
    fun grantUnlockPass(
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = packageName.trim().lowercase(Locale.ROOT)
        if (isProtectedPackage(cleaned)) return
        val durationMs = getPassDurationMinutes().toLong() * MILLIS_PER_MINUTE
        val updated = getPassesMap()
            .filterValues { !it.isExpired(nowMs) }
            .toMutableMap()
        updated[cleaned] = AppUnlockPass(remainingUsageMs = durationMs, grantedAtMs = nowMs)
        savePassesMap(updated)
        activeForegroundPackage = cleaned
        activeForegroundStartTimeMs = nowMs
        lastUnlockGrantedAtMs = nowMs
        lastUnlockedPackage = cleaned
    }

    @Synchronized
    fun revokeAllPasses() {
        activeForegroundPackage = null
        activeForegroundStartTimeMs = 0L
        lastUnlockGrantedAtMs = 0L
        lastUnlockedPackage = null
        savePassesMap(emptyMap())

        lastWebsiteUnlockGrantedAtMs = 0L
        lastUnlockedWebsite = null
        saveWebsitePassesMap(emptyMap())
    }

    private fun savePassesMap(map: Map<String, AppUnlockPass>) {
        cachedPasses = map
        val obj = JSONObject()
        for ((k, v) in map) {
            val passObj = JSONObject().apply {
                put("remainingUsageMs", v.remainingUsageMs)
                put("grantedAtMs", v.grantedAtMs)
            }
            obj.put(k, passObj)
        }
        prefs.edit().putString(KEY_UNLOCK_EXPIRATIONS_JSON, obj.toString()).commit()
    }

    @Synchronized
    fun reloadWebsitePassesFromDisk(): Map<String, AppUnlockPass> {
        cachedWebsitePasses = null
        return getWebsitePassesMap()
    }

    private fun getWebsitePassesMap(): Map<String, AppUnlockPass> {
        cachedWebsitePasses?.let { return it }
        return synchronized(this) {
            cachedWebsitePasses?.let { return it }
            val raw = prefs.getString(KEY_WEBSITE_UNLOCK_EXPIRATIONS_JSON, null)
            val map = if (raw.isNullOrBlank()) {
                emptyMap()
            } else {
                try {
                    val obj = JSONObject(raw)
                    val parsed = HashMap<String, AppUnlockPass>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val passObj = obj.optJSONObject(k)
                        if (passObj != null) {
                            val remaining = passObj.optLong("remainingUsageMs", 0L)
                            val grantedAt = passObj.optLong("grantedAtMs", 0L)
                            parsed[k] = AppUnlockPass(remainingUsageMs = remaining, grantedAtMs = grantedAt)
                        }
                    }
                    parsed
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            cachedWebsitePasses = map
            map
        }
    }

    private fun saveWebsitePassesMap(map: Map<String, AppUnlockPass>) {
        cachedWebsitePasses = map
        val obj = JSONObject()
        for ((k, v) in map) {
            val passObj = JSONObject().apply {
                put("remainingUsageMs", v.remainingUsageMs)
                put("grantedAtMs", v.grantedAtMs)
            }
            obj.put(k, passObj)
        }
        prefs.edit().putString(KEY_WEBSITE_UNLOCK_EXPIRATIONS_JSON, obj.toString()).commit()
    }

    @Synchronized
    fun isWebsiteCurrentlyUnlocked(
        domain: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        if (cleaned.isEmpty()) return false
        if (cleaned == lastUnlockedWebsite && (nowMs - lastWebsiteUnlockGrantedAtMs) in 0L..UNLOCK_GRACE_WINDOW_MS) {
            return true
        }
        val passes = getWebsitePassesMap()
        val pass = passes[cleaned] ?: return false

        if (nowMs >= pass.absoluteExpiryMs) {
            val updated = passes.toMutableMap()
            updated.remove(cleaned)
            saveWebsitePassesMap(updated)
            return false
        }

        val wallClockExpiryMs = pass.grantedAtMs + pass.remainingUsageMs
        return if (nowMs >= wallClockExpiryMs) {
            val updated = passes.toMutableMap()
            updated.remove(cleaned)
            saveWebsitePassesMap(updated)
            false
        } else {
            true
        }
    }

    @Synchronized
    fun getRemainingWebsiteUnlockMs(
        domain: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        val pass = getWebsitePassesMap()[cleaned] ?: return 0L
        if (nowMs >= pass.absoluteExpiryMs) return 0L

        val wallClockExpiryMs = pass.grantedAtMs + pass.remainingUsageMs
        val remainingMs = (wallClockExpiryMs - nowMs).coerceAtLeast(0L)
        return remainingMs.coerceAtLeast(0L)
    }

    @Synchronized
    fun getRemainingWebsiteUnlockSeconds(
        domain: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val remainingMs = getRemainingWebsiteUnlockMs(domain, nowMs)
        return if (remainingMs <= 0L) 0L else (remainingMs + 999L) / 1000L
    }

    @Synchronized
    fun grantWebsiteUnlockPass(
        domain: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleaned = CustomFilterManager.normalizeDomain(domain)
        if (isProtectedWebsite(cleaned)) return
        val durationMs = getPassDurationMinutes().toLong() * MILLIS_PER_MINUTE
        val updated = getWebsitePassesMap()
            .filterValues { pass ->
                val expiry = pass.grantedAtMs + pass.remainingUsageMs
                nowMs < expiry && nowMs < pass.absoluteExpiryMs
            }
            .toMutableMap()
        updated[cleaned] = AppUnlockPass(remainingUsageMs = durationMs, grantedAtMs = nowMs)
        saveWebsitePassesMap(updated)
        lastWebsiteUnlockGrantedAtMs = nowMs
        lastUnlockedWebsite = cleaned
    }

    // --- Reading Plan Position & Telemetry ---

    private fun loadBookProgressMap(): Map<Int, Pair<Int, Int>> {
        cachedBookProgress?.let { return it }
        return synchronized(this) {
            cachedBookProgress?.let { return it }
            val raw = prefs.getString(KEY_BOOK_PROGRESS_JSON, null)
            val map = BookProgressSerializer.parse(raw)
            cachedBookProgress = map
            map
        }
    }

    fun getBookProgress(bookIndex: Int): Pair<Int, Int> {
        val progress = loadBookProgressMap()[bookIndex]
        if (progress != null) return progress
        if (bookIndex == getCurrentBookIndex()) {
            return Pair(getCurrentChapterIndex(), getCurrentVerseOffset())
        }
        return Pair(0, 0)
    }

    @Synchronized
    fun switchToBook(bookIndex: Int) {
        val (savedChapter, savedVerse) = getBookProgress(bookIndex)
        setReadingPosition(bookIndex, savedChapter, savedVerse)
    }

    fun getCurrentBookIndex(): Int = prefs.getInt(KEY_BOOK_INDEX, DEFAULT_BOOK_INDEX).coerceAtLeast(0)

    fun getCurrentChapterIndex(): Int = prefs.getInt(KEY_CHAPTER_INDEX, 0).coerceAtLeast(0)

    fun getCurrentVerseOffset(): Int = prefs.getInt(KEY_VERSE_OFFSET, 0).coerceAtLeast(0)

    @Synchronized
    fun setReadingPosition(bookIndex: Int, chapterIndex: Int, verseOffset: Int = 0) {
        val safeBook = bookIndex.coerceAtLeast(0)
        val safeChap = chapterIndex.coerceAtLeast(0)
        val safeVerse = verseOffset.coerceAtLeast(0)

        val updated = loadBookProgressMap().toMutableMap()
        updated[safeBook] = Pair(safeChap, safeVerse)
        cachedBookProgress = updated
        prefs.edit()
            .putString(KEY_BOOK_PROGRESS_JSON, BookProgressSerializer.serialize(updated))
            .putInt(KEY_BOOK_INDEX, safeBook)
            .putInt(KEY_CHAPTER_INDEX, safeChap)
            .putInt(KEY_VERSE_OFFSET, safeVerse)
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
        val curChap = getCurrentChapterIndex()
        val curVerse = getCurrentVerseOffset()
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

        val updated = loadBookProgressMap().toMutableMap()
        updated[nextBook] = Pair(nextChap, finalVerse)
        cachedBookProgress = updated

        val todayBucket = nowMs / MILLIS_PER_DAY
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        val prevToday = if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_PASSAGES, 0) else 0
        val total = prefs.getInt(KEY_TOTAL_PASSAGES, 0) + 1

        prefs.edit()
            .putString(KEY_BOOK_PROGRESS_JSON, BookProgressSerializer.serialize(updated))
            .putInt(KEY_BOOK_INDEX, nextBook)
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
