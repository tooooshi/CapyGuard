package com.sentinel.edge.policy

import android.content.Context
import android.content.SharedPreferences
import com.sentinel.edge.common.EncryptedPrefsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PartnerWebhookManager(
    context: Context,
    prefsOverride: SharedPreferences? = null
) {

    companion object {
        private const val PREFS_NAME = "sentinel_webhook_prefs"
        private const val ENCRYPTED_PREFS_NAME = "sentinel_webhook_prefs_enc"
        private const val KEY_ENABLED = "webhook_enabled"
        private const val KEY_URL = "webhook_url"
        private const val KEY_FORMAT = "webhook_format"
        private const val KEY_LAST_TAMPER_ALERT_MS = "last_tamper_alert_ms"
        private const val KEY_LAST_HEARTBEAT_MS = "last_heartbeat_ms"
        private const val KEY_LAST_DISPATCH_STATUS = "last_dispatch_status"
        const val TAMPER_COOLDOWN_MS = 60_000L
    }

    private val prefs: SharedPreferences = prefsOverride
        ?: EncryptedPrefsStore.openEncryptedPrefs(
            context = context.applicationContext,
            legacyPrefsName = PREFS_NAME,
            encryptedPrefsName = ENCRYPTED_PREFS_NAME
        )

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun getWebhookUrl(): String = prefs.getString(KEY_URL, "") ?: ""

    fun getConfiguredFormat(): WebhookFormat {
        val raw = prefs.getString(KEY_FORMAT, WebhookFormat.AUTO.name) ?: WebhookFormat.AUTO.name
        return try {
            WebhookFormat.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            WebhookFormat.AUTO
        }
    }

    fun isEnabledAndConfigured(): Boolean =
        isEnabled() && WebhookHttpDispatcher.isValidWebhookUrl(getWebhookUrl())

    fun getLastDispatchStatus(): String =
        prefs.getString(KEY_LAST_DISPATCH_STATUS, "Never sent") ?: "Never sent"

    fun getLastHeartbeatMs(): Long = prefs.getLong(KEY_LAST_HEARTBEAT_MS, 0L)

    @Synchronized
    fun saveConfig(
        enabled: Boolean,
        url: String,
        format: WebhookFormat = WebhookFormat.AUTO
    ) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_URL, url.trim())
            .putString(KEY_FORMAT, format.name)
            .apply()
    }

    suspend fun dispatchEvent(
        event: WebhookAlertEvent,
        force: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): WebhookDispatchResult {
        val url = getWebhookUrl()
        if (!force && !isEnabled()) {
            return WebhookDispatchResult(success = false, error = "Webhook alerts disabled")
        }
        if (!WebhookHttpDispatcher.isValidWebhookUrl(url)) {
            return WebhookDispatchResult(success = false, error = "Invalid webhook URL (HTTPS required)")
        }

        if (event == WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT && !force) {
            val lastTamper = prefs.getLong(KEY_LAST_TAMPER_ALERT_MS, 0L)
            if (nowMs - lastTamper < TAMPER_COOLDOWN_MS) {
                return WebhookDispatchResult(success = false, error = "Tamper alert cooldown active")
            }
            prefs.edit().putLong(KEY_LAST_TAMPER_ALERT_MS, nowMs).apply()
        }

        val request = WebhookPayloadFormatter.format(
            event = event,
            url = url,
            configuredFormat = getConfiguredFormat()
        )
        val result = withContext(Dispatchers.IO) {
            WebhookHttpDispatcher.post(url, request)
        }

        val statusSummary = if (result.success) {
            "${event.eventKey}: HTTP ${result.statusCode ?: 200}"
        } else {
            "${event.eventKey} failed: ${result.error ?: "unknown"}"
        }
        prefs.edit().apply {
            putString(KEY_LAST_DISPATCH_STATUS, statusSummary)
            if (result.success && event == WebhookAlertEvent.HEARTBEAT_OK) {
                putLong(KEY_LAST_HEARTBEAT_MS, nowMs)
            }
        }.apply()

        return result
    }
}
