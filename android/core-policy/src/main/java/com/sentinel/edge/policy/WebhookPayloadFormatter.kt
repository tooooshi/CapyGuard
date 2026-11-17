package com.sentinel.edge.policy

import java.net.URI
import java.time.Instant

enum class WebhookAlertEvent(
    val eventKey: String,
    val message: String,
    val ntfyPriority: String
) {
    SETTINGS_TAMPER_ATTEMPT(
        eventKey = "SETTINGS_TAMPER_ATTEMPT",
        message = "CapyGuard: Settings tamper attempt detected",
        ntfyPriority = "high"
    ),
    HEARTBEAT_OK(
        eventKey = "HEARTBEAT_OK",
        message = "CapyGuard: Daily Zen Heartbeat OK",
        ntfyPriority = "default"
    ),
    TEST_PING(
        eventKey = "TEST_PING",
        message = "CapyGuard: Partner webhook test ping OK",
        ntfyPriority = "default"
    )
}

enum class WebhookFormat {
    AUTO,
    NTFY,
    DISCORD,
    SLACK,
    GENERIC_JSON
}

data class FormattedWebhookRequest(
    val format: WebhookFormat,
    val contentType: String,
    val body: String,
    val headers: Map<String, String> = emptyMap()
)

object WebhookPayloadFormatter {

    fun detectFormat(url: String, configured: WebhookFormat = WebhookFormat.AUTO): WebhookFormat {
        if (configured != WebhookFormat.AUTO) return configured
        val lower = url.trim().lowercase()
        val host = try {
            URI(url.trim()).host?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when {
            host == "ntfy.sh" || host.endsWith(".ntfy.sh") -> WebhookFormat.NTFY
            lower.contains("discord.com/api/webhooks/") ||
                lower.contains("discordapp.com/api/webhooks/") -> WebhookFormat.DISCORD
            lower.contains("hooks.slack.com/") -> WebhookFormat.SLACK
            else -> WebhookFormat.GENERIC_JSON
        }
    }

    /**
     * Formats a strict metadata-only payload from a closed [WebhookAlertEvent] and UTC timestamp.
     * Never accepts free-form screen text, URLs, package names, or PII.
     */
    fun format(
        event: WebhookAlertEvent,
        url: String,
        configuredFormat: WebhookFormat = WebhookFormat.AUTO,
        timestampIso: String = Instant.now().toString()
    ): FormattedWebhookRequest {
        val resolvedFormat = detectFormat(url, configuredFormat)
        val summaryLine = "${event.message} ($timestampIso)"

        return when (resolvedFormat) {
            WebhookFormat.NTFY -> FormattedWebhookRequest(
                format = WebhookFormat.NTFY,
                contentType = "text/plain; charset=utf-8",
                body = summaryLine,
                headers = mapOf(
                    "Title" to "CapyGuard Alert",
                    "Priority" to event.ntfyPriority,
                    "Tags" to if (event == WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT) "warning,shield" else "shield"
                )
            )
            WebhookFormat.DISCORD -> FormattedWebhookRequest(
                format = WebhookFormat.DISCORD,
                contentType = "application/json; charset=utf-8",
                body = """{"content":"${escapeJson(summaryLine)}"}"""
            )
            WebhookFormat.SLACK -> FormattedWebhookRequest(
                format = WebhookFormat.SLACK,
                contentType = "application/json; charset=utf-8",
                body = """{"text":"${escapeJson(summaryLine)}"}"""
            )
            WebhookFormat.GENERIC_JSON, WebhookFormat.AUTO -> FormattedWebhookRequest(
                format = WebhookFormat.GENERIC_JSON,
                contentType = "application/json; charset=utf-8",
                body = """{"app":"CapyGuard","event":"${escapeJson(event.eventKey)}","message":"${escapeJson(event.message)}","timestamp":"${escapeJson(timestampIso)}"}"""
            )
        }
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
