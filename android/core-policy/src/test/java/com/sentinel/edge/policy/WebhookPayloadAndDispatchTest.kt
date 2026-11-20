package com.sentinel.edge.policy

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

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
    fun isValidWebhookUrl_requiresHttpsAndHost() {
        assertTrue(WebhookHttpDispatcher.isValidWebhookUrl("https://ntfy.sh/capyguard-demo"))
        assertTrue(WebhookHttpDispatcher.isValidWebhookUrl("HTTPS://hooks.slack.com/services/T00/B00/XXX"))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("http://example.org/hook"))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("http://127.0.0.1:8080/webhook"))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("ftp://invalid.local/hook"))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl(""))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("   "))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("https://"))
        assertFalse(WebhookHttpDispatcher.isValidWebhookUrl("https:///missing-host"))
    }

    @Test
    fun dispatcherPostsToLocalHttpServer() {
        val capturedMethod = AtomicReference<String>()
        val capturedContentType = AtomicReference<String>()
        val capturedBody = AtomicReference<String>()
        val doneLatch = CountDownLatch(1)

        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(isDaemon = true) {
            try {
                server.accept().use { socket ->
                    val input = BufferedInputStream(socket.getInputStream())
                    val headerBytes = ArrayList<Byte>()
                    var prev3 = 0
                    var prev2 = 0
                    var prev1 = 0
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        headerBytes.add(b.toByte())
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                            break
                        }
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                    }
                    val headerText = String(headerBytes.toByteArray(), Charsets.UTF_8)
                    val lines = headerText.split("\r\n")
                    capturedMethod.set(lines.firstOrNull()?.substringBefore(" ") ?: "")
                    var contentLength = 0
                    for (line in lines.drop(1)) {
                        val idx = line.indexOf(':')
                        if (idx > 0) {
                            val name = line.substring(0, idx).trim().lowercase()
                            val value = line.substring(idx + 1).trim()
                            if (name == "content-type") capturedContentType.set(value)
                            if (name == "content-length") contentLength = value.toIntOrNull() ?: 0
                        }
                    }
                    val bodyBytes = ByteArray(contentLength)
                    var readTotal = 0
                    while (readTotal < contentLength) {
                        val n = input.read(bodyBytes, readTotal, contentLength - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    capturedBody.set(String(bodyBytes, 0, readTotal, Charsets.UTF_8))

                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                }
            } finally {
                doneLatch.countDown()
            }
        }

        try {
            val url = "https://127.0.0.1:${server.localPort}/webhook"
            val req = WebhookPayloadFormatter.format(
                event = WebhookAlertEvent.SETTINGS_TAMPER_ATTEMPT,
                url = url,
                timestampIso = "2026-11-17T16:30:00Z"
            )
            val result = WebhookHttpDispatcher.post(url, req) { target ->
                URL("http", target.host, target.port, target.file).openConnection() as HttpURLConnection
            }
            assertTrue(doneLatch.await(5, TimeUnit.SECONDS))
            assertTrue(result.success)
            assertEquals(204, result.statusCode)
            assertEquals("POST", capturedMethod.get())
            assertTrue(capturedContentType.get().startsWith("application/json"))
            val bodyJson = JSONObject(capturedBody.get())
            assertEquals("SETTINGS_TAMPER_ATTEMPT", bodyJson.getString("event"))

            val cleartextResult = WebhookHttpDispatcher.post("http://example.org/hook", req)
            assertFalse(cleartextResult.success)
            assertEquals("Invalid webhook URL (HTTPS required)", cleartextResult.error)

            val invalidResult = WebhookHttpDispatcher.post("ftp://invalid.local", req)
            assertFalse(invalidResult.success)
        } finally {
            server.close()
            serverThread.join(2000)
        }
    }
}
