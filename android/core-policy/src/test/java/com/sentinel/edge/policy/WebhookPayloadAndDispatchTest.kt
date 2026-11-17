package com.sentinel.edge.policy

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

class WebhookPayloadAndDispatchTest {

    @Test
    fun detectFormatAutoDetectsKnownProviders() {
        assertEquals(
            WebhookFormat.NTFY,
            WebhookPayloadFormatter.detectFormat("https://ntfy.sh/capyguard-demo-topic")
        )
        assertEquals(
            WebhookFormat.DISCORD,
            WebhookPayloadFormatter.detectFormat("https://discord.com/api/webhooks/123/abc")
        )
        assertEquals(
            WebhookFormat.SLACK,
            WebhookPayloadFormatter.detectFormat("https://hooks.slack.com/services/T00/B00/XXX")
        )
        assertEquals(
            WebhookFormat.GENERIC_JSON,
            WebhookPayloadFormatter.detectFormat("https://example.org/capyguard-hook")
        )
    }

    @Test
    fun formattedPayloadsContainOnlyMetadataAndZeroPii() {
        val ts = "2026-11-17T16:30:00Z"
        val generic = WebhookPayloadFormatter.format(
            event = WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT,
            url = "https://example.org/hook",
            timestampIso = ts
        )
        val json = JSONObject(generic.body)
        assertEquals("CapyGuard", json.getString("app"))
        assertEquals("SETTINGS_TAMPER_ATTEMPT", json.getString("event"))
        assertEquals(WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT.message, json.getString("message"))
        assertEquals(ts, json.getString("timestamp"))
        assertEquals(4, json.length())

        val ntfy = WebhookPayloadFormatter.format(
            event = WebhookAlertEvent.HEARTBEAT_OK,
            url = "https://ntfy.sh/my-topic",
            timestampIso = ts
        )
        assertEquals("text/plain; charset=utf-8", ntfy.contentType)
        assertEquals("CapyGuard Alert", ntfy.headers["Title"])
        assertEquals("default", ntfy.headers["Priority"])
        assertTrue(ntfy.body.contains(WebhookAlertEvent.HEARTBEAT_OK.message))
        assertTrue(ntfy.body.contains(ts))
    }

    @Test
    fun dispatcherPostsToLocalHttpServer() {
        val capturedMethod = AtomicReference<String>()
        val capturedContentType = AtomicReference<String>()
        val capturedBody = AtomicReference<String>()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/webhook") { exchange ->
            capturedMethod.set(exchange.requestMethod)
            capturedContentType.set(exchange.requestHeaders.getFirst("Content-Type"))
            capturedBody.set(exchange.requestBody.bufferedReader(Charsets.UTF_8).readText())
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()

        try {
            val url = "http://127.0.0.1:${server.address.port}/webhook"
            val req = WebhookPayloadFormatter.format(
                event = WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT,
                url = url,
                timestampIso = "2026-11-17T16:30:00Z"
            )
            val result = WebhookHttpDispatcher.post(url, req)
            assertTrue(result.success)
            assertEquals(204, result.statusCode)
            assertEquals("POST", capturedMethod.get())
            assertTrue(capturedContentType.get().startsWith("application/json"))
            val bodyJson = JSONObject(capturedBody.get())
            assertEquals("SETTINGS_TAMPER_ATTEMPT", bodyJson.getString("event"))

            val invalidResult = WebhookHttpDispatcher.post("ftp://invalid.local", req)
            assertFalse(invalidResult.success)
        } finally {
            server.stop(0)
        }
    }
}
