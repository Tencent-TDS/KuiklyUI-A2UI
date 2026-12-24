package com.tencent.kuikly.a2ui.demo.pages

import android.content.Context
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.androidAudioComponent

actual object A2UIComposeDemoPlatform {
    private val httpImages by lazy { com.tencent.kuikly.a2ui.compose.androidImageSourceLoader() }
    private val localImages = com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader { url ->
        if (!url.startsWith("assets://") && !url.startsWith("data:image/")) {
            httpImages.load(url)
        } else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val bytes = if (url.startsWith("assets://")) {
                val path = url.removePrefix("assets://")
                require(path.isNotEmpty() && !path.startsWith('/') && path.split('/').none { it == ".." })
                requireNotNull(applicationContext).assets.open(path).use { it.readBytes() }
            } else {
                require(url.length <= 12 * 1024 * 1024 && ";base64," in url)
                android.util.Base64.decode(url.substringAfter(";base64,"), android.util.Base64.DEFAULT)
            }
            require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024)
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192 && bounds.outWidth.toLong() * bounds.outHeight <= 32 * 1024 * 1024)
            val bitmap = requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            try {
                "data:${requireNotNull(bounds.outMimeType)};base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            } finally { bitmap.recycle() }
        }
    }
    actual fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader? = localImages

    private var applicationContext: Context? = null

    fun attach(context: Context) {
        applicationContext = context.applicationContext
    }

    actual fun registerAudio(builder: A2UIComposeRegistry.Builder) {
        val context = applicationContext ?: return
        builder.androidAudioComponent(context, manageAudioFocus = true)
    }
}
