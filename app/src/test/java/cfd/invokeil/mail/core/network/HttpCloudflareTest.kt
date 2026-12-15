package cfd.invokeil.mail.core.network

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.HttpCodeException
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

/**
 * Cloudflare challenge detection: 403 + cf-mitigated: challenge must surface
 * as AppError.CloudflareBlocked on ANY api call; plain 403 stays a generic
 * HTTP error. This is the honest-error contract for the user's WAF setup.
 */
class HttpCloudflareTest {

    @Test fun `cf-mitigated challenge becomes CloudflareBlocked`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("cf-mitigated", "challenge")
                .setBody("<html><title>Just a moment...</title><script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js\"></script></html>"),
        )
        server.start()
        try {
            val http = Http()
            val req = Request.Builder().url(server.url("/.well-known/jmap")).get().build()
            try {
                runBlocking { http.execute(req) }
                fail("expected CloudflareBlocked")
            } catch (e: AppError.CloudflareBlocked) {
                assertTrue(e.detail.contains("Cloudflare"))
            }
        } finally {
            server.shutdown()
        }
    }

    @Test fun `plain 403 stays a generic http error`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(403).setBody("{\"detail\":\"forbidden\"}"))
        server.start()
        try {
            val http = Http()
            val req = Request.Builder().url(server.url("/api")).get().build()
            try {
                runBlocking { http.execute(req) }
                fail("expected HttpCodeException")
            } catch (e: HttpCodeException) {
                assertEquals(403, e.code)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test fun `successful body is returned`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))
        server.start()
        try {
            val http = Http()
            val req = Request.Builder().url(server.url("/.well-known/jmap")).get().build()
            assertEquals("{\"ok\":true}", runBlocking { http.execute(req) })
        } finally {
            server.shutdown()
        }
    }

    @Test fun `user agent identifies dakly honestly`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        server.start()
        try {
            val http = Http()
            val req = Request.Builder().url(server.url("/")).get().build()
            runBlocking { http.execute(req) }
            val recorded = server.takeRequest()
            assertEquals("Dakly/1.0 (Android; mail client for Mailflare; product of Invokeil Tech; +https://github.com/invokeil)", recorded.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }
}
