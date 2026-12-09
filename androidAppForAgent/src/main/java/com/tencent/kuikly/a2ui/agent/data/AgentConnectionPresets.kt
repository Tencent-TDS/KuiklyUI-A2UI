package com.tencent.kuikly.a2ui.agent.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

class AgentConnectionPresets(private val baseUrl: String, private val routes: String, private val token: String) {
    private val defaultRoutes: String get() = routes.ifBlank { standardRoutes() }

    fun cloud(): AgentConnection = authorize(AgentConnection(baseUrl, defaultRoutes))
    fun local(): AgentConnection = AgentConnection(LOCAL_URL, defaultRoutes)

    fun restore(savedBase: String?, savedRoutes: String?, environment: String?): AgentConnection {
        val base = savedBase?.takeIf { it.isNotBlank() }
        if (environment == "cloud" || base == null || environment == null && sameEndpoint(base, LOCAL_URL)) return cloud()
        if (environment == "local") return local()
        return authorize(AgentConnection(base, savedRoutes?.takeIf { it.isNotBlank() } ?: defaultRoutes))
    }

    fun environment(config: AgentConnection): String = when {
        sameEndpoint(config.baseUrl, baseUrl) -> "cloud"
        sameEndpoint(config.baseUrl, LOCAL_URL) -> "local"
        else -> "custom"
    }

    fun environmentLabel(config: AgentConnection): String = when (environment(config)) {
        "cloud" -> "云端服务"
        "local" -> "本地连接"
        else -> "自定义服务"
    }

    fun statusLabel(config: AgentConnection, state: ChatUiState): String =
        if (state.offline) "离线预览" else "${environmentLabel(config)} · ${state.connectionLabel}"

    fun authorize(config: AgentConnection): AgentConnection {
        if (token.isBlank() || !sameEndpoint(config.baseUrl, baseUrl) ||
            config.headerName.isNotEmpty() || config.headerValue.isNotEmpty()) return config
        val value = token.trim().removePrefix("Bearer ").trim()
        return config.copy(headerName = "Authorization", headerValue = "Bearer $value")
    }

    companion object {
        const val LOCAL_URL = "http://127.0.0.1:3000"
        fun sameEndpoint(first: String, second: String): Boolean {
            val a = first.trimEnd('/').toHttpUrlOrNull() ?: return false
            val b = second.trimEnd('/').toHttpUrlOrNull() ?: return false
            return a == b
        }

        fun standardRoutes(): String = JSONObject().apply {
            put("sessions", "/v1/sessions")
            put("runs", "/v1/sessions/{sessionId}/runs")
            put("events", "/v1/sessions/{sessionId}/events")
            put("snapshot", "/v1/sessions/{sessionId}/snapshot")
            put("card", "/v1/sessions/{sessionId}/cards/{cardId}")
            put("messages", "/v1/sessions/{sessionId}/messages")
            put("cancel", "/v1/runs/{runId}/cancel")
        }.toString()
    }
}
