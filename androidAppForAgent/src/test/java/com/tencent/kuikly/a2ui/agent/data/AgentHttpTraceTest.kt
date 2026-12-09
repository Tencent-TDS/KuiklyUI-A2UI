package com.tencent.kuikly.a2ui.agent.data

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.util.Collections

class AgentHttpTraceTest {
    private fun response(body: String, type: String = "text/html"): Response = Response.Builder()
        .request(Request.Builder().url("https://gateway.example.com/api?token=short-secret")
            .header("Authorization", "Bearer short-secret").build())
        .protocol(Protocol.HTTP_2).code(403).message("Forbidden")
        .header("Content-Type", type).header("x-proxy-by", "AIO-Forward")
        .header("x-rio-seq", "trace-123456789012345678901234567890")
        .header("Set-Cookie", "access_cookie=cookie-secret; HttpOnly; Secure")
        .header("Authorization", "must-not-log")
        .header("Location", "https://login.example.com/path?token=redirect-secret")
        .body(body.toResponseBody()).build()

    @Test fun headersRetainGatewayTraceButNeverCookieOrAuthorizationValues() {
        val output = HttpDiagnosticFormat.headers(response(""))
        assertTrue(output.contains("AIO-Forward"))
        assertTrue(output.contains("trace-123456789012345678901234567890"))
        assertTrue(output.contains("access_cookie"))
        listOf("cookie-secret", "short-secret", "must-not-log", "redirect-secret", "?token").forEach { assertFalse(output.contains(it)) }
    }

    @Test fun truncatedStylesAndScriptsAreNotLogged() {
        listOf("<style>private-style", "<script>private-script").forEach { partial ->
            val body = "<h1>Forbidden</h1>$partial"
            val output = HttpDiagnosticFormat.errorBody(response(body), body)
            assertTrue(output.contains("Forbidden"))
            assertFalse(output.contains("private-"))
        }
    }

    @Test fun gatewayBodyPreviewRemovesScriptsCredentialsAndControlCharacters() {
        val body = "<html><head><script>hidden-secret</script></head><body>Access denied " +
            "Bearer short-secret access_cookie=cookie-secret token=other-secret " +
            "user@example.com https://login.example.com/path?token=redirect-secret\n" +
            "0123456789abcdef0123456789abcdef</body></html>"
        val output = HttpDiagnosticFormat.errorBody(response(body), body)
        assertTrue(output.contains("Access denied"))
        listOf("hidden-secret", "short-secret", "cookie-secret", "other-secret", "redirect-secret", "user@example.com",
            "0123456789abcdef0123456789abcdef", "\n").forEach { assertFalse(output.contains(it)) }
        assertTrue(output.length < 750)
    }

    @Test fun jsonOnlyReportsErrorFieldsAndNotMessagesOrUserData() {
        val body = """{"error":{"code":"UNAUTHORIZED","message":"Invalid token short-secret","retryable":false},"messages":["private chat"],"user":{"name":"private user"}}"""
        val output = HttpDiagnosticFormat.errorBody(response(body, "application/json"), body)
        assertTrue(output.contains("UNAUTHORIZED"))
        assertFalse(output.contains("short-secret"))
        assertFalse(output.contains("private chat"))
        assertFalse(output.contains("private user"))
        assertTrue(HttpDiagnosticFormat.errorBody(response("{}"), "{}").contains("omitted"))
    }

    @Test fun urlOmitsCredentialsQueriesFragmentsAndSessionUuid() {
        val request = Request.Builder().url("https://user:password@example.com/v1/sessions/00000000-0000-4000-8000-000000000000?key=private#secret").build()
        val output = HttpDiagnosticFormat.url(request.url)
        assertEquals("https://example.com:443/v1/sessions/[id]", output)
    }

    @Test fun responseTraceDoesNotConsumeErrorBodyAndLogsActualPeer() {
        val server = MockWebServer()
        server.start()
        val lines = Collections.synchronizedList(mutableListOf<String>())
        val trace = AgentHttpTrace(true) { lines.add(it) }
        val client = OkHttpClient.Builder().addInterceptor(trace).eventListenerFactory(trace).build()
        try {
            val body = "<html>Access denied</html>"
            server.enqueue(MockResponse().setResponseCode(403).setHeader("x-proxy-by", "AIO-Forward").setBody(body))
            val request = Request.Builder().url(server.url("/healthz")).tag(HttpTraceRoute::class.java, HttpTraceRoute("health")).build()
            client.newCall(request).execute().use { assertEquals(body, it.body!!.string()) }
            val output = lines.joinToString("\n")
            assertTrue(output.contains("status=403"))
            assertTrue(output.contains("Access denied"))
            assertTrue(output.contains("connection.acquired peer="))
            assertTrue(output.contains("requestBody=[omitted]"))
        } finally { client.connectionPool.evictAll(); server.shutdown() }
    }

    @Test fun successfulEventStreamIsNotReadByLoggerAndReleaseHasNoOutput() {
        val server = MockWebServer()
        server.start()
        try {
            listOf(true, false).forEach { enabled ->
                val lines = mutableListOf<String>()
                val trace = AgentHttpTrace(enabled) { lines.add(it) }
                val client = OkHttpClient.Builder().addInterceptor(trace).eventListenerFactory(trace).build()
                val body = "data: private chat content\n\n"
                server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body))
                val request = Request.Builder().url(server.url("/events")).tag(HttpTraceRoute::class.java, HttpTraceRoute("events")).build()
                client.newCall(request).execute().use { assertEquals(body, it.body!!.string()) }
                assertFalse(lines.joinToString().contains("private chat content"))
                if (!enabled) assertTrue(lines.isEmpty())
                client.connectionPool.evictAll()
            }
        } finally { server.shutdown() }
    }
}
