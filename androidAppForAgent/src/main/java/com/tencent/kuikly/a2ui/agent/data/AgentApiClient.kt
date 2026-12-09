package com.tencent.kuikly.a2ui.agent.data

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AgentApiClient(val connection: AgentConnection) {
    private val httpTrace = AgentHttpTrace()
    private val client = OkHttpClient.Builder()
        .addInterceptor(httpTrace).eventListenerFactory(httpTrace)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS).retryOnConnectionFailure(false)
        .followRedirects(false).followSslRedirects(false).build()
    private val streamClient = client.newBuilder().readTimeout(0, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS).build()

    suspend fun createSession(profile: RendererProfile = RendererProfile.KUIKLY): JSONObject = request("sessions", body = JSONObject().put("client", JSONObject()
        .put("platform", "android").put("sdkVersion", "agent-demo-1.0")
        .put("profileId", profile.id).put("a2uiRendererCapabilities", profile.capabilities())))

    suspend fun snapshot(sessionId: String): JSONObject = request("snapshot", parameters = arrayOf("sessionId" to sessionId))
    suspend fun submit(sessionId: String, body: JSONObject, key: String): JSONObject = request(
        "runs", body, key, arrayOf("sessionId" to sessionId)
    )
    suspend fun submitAction(sessionId: String, body: JSONObject, key: String): JSONObject {
        require(key.isNotBlank())
        val result = request("actions", body, key, arrayOf("sessionId" to sessionId), expectedStatus = 202)
        if (result.opt("operation") != "update_card") throw AgentFailure("INVALID_RESPONSE", false, 202)
        return result
    }
    suspend fun cancel(runId: String): JSONObject = request("cancel", JSONObject(), parameters = arrayOf("runId" to runId))
    suspend fun messages(sessionId: String, before: Int): JSONObject = request(
        "messages", parameters = arrayOf("sessionId" to sessionId), query = "?limit=30&beforeOrdinal=$before"
    )

    suspend fun registerRenderer(sessionId: String, binding: RendererBinding): JSONObject = request(
        "renderers", binding.requestBody(), parameters = arrayOf("sessionId" to sessionId)
    )
    suspend fun releaseRenderer(sessionId: String, rendererId: String): JSONObject = request(
        "renderer", parameters = arrayOf("sessionId" to sessionId, "rendererId" to rendererId), method = "DELETE"
    )
    suspend fun submitRpc(sessionId: String, body: JSONObject, key: String, toRenderer: Boolean = false): RpcCall {
        require(key.isNotBlank())
        return RpcCall.parse(request(if (toRenderer) "rpcRenderer" else "rpc", body, key,
            arrayOf("sessionId" to sessionId), expectedStatus = 202))
    }
    suspend fun respondRpc(sessionId: String, body: JSONObject): RpcCall = RpcCall.parse(request(
        "rpcResponses", body, parameters = arrayOf("sessionId" to sessionId), expectedStatus = 200
    ))
    suspend fun rpcCall(sessionId: String, functionCallId: String, rendererId: String): RpcCall {
        require(rendererId.matches(Regex("[A-Za-z0-9._:-]+")))
        return RpcCall.parse(request("rpcCall", parameters = arrayOf("sessionId" to sessionId,
            "functionCallId" to functionCallId), query = "?rendererId=$rendererId"))
    }
    suspend fun cancelRpc(sessionId: String, functionCallId: String, rendererId: String): RpcCall = RpcCall.parse(request(
        "rpcCancel", JSONObject().put("rendererId", rendererId), parameters = arrayOf(
            "sessionId" to sessionId, "functionCallId" to functionCallId)
    ))

    private fun builder(key: String, parameters: Array<out Pair<String, String>>, query: String = ""): Request.Builder =
        Request.Builder().url(connection.url(key, *parameters) + query)
            .tag(HttpTraceRoute::class.java, HttpTraceRoute(key)).apply {
            if (key != "health" && connection.headerName.isNotEmpty() && connection.headerValue.isNotEmpty()) {
                header(connection.headerName, connection.headerValue)
            }
        }

    private suspend fun request(
        route: String, body: JSONObject? = null, idempotencyKey: String? = null,
        parameters: Array<out Pair<String, String>> = emptyArray(), query: String = "", expectedStatus: Int? = null,
        method: String = if (body == null) "GET" else "POST"
    ): JSONObject = suspendCancellableCoroutine { continuation ->
        val request = builder(route, parameters, query).header("Accept", "application/json").apply {
            method(method, body?.toString()?.toRequestBody("application/json; charset=utf-8".toMediaType()))
            idempotencyKey?.let { header("Idempotency-Key", it) }
        }.build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(AgentFailure("NETWORK_ERROR", true, networkKind = networkFailureKind(e)))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val body = response.body?.string().orEmpty()
                        if (!response.isSuccessful) throw parseFailure(response.code, runCatching { JSONObject(body) }.getOrNull())
                        val json = JSONObject(body)
                        if (expectedStatus != null && response.code != expectedStatus) throw AgentFailure("INVALID_RESPONSE", false, response.code)
                        if (continuation.isActive) continuation.resume(json)
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(
                            if (e is AgentFailure) e else AgentFailure("INVALID_RESPONSE", false, response.code)
                        )
                    }
                }
            }
        })
    }

    fun events(sessionId: String, cursor: Long, onOpen: () -> Unit): Flow<JSONObject> = callbackFlow {
        val request = builder("events", arrayOf("sessionId" to sessionId))
            .header("Accept", "text/event-stream").header("Last-Event-ID", cursor.toString()).build()
        val source = EventSources.createFactory(streamClient).newEventSource(request, object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) { onOpen() }
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                try {
                    if (data.toByteArray(Charsets.UTF_8).size > UiStateDocument.MAX_MESSAGE_BYTES + 8192) throw SyncRequired()
                    val event = JSONObject(data)
                    if (id != event.getLong("eventId").toString() || type != event.getString("type")) {
                        throw SyncRequired()
                    }
                    if (trySend(event).isFailure) eventSource.cancel()
                } catch (e: Exception) { close(e); eventSource.cancel() }
            }
            override fun onClosed(eventSource: EventSource) { close(AgentFailure("STREAM_CLOSED", true)) }
            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val failure = response?.use {
                    if (!it.isSuccessful) parseFailure(it.code, runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull())
                    else if (it.header("Content-Type")?.substringBefore(';')?.trim() != "text/event-stream")
                        AgentFailure("INVALID_SSE_CONTENT_TYPE", false, it.code)
                    else AgentFailure("STREAM_ERROR", true, it.code, networkFailureKind(t))
                } ?: AgentFailure("NETWORK_ERROR", true, networkKind = networkFailureKind(t))
                close(failure)
            }
        })
        awaitClose { source.cancel() }
    }.buffer(Channel.UNLIMITED)

    suspend fun probeConnection(): ConnectionProbe {
        val health = try {
            request("health")
            ConnectionDiagnostic("健康检查", httpStatus = 200)
        } catch (e: AgentFailure) { ConnectionDiagnostic("健康检查", e.code, e.httpStatus, e.networkKind) }
        val auth = try {
            snapshot("00000000-0000-4000-8000-000000000000")
            ConnectionDiagnostic("只读鉴权探测", "UNEXPECTED_TEST_SESSION")
        } catch (e: AgentFailure) {
            ConnectionDiagnostic("只读鉴权探测", if (e.httpStatus == 404 && e.code == "NOT_FOUND")
                "TEST_SESSION_NOT_FOUND" else e.code, e.httpStatus, e.networkKind)
        }
        return ConnectionProbe(health, auth)
    }

    fun close() {
        client.dispatcher.cancelAll()
        streamClient.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }

    private fun parseFailure(status: Int, json: JSONObject?): AgentFailure {
        val error = json?.optJSONObject("error")
        return AgentFailure(error?.optString("code") ?: "HTTP_ERROR", status == 408 || status >= 500 ||
            error?.optBoolean("retryable") == true, status)
    }
}
