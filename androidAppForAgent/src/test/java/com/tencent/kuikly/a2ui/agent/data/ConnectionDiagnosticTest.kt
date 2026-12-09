package com.tencent.kuikly.a2ui.agent.data

import org.junit.Assert.*
import org.junit.Test
import java.net.UnknownHostException
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class ConnectionDiagnosticTest {
    @Test fun networkCategoriesAndAdviceAreActionable() {
        assertEquals("DNS_ERROR", networkFailureKind(UnknownHostException("secret")))
        assertEquals("TLS_ERROR", networkFailureKind(SSLHandshakeException("secret")))
        assertEquals("CONNECT_ERROR", networkFailureKind(ConnectException("secret")))
        assertEquals("TIMEOUT", networkFailureKind(SocketTimeoutException("secret")))
        val diagnostic = ConnectionDiagnostic("创建会话", "NETWORK_ERROR", networkKind = "TLS_ERROR", retryInSeconds = 2)
        assertTrue(diagnostic.summary.contains("创建会话"))
        assertTrue(diagnostic.summary.contains("2秒后重试"))
        assertTrue(diagnostic.advice.contains("证书"))
        assertFalse(diagnostic.summary.contains("secret"))
    }

    @Test fun environmentAndStatusNeverConfuseLocalWithOffline() {
        val presets = AgentConnectionPresets("https://cloud.example.com", AgentConnectionPresets.standardRoutes(), "test")
        val connected = ChatUiState(connectionLabel = "已连接 · A2UI 1.0", connected = true)
        assertTrue(presets.statusLabel(presets.cloud(), connected).startsWith("云端服务 · 已连接"))
        assertTrue(presets.statusLabel(presets.local(), connected).startsWith("本地连接 · 已连接"))
        assertTrue(presets.statusLabel(AgentConnection("https://custom.example.com", "{}"), connected).startsWith("自定义服务"))
        assertEquals("离线预览", presets.statusLabel(presets.local(), connected.copy(offline = true)))
        assertTrue(presets.statusLabel(presets.cloud(), ChatUiState()).contains("未连接"))
    }

    @Test fun httpDiagnosticsRetainPhaseAndStatus() {
        assertTrue(ConnectionDiagnostic("同步会话快照", "NOT_FOUND", 404).summary.contains("HTTP 404"))
        assertTrue(ConnectionDiagnostic("订阅事件流", "HTTP_ERROR", 302).advice.contains("重定向"))
        assertTrue(ConnectionDiagnostic("创建会话", "UNAUTHORIZED", 401).advice.contains("鉴权"))
        assertTrue(ConnectionDiagnostic("订阅事件流", "INVALID_SSE_CONTENT_TYPE", 200).advice.contains("text/event-stream"))
    }
}
