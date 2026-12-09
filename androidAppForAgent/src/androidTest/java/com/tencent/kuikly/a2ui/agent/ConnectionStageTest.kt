package com.tencent.kuikly.a2ui.agent

import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tencent.kuikly.a2ui.agent.data.AgentConnection
import com.tencent.kuikly.a2ui.agent.data.ConnectionDiagnostic
import com.tencent.kuikly.a2ui.agent.data.RendererProfile
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionStageTest {
    @org.junit.Before fun isolate() { disableExternalAgentForTest() }
    @org.junit.After fun clear() { clearExternalAgentTestConfig() }

    @Test fun createSessionFailureIsNotMistakenForSseFailure() { checkFailure("sessions", 403, "创建会话") }
    @Test fun invalidStoredSessionShowsSnapshotPhase() { checkFailure("snapshot", 404, "同步会话快照") }
    @Test fun eventGatewayFailureShowsSsePhaseAndRetries() { checkFailure("events", 502, "订阅事件流") }

    private fun checkFailure(failing: String, status: Int, phase: String) {
        val server = MockWebServer()
        val capabilities = JSONObject().put("id", RendererProfile.KUIKLY.id).put("protocolVersion", "1.0")
            .put("catalogId", RendererProfile.KUIKLY.catalogId)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val route = request.requestUrl!!.encodedPath.removePrefix("/")
                if (route == failing) return MockResponse().setResponseCode(status).setBody("<html>gateway</html>")
                val response = when (route) {
                    "sessions" -> JSONObject().put("sessionId", "session").put("capabilities", capabilities)
                    "snapshot" -> JSONObject().put("sessionId", "session").put("capabilities", capabilities)
                        .put("lastEventId", 0).put("activeRunId", JSONObject.NULL).put("cards", JSONArray())
                        .put("messages", JSONArray()).put("recentCardIds", JSONArray())
                    else -> JSONObject()
                }
                return MockResponse().setBody(response.toString())
            }
        }
        server.start()
        try {
            val routes = JSONObject().apply { AgentConnection.ROUTE_KEYS.forEach { put(it, "/$it") } }.toString()
            val config = AgentConnection(server.url("/").toString(), routes)
            ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
                lateinit var model: ChatViewModel
                scenario.onActivity { activity ->
                    model = ViewModelProvider(activity)[ChatViewModel::class.java]
                    model.connect(config, newSession = true)
                }
                val deadline = SystemClock.elapsedRealtime() + 5000
                var failure: ConnectionDiagnostic? = null
                while (failure == null && SystemClock.elapsedRealtime() < deadline) {
                    scenario.onActivity { if (model.state.value.connectionDiagnostic.httpStatus == status) failure = model.state.value.connectionDiagnostic }
                    if (failure == null) Thread.sleep(25)
                }
                assertNotNull(failure)
                assertEquals(phase, failure!!.phase)
                assertEquals(status, failure!!.httpStatus)
                if (status >= 500) assertNotNull(failure!!.retryInSeconds) else assertNull(failure!!.retryInSeconds)
                scenario.onActivity {
                    assertFalse(model.state.value.connected)
                    assertTrue(model.state.value.notice!!.contains("HTTP $status"))
                    model.foreground(false)
                }
            }
        } finally { server.shutdown() }
    }
}
