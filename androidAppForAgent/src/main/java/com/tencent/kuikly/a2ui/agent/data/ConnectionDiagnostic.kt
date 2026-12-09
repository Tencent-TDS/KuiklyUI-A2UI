package com.tencent.kuikly.a2ui.agent.data

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.io.InterruptedIOException
import javax.net.ssl.SSLException

internal fun networkFailureKind(error: Throwable?): String = when (error) {
    is UnknownHostException -> "DNS_ERROR"
    is SSLException -> "TLS_ERROR"
    is ConnectException -> "CONNECT_ERROR"
    is SocketTimeoutException, is InterruptedIOException -> "TIMEOUT"
    else -> "IO_ERROR"
}

data class ConnectionDiagnostic(
    val phase: String = "尚未开始", val code: String? = null, val httpStatus: Int = 0,
    val networkKind: String? = null, val retryInSeconds: Int? = null
) {
    val summary: String get() = buildString {
        append(phase)
        if (httpStatus > 0) append(" · HTTP $httpStatus")
        networkKind?.let { append(" · $it") }
        code?.let { if (it != networkKind) append(" · $it") }
        retryInSeconds?.let { append(" · ${it}秒后重试") }
    }
    val advice: String get() = when {
        networkKind == "DNS_ERROR" -> "手机无法解析域名，请检查手机网络、DNS 或企业 VPN。电脑可访问不代表手机可访问。"
        networkKind == "TLS_ERROR" -> "手机 TLS/证书校验失败，请检查证书链、手机时间及网络代理；不要关闭证书校验。"
        networkKind == "TIMEOUT" || networkKind == "CONNECT_ERROR" -> "手机无法及时连接服务，请检查网络出口、VPN、防火墙及本地端口转发。"
        httpStatus == 401 || httpStatus == 403 -> "请求未通过鉴权或访问控制。请核对当前环境的 Authorization 配置，以及网关的访问限制。"
        httpStatus in 300..399 -> "服务返回重定向，客户端不会自动跟随；请配置最终 API 地址，检查是否跳转到登录页。"
        httpStatus == 404 -> "接口或保存的会话不存在。核对路由；服务重启导致会话失效时，可点击新建会话。"
        httpStatus >= 500 -> "服务或网关异常，请检查部署日志及反向代理。"
        code == "INVALID_RESPONSE" || code == "INVALID_SSE_CONTENT_TYPE" -> "响应格式不正确。可能收到登录页、网关页面，或 SSE 未返回 text/event-stream。"
        code == "STREAM_CLOSED" -> "事件流中断，应用会自动重连；检查网关 SSE 超时及缓冲配置。"
        else -> "点击下方检查手机到服务的 HTTPS 和鉴权路径；健康检查成功不代表 SSE 或生成任务成功。"
    }
}

data class ConnectionProbe(val health: ConnectionDiagnostic, val auth: ConnectionDiagnostic) {
    val text: String get() = "${health.summary}\n${auth.summary}\n\n" +
        when {
            health.httpStatus == 403 -> "公开健康接口也被拒绝，优先检查手机网络、企业 VPN 及网关准入规则。健康检查没有发送 API 令牌；电脑和手机可能走不同入口。"
            health.code == null && auth.code == "TEST_SESSION_NOT_FOUND" ->
                "手机健康检查通过，业务接口返回测试会话不存在。尚未验证 SSE 和卡片生成。"
            else -> listOf(health, auth).firstOrNull { it.code != null && it.code != "TEST_SESSION_NOT_FOUND" }?.advice.orEmpty()
        }
}
