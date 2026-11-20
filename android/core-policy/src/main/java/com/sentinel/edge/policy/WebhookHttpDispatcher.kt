package com.sentinel.edge.policy

import android.util.Log
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class WebhookDispatchResult(
    val success: Boolean,
    val statusCode: Int? = null,
    val error: String? = null
)

object WebhookHttpDispatcher {
    private const val TAG = "WebhookHttpDispatcher"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000

    fun isValidWebhookUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            scheme == "https" && !host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun extractHostOnly(url: String): String {
        return try {
            URI(url.trim()).host ?: "unknown-host"
        } catch (_: Exception) {
            "unknown-host"
        }
    }

    fun post(url: String, request: FormattedWebhookRequest): WebhookDispatchResult =
        post(url, request) { it.openConnection() as HttpURLConnection }

    internal fun post(
        url: String,
        request: FormattedWebhookRequest,
        connectionFactory: (URL) -> HttpURLConnection
    ): WebhookDispatchResult {
        if (!isValidWebhookUrl(url)) {
            return WebhookDispatchResult(
                success = false,
                error = "Invalid webhook URL (HTTPS required)"
            )
        }

        val host = extractHostOnly(url)
        var connection: HttpURLConnection? = null
        return try {
            connection = connectionFactory(URL(url.trim())).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", request.contentType)
                setRequestProperty("User-Agent", "CapyGuard/1.0")
                request.headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            val payloadBytes = request.body.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(payloadBytes.size)
            connection.outputStream.use { out ->
                out.write(payloadBytes)
                out.flush()
            }

            val code = connection.responseCode
            val ok = code in 200..299
            Log.i(TAG, "Webhook POST to $host completed with HTTP $code")
            WebhookDispatchResult(
                success = ok,
                statusCode = code,
                error = if (ok) null else "HTTP $code"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Webhook POST to $host failed: ${e.javaClass.simpleName}")
            WebhookDispatchResult(
                success = false,
                error = e.message ?: e.javaClass.simpleName
            )
        } finally {
            connection?.disconnect()
        }
    }
}
