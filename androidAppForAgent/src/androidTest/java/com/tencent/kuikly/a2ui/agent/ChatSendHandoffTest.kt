package com.tencent.kuikly.a2ui.agent

import android.os.SystemClock
import android.view.ViewGroup
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.agent.data.AgentConnection
import com.tencent.kuikly.a2ui.agent.data.ChatUiState
import com.tencent.kuikly.a2ui.agent.data.RendererProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ChatSendHandoffTest {
    @Test fun acceptedSubmissionStaysVisibleUntilSnapshotContainsItsUserMessage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.getSharedPreferences("agent_connection", 0).edit().clear().commit()
        val includeUser = AtomicBoolean(false)
        val submissions = AtomicInteger()
        val capabilities = JSONObject().put("id", RendererProfile.KUIKLY.id)
            .put("protocolVersion", "1.0").put("catalogId", RendererProfile.KUIKLY.catalogId)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val result = when (request.requestUrl?.encodedPath) {
                    "/sessions" -> JSONObject().put("sessionId", "session").put("capabilities", capabilities)
                    "/snapshot" -> JSONObject().put("sessionId", "session").put("capabilities", capabilities)
                        .put("lastEventId", 0).put("activeRunId", JSONObject.NULL)
                        .put("cards", JSONArray()).put("recentCardIds", JSONArray())
                        .put("messages", JSONArray().apply {
                            if (includeUser.get()) put(JSONObject().put("sessionId", "session").put("messageId", "user")
                                .put("ordinal", 1).put("role", "user").put("status", "completed").put("runId", "run")
                                .put("createdAt", "2026-12-09T00:00:00.000Z")
                                .put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", "给个折线图示例"))))
                        })
                    "/runs" -> {
                        submissions.incrementAndGet()
                        JSONObject().put("runId", "run").put("status", "running")
                    }
                    "/events" -> return MockResponse().setHeader("Content-Type", "text/event-stream")
                        .setBody(":ok\n\n".repeat(300)).throttleBody(5, 1, TimeUnit.SECONDS)
                    else -> return MockResponse().setResponseCode(404).setBody("{}")
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody(result.toString())
            }
        }
        server.start()
        try {
            val routes = JSONObject().apply { AgentConnection.ROUTE_KEYS.forEach { put(it, "/$it") } }.toString()
            val config = AgentConnection(server.url("/").toString(), routes)
            ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
                lateinit var model: ChatViewModel
                lateinit var collection: Job
                val observed = mutableListOf<ChatUiState>()
                scenario.onActivity { activity ->
                    model = ViewModelProvider(activity)[ChatViewModel::class.java]
                    model.connect(config, newSession = true)
                }
                awaitState(scenario) { model.state.value.connected }
                scenario.onActivity { activity ->
                    var recording = false
                    collection = CoroutineScope(Dispatchers.Main.immediate).launch(start = CoroutineStart.UNDISPATCHED) {
                        model.state.collect { if (recording) observed.add(it) }
                    }
                    recording = true
                    activity.findViewById<ViewGroup>(R.id.quickPrompts).getChildAt(0).performClick()
                }
                awaitState(scenario) { !model.state.value.posting && model.state.value.activeRunId == "run" }
                scenario.onActivity { activity ->
                    assertEquals("给个折线图示例", model.state.value.pendingText)
                    assertFalse(model.state.value.uncertainRequest)
                    assertEquals(1, activity.findViewById<RecyclerView>(R.id.messages).adapter!!.itemCount)
                    model.retryPending()
                    model.connect(config)
                    assertEquals("给个折线图示例", model.state.value.pendingText)
                    assertFalse(model.state.value.uncertainRequest)
                }
                awaitState(scenario) { model.state.value.connected }
                assertEquals(1, submissions.get())
                includeUser.set(true)
                scenario.onActivity { model.resync() }
                awaitState(scenario) { model.state.value.messages.any { it.id == "user" } && model.state.value.pendingText == null }
                scenario.onActivity { activity ->
                    assertEquals(1, activity.findViewById<RecyclerView>(R.id.messages).adapter!!.itemCount)
                    assertTrue(observed.isNotEmpty())
                    observed.forEach { state ->
                        val official = state.messages.any { it.role == "user" && it.runId == "run" }
                        if (official) assertNull(state.pendingText)
                        else assertEquals("给个折线图示例", state.pendingText)
                    }
                    collection.cancel()
                }
            }
        } finally {
            server.shutdown()
            context.getSharedPreferences("agent_connection", 0).edit().clear().commit()
        }
    }

    private fun awaitState(scenario: ActivityScenario<AIChatActivity>, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            var ready = false
            scenario.onActivity { ready = predicate() }
            if (ready) return
            Thread.sleep(25)
        }
        fail("Expected chat state was not published")
    }
}
