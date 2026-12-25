package com.tencent.kuikly.a2ui.compose

import android.graphics.BitmapFactory
import com.tencent.kuikly.compose.ui.graphics.painter.Painter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Call.cancel aborts transport; the host supplies its compatible Kuikly bitmap decoder. */
fun androidImageLoader(decode: suspend (ByteArray) -> Painter, maxBytes: Int = 8 * 1024 * 1024): A2UIComposeImageLoader {
    require(maxBytes in 1..32 * 1024 * 1024)
    return A2UIComposeImageLoader { url -> decode(androidImageBytes(url, maxBytes)) }
}

fun androidImageSourceLoader(maxBytes: Int = 8 * 1024 * 1024): A2UIComposeImageSourceLoader {
    require(maxBytes in 1..32 * 1024 * 1024)
    return A2UIComposeImageSourceLoader { url ->
        val bytes = androidImageBytes(url, maxBytes)
        withContext(Dispatchers.Default) {
            imageMime(bytes)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            validateImageDimensions(bounds.outWidth, bounds.outHeight)
            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) { "Invalid image pixels" }
            try { encodedImageSource(bytes, bitmap.width, bitmap.height) } finally { bitmap.recycle() }
        }
    }
}
private val defaultImageLoader by lazy { androidImageSourceLoader() }
internal actual fun platformImageSourceLoader(): A2UIComposeImageSourceLoader? = defaultImageLoader

private val imageHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()

internal suspend fun androidImageBytes(url: String, maxBytes: Int): ByteArray = suspendCancellableCoroutine { continuation ->
    require(maxBytes in 1..32 * 1024 * 1024)
    require(safeMarkdownLink(url) != null && url.substringBefore(':').lowercase() in setOf("http", "https")) { "Android image transport supports safe HTTP/HTTPS only" }
    val call = imageHttpClient.newCall(Request.Builder().url(url).build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            if (continuation.isActive) continuation.resumeWithException(error)
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                val bytes = response.use {
                    check(it.isSuccessful) { "Image HTTP ${it.code}; redirects require host policy" }
                    val body = requireNotNull(it.body) { "Empty image response" }
                    require(body.contentLength() <= maxBytes) { "Image exceeds byte limit" }
                    val output = ByteArrayOutputStream()
                    body.byteStream().use { stream ->
                        val buffer = ByteArray(8192)
                        while (continuation.isActive) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            require(count <= maxBytes - output.size()) { "Image exceeds byte limit" }
                            output.write(buffer, 0, count)
                        }
                    }
                    output.toByteArray()
                }
                if (continuation.isActive) continuation.resume(bytes)
            } catch (error: Exception) { if (continuation.isActive) continuation.resumeWithException(error) }
        }
    })
}
