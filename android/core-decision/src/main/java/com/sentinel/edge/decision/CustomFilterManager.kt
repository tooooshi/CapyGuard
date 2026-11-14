package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/**
 * CustomFilterManager
 *
 * Manages user-defined custom blocked domains/keywords, whitelisted safe domains,
 * Zen Guard Toggles (Incognito Guard, No-ADB Settings Self-Defense, Night Owl Zen Mode),
 * and Zen Streak & interception telemetry on-device via SharedPreferences.
 */
class CustomFilterManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "capyguard_custom_filters"
        private const val KEY_CUSTOM_BLOCKED = "custom_blocked_terms"
        private const val KEY_WHITELISTED = "whitelisted_domains"
        private const val KEY_INSTALL_TIMESTAMP = "install_timestamp_ms"
        private const val KEY_TOTAL_INTERCEPTIONS = "total_interceptions_count"
        private const val KEY_TODAY_INTERCEPTIONS = "today_interceptions_count"
        private const val KEY_LAST_DAY_BUCKET = "last_day_bucket"
        private const val KEY_STREAK_RESET_TIMESTAMP = "streak_reset_timestamp_ms"

        // Ingenious Guard Toggles
        private const val KEY_BLOCK_INCOGNITO = "guard_block_incognito"
        private const val KEY_SETTINGS_SELF_DEFENSE = "guard_settings_self_defense"
        private const val KEY_NIGHT_OWL_MODE = "guard_night_owl_mode"
        private const val KEY_SOCIAL_FEED_SHIELD = "guard_social_feed_shield"
        private const val KEY_NIGHT_START_HOUR = "guard_night_start_hour"
        private const val KEY_NIGHT_END_HOUR = "guard_night_end_hour"

        /**
         * Pure helper for checking whether an hour (0..23) falls inside a [startHour, endHour) window,
         * handling midnight wrap-around (e.g. 23:00 -> 06:00).
         */
        fun isHourInNightWindow(hour: Int, startHour: Int = 23, endHour: Int = 6): Boolean {
            return if (startHour > endHour) {
                hour >= startHour || hour < endHour
            } else {
                hour in startHour until endHour
            }
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedBlockedTerms: List<String>? = null

    @Volatile
    private var cachedWhitelistedDomains: List<String>? = null

    @Volatile
    private var cachedNightWatchActive: Boolean = false

    @Volatile
    private var lastNightWatchCheckMs: Long = 0L

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_CUSTOM_BLOCKED -> cachedBlockedTerms = null
            KEY_WHITELISTED -> cachedWhitelistedDomains = null
            KEY_NIGHT_OWL_MODE, KEY_NIGHT_START_HOUR, KEY_NIGHT_END_HOUR -> lastNightWatchCheckMs = 0L
        }
    }

    init {
        if (!prefs.contains(KEY_INSTALL_TIMESTAMP)) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_INSTALL_TIMESTAMP, now)
                .putLong(KEY_STREAK_RESET_TIMESTAMP, now)
                .putBoolean(KEY_BLOCK_INCOGNITO, true)
                .putBoolean(KEY_SETTINGS_SELF_DEFENSE, true)
                .putBoolean(KEY_NIGHT_OWL_MODE, true)
                .putBoolean(KEY_SOCIAL_FEED_SHIELD, true)
                .putInt(KEY_NIGHT_START_HOUR, 23) // 11:00 PM
                .putInt(KEY_NIGHT_END_HOUR, 6)    // 6:00 AM
                .apply()
        }
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    // --- Ingenious Guard Settings ---

    fun isIncognitoGuardEnabled(): Boolean = prefs.getBoolean(KEY_BLOCK_INCOGNITO, true)

    @Synchronized
    fun setIncognitoGuardEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_INCOGNITO, enabled).apply()
    }

    fun isSettingsSelfDefenseEnabled(): Boolean = prefs.getBoolean(KEY_SETTINGS_SELF_DEFENSE, true)

    @Synchronized
    fun setSettingsSelfDefenseEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SETTINGS_SELF_DEFENSE, enabled).apply()
    }

    fun isNightOwlModeEnabled(): Boolean = prefs.getBoolean(KEY_NIGHT_OWL_MODE, true)

    @Synchronized
    fun setNightOwlModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NIGHT_OWL_MODE, enabled).apply()
        lastNightWatchCheckMs = 0L
    }

    fun isSocialFeedShieldEnabled(): Boolean = prefs.getBoolean(KEY_SOCIAL_FEED_SHIELD, true)

    @Synchronized
    fun setSocialFeedShieldEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOCIAL_FEED_SHIELD, enabled).apply()
    }

    fun getNightStartHour(): Int = prefs.getInt(KEY_NIGHT_START_HOUR, 23)

    fun getNightEndHour(): Int = prefs.getInt(KEY_NIGHT_END_HOUR, 6)

    /**
     * Checks if Night Owl Zen Mode is both enabled and currently within the active late-night window
     * (default 11:00 PM to 6:00 AM local time). Cached for 60s to avoid Calendar allocations on hot path.
     */
    fun isNightWatchCurrentlyActive(): Boolean {
        if (!isNightOwlModeEnabled()) return false
        val now = System.currentTimeMillis()
        if (now - lastNightWatchCheckMs < 60_000L) {
            return cachedNightWatchActive
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val active = isHourInNightWindow(hour, getNightStartHour(), getNightEndHour())
        cachedNightWatchActive = active
        lastNightWatchCheckMs = now
        return active
    }

    // --- Custom Blocklist & Whitelist ---

    fun getCustomBlockedTerms(): List<String> {
        cachedBlockedTerms?.let { return it }
        synchronized(this) {
            cachedBlockedTerms?.let { return it }
            val raw = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet()) ?: emptySet()
            val list = raw.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.sorted()
            cachedBlockedTerms = list
            return list
        }
    }

    @Synchronized
    fun addCustomBlockedTerm(term: String) {
        val cleaned = term.trim().lowercase()
        if (cleaned.isEmpty()) return
        val current = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(cleaned)
        cachedBlockedTerms = null
        prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, current).apply()
    }

    @Synchronized
    fun removeCustomBlockedTerm(term: String) {
        val cleaned = term.trim().lowercase()
        val current = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toMutableSet() ?: return
        current.remove(cleaned)
        cachedBlockedTerms = null
        prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, current).apply()
    }

    fun getWhitelistedDomains(): List<String> {
        cachedWhitelistedDomains?.let { return it }
        synchronized(this) {
            cachedWhitelistedDomains?.let { return it }
            val defaultWhitelist = setOf("wikipedia.org", "github.com", "google.com")
            val raw = prefs.getStringSet(KEY_WHITELISTED, defaultWhitelist) ?: defaultWhitelist
            val list = raw.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.sorted()
            cachedWhitelistedDomains = list
            return list
        }
    }

    @Synchronized
    fun addWhitelistedDomain(domain: String) {
        val cleaned = domain.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .trimEnd('/')
        if (cleaned.isEmpty()) return
        val current = getWhitelistedDomains().toMutableSet()
        current.add(cleaned)
        cachedWhitelistedDomains = null
        prefs.edit().putStringSet(KEY_WHITELISTED, current).apply()
    }

    @Synchronized
    fun removeWhitelistedDomain(domain: String) {
        val cleaned = domain.trim().lowercase()
        val current = getWhitelistedDomains().toMutableSet()
        current.remove(cleaned)
        cachedWhitelistedDomains = null
        prefs.edit().putStringSet(KEY_WHITELISTED, current).apply()
    }

    @Synchronized
    fun recordInterception() {
        val todayBucket = System.currentTimeMillis() / (1000L * 60 * 60 * 24)
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        val prevToday = if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_INTERCEPTIONS, 0) else 0
        val total = prefs.getInt(KEY_TOTAL_INTERCEPTIONS, 0) + 1

        prefs.edit()
            .putLong(KEY_LAST_DAY_BUCKET, todayBucket)
            .putInt(KEY_TODAY_INTERCEPTIONS, prevToday + 1)
            .putInt(KEY_TOTAL_INTERCEPTIONS, total)
            .apply()
    }

    @Synchronized
    fun getZenStats(): ZenStats {
        val now = System.currentTimeMillis()
        val startMs = prefs.getLong(KEY_STREAK_RESET_TIMESTAMP, now)
        val elapsedDays = ((now - startMs) / (1000L * 60 * 60 * 24)).toInt().coerceAtLeast(1)

        val todayBucket = now / (1000L * 60 * 60 * 24)
        val lastBucket = prefs.getLong(KEY_LAST_DAY_BUCKET, todayBucket)
        val todayCount = if (todayBucket == lastBucket) prefs.getInt(KEY_TODAY_INTERCEPTIONS, 0) else 0
        val totalCount = prefs.getInt(KEY_TOTAL_INTERCEPTIONS, 0)

        return ZenStats(
            streakDays = elapsedDays,
            todayInterceptions = todayCount,
            totalInterceptions = totalCount
        )
    }

    @Synchronized
    fun resetStreak() {
        prefs.edit().putLong(KEY_STREAK_RESET_TIMESTAMP, System.currentTimeMillis()).apply()
    }
}

data class ZenStats(
    val streakDays: Int,
    val todayInterceptions: Int,
    val totalInterceptions: Int
)
