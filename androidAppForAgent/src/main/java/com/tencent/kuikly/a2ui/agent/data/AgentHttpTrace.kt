package com.tencent.kuikly.a2ui.agent.data

import android.util.Log
import com.tencent.kuikly.a2ui.agent.BuildConfig
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress

internal data class HttpTraceRoute(val key: String)

internal class AgentHttpTrace(
    private val enabled: Boolean = BuildConfig.DEBUG,
    private val output: (String) -> Unit = { Log.d("A2UIHttp", it) }
) : Interceptor, EventListener.Factory {
    private fun traced(call: Call): Boolean = enabled &&
        call.request().tag(HttpTraceRoute::class.java)?.key in setOf("health", "sessions", "snapshot", "events")

    private fun record(call: Call, event: String) {
        if (traced(call)) runCatching {
            output("call=${System.identityHashCode(call)} route=${call.request().tag(HttpTraceRoute::class.java)?.key} $event")
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val call = chain.call()
        val start = System.nanoTime()
        val response = chain.proceed(chain.request())
        if (traced(call)) {
            record(call, "http.response status=${response.code} protocol=${response.protocol} " +
                "elapsedMs=${(System.nanoTime() - start) / 1_000_000} ${HttpDiagnosticFormat.headers(response)}")
            if (!response.isSuccessful) runCatching {
                val preview = response.peekBody(32768).string()
                record(call, "http.error ${HttpDiagnosticFormat.errorBody(response, preview)}")
            }.onFailure { record(call, "http.error.preview_unavailable type=${it.javaClass.simpleName}") }
        }
        return response
    }

    override fun create(call: Call): EventListener = if (!traced(call)) EventListener.NONE else object : EventListener() {
        override fun callStart(call: Call) {
            val request = call.request()
            val credentialHeader = request.headers.names().any { it.lowercase() !in setOf(
                "accept", "content-type", "content-length", "user-agent", "last-event-id") }
            record(call, "http.request method=${request.method} url=${HttpDiagnosticFormat.url(request.url)} " +
                "authConfigured=$credentialHeader requestBody=[omitted]")
        }

        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
            record(call, "dns.result addresses=${inetAddressList.joinToString(",") { it.hostAddress.orEmpty() }}")
        }

        override fun secureConnectEnd(call: Call, handshake: Handshake?) {
            record(call, "tls.connected version=${handshake?.tlsVersion?.javaName} cipher=${handshake?.cipherSuite?.javaName}")
        }

        override fun connectionAcquired(call: Call, connection: Connection) {
            val address = connection.route().socketAddress
            record(call, "connection.acquired peer=${address.address?.hostAddress}:${address.port} " +
                "proxy=${connection.route().proxy.type()}")
        }

        override fun callFailed(call: Call, ioe: IOException) {
            record(call, "http.failed kind=${networkFailureKind(ioe)} exception=${ioe.javaClass.simpleName} " +
                "cancelled=${call.isCanceled()}")
        }
    }
}
