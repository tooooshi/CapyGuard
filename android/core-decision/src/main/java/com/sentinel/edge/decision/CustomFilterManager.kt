package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences

/**
 * CustomFilterManager
 *
 * Manages user-defined custom blocked domains/keywords, whitelisted safe domains,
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
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        if (!prefs.contains(KEY_INSTALL_TIMESTAMP)) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_INSTALL_TIMESTAMP, now)
                .putLong(KEY_STREAK_RESET_TIMESTAMP, now)
                .apply()
        }
    }

    @Synchronized
    fun getCustomBlockedTerms(): List<String> {
        val raw = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet()) ?: emptySet()
        return raw.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.sorted()
    }

    @Synchronized
    fun addCustomBlockedTerm(term: String) {
        val cleaned = term.trim().lowercase()
        if (cleaned.isEmpty()) return
        val current = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(cleaned)
        prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, current).apply()
    }

    @Synchronized
    fun removeCustomBlockedTerm(term: String) {
        val cleaned = term.trim().lowercase()
        val current = prefs.getStringSet(KEY_CUSTOM_BLOCKED, emptySet())?.toMutableSet() ?: return
        current.remove(cleaned)
        prefs.edit().putStringSet(KEY_CUSTOM_BLOCKED, current).apply()
    }

    @Synchronized
    fun getWhitelistedDomains(): List<String> {
        val defaultWhitelist = setOf("wikipedia.org", "github.com", "google.com")
        val raw = prefs.getStringSet(KEY_WHITELISTED, defaultWhitelist) ?: defaultWhitelist
        return raw.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.sorted()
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
        prefs.edit().putStringSet(KEY_WHITELISTED, current).apply()
    }

    @Synchronized
    fun removeWhitelistedDomain(domain: String) {
        val cleaned = domain.trim().lowercase()
        val current = getWhitelistedDomains().toMutableSet()
        current.remove(cleaned)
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
