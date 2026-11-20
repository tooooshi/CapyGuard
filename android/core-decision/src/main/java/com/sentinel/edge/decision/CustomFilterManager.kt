package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import com.sentinel.edge.common.EncryptedPrefsStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * CustomFilterManager
 *
 * Manages user-defined custom blocked domains/keywords, whitelisted safe domains,
 * Zen Guard Toggles (Incognito Guard, No-ADB Settings Self-Defense, Night Owl Zen Mode),
 * and Zen Streak & interception telemetry on-device via SharedPreferences.
 */
class CustomFilterManager(
    context: Context,
    prefsOverride: SharedPreferences? = null
) {

    companion object {
        private const val PREFS_NAME = "capyguard_custom_filters"
        private const val ENCRYPTED_PREFS_NAME = "capyguard_custom_filters_enc"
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
        private const val KEY_TARGETED_ELEMENT_COVER = "guard_targeted_element_cover"
        private const val KEY_NIGHT_START_HOUR = "guard_night_start_hour"
        private const val KEY_NIGHT_END_HOUR = "guard_night_end_hour"

        // Community Blocklist Subscriptions
        private const val KEY_COMMUNITY_PRESET_ID = "community_blocklist_preset_id"
        private const val KEY_COMMUNITY_CUSTOM_URL = "community_blocklist_custom_url"
        private const val KEY_COMMUNITY_AUTO_REFRESH = "community_blocklist_auto_refresh"
        private const val KEY_COMMUNITY_LAST_UPDATED_MS = "community_blocklist_last_updated_ms"
        private const val KEY_COMMUNITY_DOMAIN_COUNT = "community_blocklist_domain_count"

        // P2.1 Encrypted Upstream DNS & VPN Coexistence
        private const val KEY_UPSTREAM_DNS_PROVIDER = "dns_upstream_provider"
        private const val KEY_UPSTREAM_DNS_TRANSPORT = "dns_upstream_transport"
        private const val KEY_NEXTDNS_PROFILE_ID = "dns_nextdns_profile_id"
        private const val KEY_DNS_UDP_FALLBACK = "dns_udp_fallback_enabled"
        private const val KEY_VPN_COEXISTENCE_MODE = "vpn_coexistence_mode"

        const val POLICY_SCHEMA_V1 = "capyguard-policy-v1"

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

        private fun normalizeWhitelistDomain(domain: String): String {
            return domain.trim().lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .trimEnd('/')
        }

        fun serializePolicyJson(
            snapshot: CapyGuardPolicySnapshot,
            exportedAtMs: Long = snapshot.exportedAtMs
        ): String {
            val blocked = snapshot.customBlockedTerms
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()
            val whitelisted = snapshot.whitelistedDomains
                .map { normalizeWhitelistDomain(it) }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()

            val guardsJson = JSONObject().apply {
                put("incognitoGuard", snapshot.incognitoGuard)
                put("settingsSelfDefense", snapshot.settingsSelfDefense)
                put("nightOwlMode", snapshot.nightOwlMode)
                put("socialFeedShield", snapshot.socialFeedShield)
                put("targetedElementCover", snapshot.targetedElementCover)
                put("nightStartHour", snapshot.nightStartHour)
                put("nightEndHour", snapshot.nightEndHour)
            }

            return JSONObject().apply {
                put("schema", POLICY_SCHEMA_V1)
                put("exportedAtMs", exportedAtMs)
                put("customBlockedTerms", JSONArray(blocked))
                put("whitelistedDomains", JSONArray(whitelisted))
                put("guards", guardsJson)
            }.toString(2)
        }

        fun parsePolicyJson(json: String): CapyGuardPolicySnapshot? {
            val obj = try {
                JSONObject(json)
            } catch (_: Exception) {
                return null
            }

            if (obj.optString("schema", "") != POLICY_SCHEMA_V1) {
                return null
            }

            val exportedAtMs = obj.optLong("exportedAtMs", 0L)

            val blockedList = mutableListOf<String>()
            if (obj.has("customBlockedTerms")) {
                val arr = obj.optJSONArray("customBlockedTerms") ?: return null
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    if (item !is String) return null
                    val cleaned = item.trim().lowercase()
                    if (cleaned.isNotEmpty()) blockedList.add(cleaned)
                }
            }

            val whitelistList = mutableListOf<String>()
            if (obj.has("whitelistedDomains")) {
                val arr = obj.optJSONArray("whitelistedDomains") ?: return null
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    if (item !is String) return null
                    val cleaned = normalizeWhitelistDomain(item)
                    if (cleaned.isNotEmpty()) whitelistList.add(cleaned)
                }
            }

            val guards = obj.optJSONObject("guards") ?: JSONObject()
            val nightStartHour = guards.optInt("nightStartHour", 23)
            val nightEndHour = guards.optInt("nightEndHour", 6)
            if (nightStartHour !in 0..23 || nightEndHour !in 0..23) {
                return null
            }

            return CapyGuardPolicySnapshot(
                schema = POLICY_SCHEMA_V1,
                exportedAtMs = exportedAtMs,
                customBlockedTerms = blockedList.distinct().sorted(),
                whitelistedDomains = whitelistList.distinct().sorted(),
                incognitoGuard = guards.optBoolean("incognitoGuard", true),
                settingsSelfDefense = guards.optBoolean("settingsSelfDefense", true),
                nightOwlMode = guards.optBoolean("nightOwlMode", true),
                socialFeedShield = guards.optBoolean("socialFeedShield", true),
                targetedElementCover = guards.optBoolean("targetedElementCover", true),
                nightStartHour = nightStartHour,
                nightEndHour = nightEndHour
            )
        }
    }

    private val prefs: SharedPreferences = prefsOverride
        ?: EncryptedPrefsStore.openEncryptedPrefs(
            context = context.applicationContext,
            legacyPrefsName = PREFS_NAME,
            encryptedPrefsName = ENCRYPTED_PREFS_NAME
        )

    private val communityStore = CommunityBlocklistStore(context.applicationContext)

    @Volatile
    private var cachedBlockedTerms: List<String>? = null

    @Volatile
    private var cachedWhitelistedDomains: List<String>? = null

    @Volatile
    private var cachedCommunityDomains: Set<String>? = null

    @Volatile
    private var cachedNightWatchActive: Boolean = false

    @Volatile
    private var lastNightWatchCheckMs: Long = 0L

    @Volatile
    private var cachedResolvedUpstreamDns: ResolvedUpstreamDns? = null

    @Volatile
    private var cachedVpnCoexistenceMode: Boolean? = null

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_CUSTOM_BLOCKED -> cachedBlockedTerms = null
            KEY_WHITELISTED -> cachedWhitelistedDomains = null
            KEY_COMMUNITY_LAST_UPDATED_MS -> cachedCommunityDomains = null
            KEY_NIGHT_OWL_MODE, KEY_NIGHT_START_HOUR, KEY_NIGHT_END_HOUR -> lastNightWatchCheckMs = 0L
            KEY_UPSTREAM_DNS_PROVIDER,
            KEY_UPSTREAM_DNS_TRANSPORT,
            KEY_NEXTDNS_PROFILE_ID,
            KEY_DNS_UDP_FALLBACK -> cachedResolvedUpstreamDns = null
            KEY_VPN_COEXISTENCE_MODE -> cachedVpnCoexistenceMode = null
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
                .putBoolean(KEY_TARGETED_ELEMENT_COVER, true)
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

    fun isTargetedElementCoverEnabled(): Boolean = prefs.getBoolean(KEY_TARGETED_ELEMENT_COVER, true)

    @Synchronized
    fun setTargetedElementCoverEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TARGETED_ELEMENT_COVER, enabled).apply()
    }

    fun getNightStartHour(): Int = prefs.getInt(KEY_NIGHT_START_HOUR, 23)

    fun getNightEndHour(): Int = prefs.getInt(KEY_NIGHT_END_HOUR, 6)

    // --- P2.1 Encrypted Upstream DNS & VPN Coexistence ---

    fun getUpstreamDnsProvider(): UpstreamDnsProvider =
        UpstreamDnsProvider.fromId(prefs.getString(KEY_UPSTREAM_DNS_PROVIDER, UpstreamDnsProvider.CLOUDFLARE_FAMILY.id))

    @Synchronized
    fun setUpstreamDnsProvider(provider: UpstreamDnsProvider) {
        cachedResolvedUpstreamDns = null
        prefs.edit().putString(KEY_UPSTREAM_DNS_PROVIDER, provider.id).apply()
    }

    fun getUpstreamDnsTransport(): UpstreamDnsTransport =
        UpstreamDnsTransport.fromId(prefs.getString(KEY_UPSTREAM_DNS_TRANSPORT, UpstreamDnsTransport.DOH.id))

    @Synchronized
    fun setUpstreamDnsTransport(transport: UpstreamDnsTransport) {
        cachedResolvedUpstreamDns = null
        prefs.edit().putString(KEY_UPSTREAM_DNS_TRANSPORT, transport.id).apply()
    }

    fun getNextDnsProfileId(): String =
        prefs.getString(KEY_NEXTDNS_PROFILE_ID, "") ?: ""

    @Synchronized
    fun setNextDnsProfileId(rawId: String) {
        val sanitized = UpstreamDnsResolver.sanitizeNextDnsProfileId(rawId) ?: ""
        cachedResolvedUpstreamDns = null
        prefs.edit().putString(KEY_NEXTDNS_PROFILE_ID, sanitized).apply()
    }

    fun isDnsUdpFallbackEnabled(): Boolean = prefs.getBoolean(KEY_DNS_UDP_FALLBACK, true)

    @Synchronized
    fun setDnsUdpFallbackEnabled(enabled: Boolean) {
        cachedResolvedUpstreamDns = null
        prefs.edit().putBoolean(KEY_DNS_UDP_FALLBACK, enabled).apply()
    }

    fun isVpnCoexistenceModeEnabled(): Boolean {
        cachedVpnCoexistenceMode?.let { return it }
        val enabled = prefs.getBoolean(KEY_VPN_COEXISTENCE_MODE, false)
        cachedVpnCoexistenceMode = enabled
        return enabled
    }

    @Synchronized
    fun setVpnCoexistenceModeEnabled(enabled: Boolean) {
        cachedVpnCoexistenceMode = enabled
        prefs.edit().putBoolean(KEY_VPN_COEXISTENCE_MODE, enabled).apply()
    }

    fun getResolvedUpstreamDns(): ResolvedUpstreamDns {
        cachedResolvedUpstreamDns?.let { return it }
        val resolved = UpstreamDnsResolver.resolveEffectiveEndpoint(
            provider = getUpstreamDnsProvider(),
            transport = getUpstreamDnsTransport(),
            nextDnsProfileId = getNextDnsProfileId(),
            allowUdpFallback = isDnsUdpFallbackEnabled()
        )
        cachedResolvedUpstreamDns = resolved
        return resolved
    }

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

    @Synchronized
    fun exportPolicyJson(nowMs: Long = System.currentTimeMillis()): String {
        val snapshot = CapyGuardPolicySnapshot(
            schema = POLICY_SCHEMA_V1,
            exportedAtMs = nowMs,
            customBlockedTerms = getCustomBlockedTerms(),
            whitelistedDomains = getWhitelistedDomains(),
            incognitoGuard = isIncognitoGuardEnabled(),
            settingsSelfDefense = isSettingsSelfDefenseEnabled(),
            nightOwlMode = isNightOwlModeEnabled(),
            socialFeedShield = isSocialFeedShieldEnabled(),
            targetedElementCover = isTargetedElementCoverEnabled(),
            nightStartHour = getNightStartHour(),
            nightEndHour = getNightEndHour()
        )
        return serializePolicyJson(snapshot, nowMs)
    }

    @Synchronized
    fun importPolicyJson(json: String): Boolean {
        val snapshot = parsePolicyJson(json) ?: return false
        cachedBlockedTerms = null
        cachedWhitelistedDomains = null
        lastNightWatchCheckMs = 0L

        prefs.edit()
            .putStringSet(KEY_CUSTOM_BLOCKED, snapshot.customBlockedTerms.toSet())
            .putStringSet(KEY_WHITELISTED, snapshot.whitelistedDomains.toSet())
            .putBoolean(KEY_BLOCK_INCOGNITO, snapshot.incognitoGuard)
            .putBoolean(KEY_SETTINGS_SELF_DEFENSE, snapshot.settingsSelfDefense)
            .putBoolean(KEY_NIGHT_OWL_MODE, snapshot.nightOwlMode)
            .putBoolean(KEY_SOCIAL_FEED_SHIELD, snapshot.socialFeedShield)
            .putBoolean(KEY_TARGETED_ELEMENT_COVER, snapshot.targetedElementCover)
            .putInt(KEY_NIGHT_START_HOUR, snapshot.nightStartHour)
            .putInt(KEY_NIGHT_END_HOUR, snapshot.nightEndHour)
            .apply()
        return true
    }

    // --- Community Blocklist Subscriptions ---

    fun getCommunityPreset(): CommunityBlocklistPreset =
        CommunityBlocklistPreset.fromId(prefs.getString(KEY_COMMUNITY_PRESET_ID, CommunityBlocklistPreset.NONE.id))

    @Synchronized
    fun setCommunityPreset(preset: CommunityBlocklistPreset) {
        prefs.edit().putString(KEY_COMMUNITY_PRESET_ID, preset.id).apply()
        if (preset == CommunityBlocklistPreset.NONE) {
            clearCommunityBlocklist()
        }
    }

    fun getCommunityCustomUrl(): String =
        prefs.getString(KEY_COMMUNITY_CUSTOM_URL, "") ?: ""

    @Synchronized
    fun setCommunityCustomUrl(url: String) {
        prefs.edit().putString(KEY_COMMUNITY_CUSTOM_URL, url.trim()).apply()
    }

    fun isCommunityAutoRefreshEnabled(): Boolean =
        prefs.getBoolean(KEY_COMMUNITY_AUTO_REFRESH, false)

    @Synchronized
    fun setCommunityAutoRefreshEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COMMUNITY_AUTO_REFRESH, enabled).apply()
    }

    fun getCommunityLastUpdatedMs(): Long =
        prefs.getLong(KEY_COMMUNITY_LAST_UPDATED_MS, 0L)

    fun getCommunityDomainCount(): Int =
        prefs.getInt(KEY_COMMUNITY_DOMAIN_COUNT, 0)

    fun getActiveCommunityUrl(): String? {
        val preset = getCommunityPreset()
        return when (preset) {
            CommunityBlocklistPreset.NONE -> null
            CommunityBlocklistPreset.CUSTOM -> getCommunityCustomUrl().takeIf { it.startsWith("https://", ignoreCase = true) }
            else -> preset.url
        }
    }

    fun isDomainInCommunityBlocklist(domain: String): Boolean {
        val set = cachedCommunityDomains ?: synchronized(this) {
            cachedCommunityDomains ?: communityStore.loadFromDisk().also { cachedCommunityDomains = it }
        }
        return CommunityBlocklistParser.isDomainBlocked(domain, set)
    }

    suspend fun refreshCommunityBlocklist(): Result<Int> {
        val url = getActiveCommunityUrl()
            ?: return Result.failure(IllegalStateException("No active HTTPS community blocklist configured"))
        val result = communityStore.downloadAndSave(url)
        result.onSuccess { count ->
            synchronized(this) {
                cachedCommunityDomains = null
            }
            prefs.edit()
                .putInt(KEY_COMMUNITY_DOMAIN_COUNT, count)
                .putLong(KEY_COMMUNITY_LAST_UPDATED_MS, System.currentTimeMillis())
                .apply()
        }
        return result
    }

    @Synchronized
    fun clearCommunityBlocklist() {
        communityStore.clear()
        cachedCommunityDomains = emptySet()
        prefs.edit()
            .putInt(KEY_COMMUNITY_DOMAIN_COUNT, 0)
            .putLong(KEY_COMMUNITY_LAST_UPDATED_MS, System.currentTimeMillis())
            .apply()
    }
}

data class ZenStats(
    val streakDays: Int,
    val todayInterceptions: Int,
    val totalInterceptions: Int
)

data class CapyGuardPolicySnapshot(
    val schema: String = CustomFilterManager.POLICY_SCHEMA_V1,
    val exportedAtMs: Long = 0L,
    val customBlockedTerms: List<String> = emptyList(),
    val whitelistedDomains: List<String> = emptyList(),
    val incognitoGuard: Boolean = true,
    val settingsSelfDefense: Boolean = true,
    val nightOwlMode: Boolean = true,
    val socialFeedShield: Boolean = true,
    val targetedElementCover: Boolean = true,
    val nightStartHour: Int = 23,
    val nightEndHour: Int = 6
)
