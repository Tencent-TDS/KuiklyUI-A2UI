package com.tencent.kuikly.a2ui.agent.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

internal object HttpDiagnosticFormat {
    private const val LIMIT = 640
    private val longValue = Regex("[A-Za-z0-9_+/=.-]{24,}")
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val uuid = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    private val assignments = Regex("(?i)(authorization|cookie|token|password|secret|session|ssid|access[_-]?key)\\s*[=:]\\s*[^\\s,;<>]+")
    private val urls = Regex("https?://[^\\s<>\"']+")
    private val scripts = Regex("(?is)<(script|style)\\b[^>]*>.*?(?:</\\1\\s*>|\\z)")
    private val tags = Regex("(?s)<[^>]*>")

    fun url(url: HttpUrl): String = "${url.scheme}://${url.host}:${url.port}" +
        uuid.replace(url.encodedPath, "[id]").take(160)

    private fun secrets(request: Request, response: Response): List<String> = buildList {
        request.headers.forEach { (name, value) ->
            if (name.lowercase() !in setOf("accept", "content-type", "content-length", "user-agent", "last-event-id")) {
                add(value)
                if (value.startsWith("Bearer ", true)) add(value.substringAfter(' '))
            }
        }
        response.headers.values("Set-Cookie").forEach { cookie ->
            val value = cookie.substringBefore(';').substringAfter('=', "")
            if (value.isNotBlank()) add(value)
        }
    }.filter { it.isNotBlank() }.sortedByDescending { it.length }

    private fun clean(text: String, secrets: List<String>, limit: Int = LIMIT): String {
        var result = text
        secrets.forEach { result = result.replace(it, "[redacted]", ignoreCase = true) }
        result = urls.replace(result) { match -> match.value.toHttpUrlOrNull()?.let(::url) ?: "[url]" }
        result = assignments.replace(result, "$1=[redacted]")
        result = email.replace(result, "[email]")
        result = longValue.replace(result, "[redacted]")
        return result.replace(Regex("[\\p{Cntrl}\\s]+"), " ").trim().take(limit)
    }

    fun headers(response: Response): String {
        val secrets = secrets(response.request, response)
        val allowed = listOf("content-type", "content-length", "server", "date", "x-proxy-by", "x-rio-seq",
            "x-request-id", "x-correlation-id", "x-trace-id", "x-forwarded-for", "via", "retry-after")
        val fields = allowed.mapNotNull { name -> response.header(name)?.let { value ->
            var safe = value.replace(Regex("[\\p{Cntrl}]"), " ").take(160)
            secrets.forEach { safe = safe.replace(it, "[redacted]", ignoreCase = true) }
            "$name=$safe"
        } }.toMutableList()
        response.header("Location")?.let { location ->
            fields.add("location=${response.request.url.resolve(location)?.let(::url) ?: "[unparsed]"}")
        }
        val cookieNames = response.headers.values("Set-Cookie").map {
            it.substringBefore('=').trim().take(48).replace(Regex("[^A-Za-z0-9_-]"), "_")
        }
        if (cookieNames.isNotEmpty()) fields.add("set-cookie-names=${cookieNames.joinToString(",")} values=[redacted]")
        return fields.joinToString(" ")
    }

    fun errorBody(response: Response, sample: String): String {
        val secrets = secrets(response.request, response)
        val json = runCatching { JSONObject(sample) }.getOrNull()
        if (json != null) {
            val error = json.optJSONObject("error") ?: return "json body omitted (no error object)"
            return clean("error.code=${error.optString("code")} message=${error.optString("message")} " +
                "retryable=${error.optBoolean("retryable")}", secrets)
        }
        val text = tags.replace(scripts.replace(sample, " "), " ")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&amp;", "&")
        return "text.preview=${clean(text, secrets)} sampleBytes<=32768"
    }
}
