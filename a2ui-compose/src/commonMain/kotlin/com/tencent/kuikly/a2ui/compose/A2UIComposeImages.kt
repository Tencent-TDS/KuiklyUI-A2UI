package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.*
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.painter.Painter
import com.tencent.kuikly.compose.ui.layout.ContentScale
import kotlinx.coroutines.*

/** Cancelling load must abort owned transport. Decode to the actual Kuikly Painter, not an Android View. */
fun interface A2UIComposeImageLoader { suspend fun load(url: String): Painter }
val LocalA2UIComposeImageLoader = staticCompositionLocalOf<A2UIComposeImageLoader?> { null }
/** Returns an owned local data:image source, never a remote URL that starts a second uncontrolled fetch. */
fun interface A2UIComposeImageSourceLoader { suspend fun load(url: String): String }
val LocalA2UIComposeImageSourceLoader = staticCompositionLocalOf<A2UIComposeImageSourceLoader?> { null }
private data class LoadedImage(val painter: Painter? = null, val source: String? = null)

internal class A2UIComposeImageDelivery<T>(private val accept: (T) -> Unit) {
    private var live = true
    fun deliver(value: T) { if (live) accept(value) }
    fun cancel() { live = false }
}

@Composable
internal fun ComposeImage(scope: A2UIComposeComponentScope, url: String?, description: String?, modifier: Modifier,
    fit: ContentScale = ContentScale.Fit) {
    val loader = LocalA2UIComposeImageLoader.current
    val sourceLoader = if (loader == null) LocalA2UIComposeImageSourceLoader.current
        ?: if (url?.substringBefore(':')?.lowercase() in setOf("http", "https")) platformImageSourceLoader() else null else null
    if (loader == null && sourceLoader == null) {
        Image(rememberAsyncImagePainter(url), description, modifier, contentScale = fit)
        return
    }
    key(scope.node.handle, url, loader, sourceLoader) {
        var image by remember { mutableStateOf<LoadedImage?>(null) }
        val delivery = remember { A2UIComposeImageDelivery<LoadedImage> { image = it } }
        val key = remember { A2UIComposeResourceKey() }
        val jobs = remember { arrayOfNulls<Job>(1) }
        val composition = rememberCoroutineScope()
        scope.MountEffect(key, loader, cancel = {
            delivery.cancel(); jobs[0]?.cancel(); jobs[0] = null
            scope.reportRenderDiagnostic("image-load:$url", null)
        }) {
            val job = SupervisorJob(composition.coroutineContext[Job])
            jobs[0] = job
            composition.launch(job) {
                if (url.isNullOrEmpty()) return@launch
                try {
                    val result = if (loader != null) LoadedImage(painter = loader.load(url))
                        else LoadedImage(source = requireNotNull(sourceLoader).load(url).also {
                            require(it.startsWith("data:image/") && ";base64," in it && it.length <= 45 * 1024 * 1024) { "Owned image source must be bounded local data:image" }
                        })
                    ensureActive()
                    delivery.deliver(result)
                    scope.reportRenderDiagnostic("image-load:$url", null)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { scope.reportRenderDiagnostic("image-load:$url", "Compose image load failed: ${error.message}") }
            }
        }
        val loaded = image
        when {
            loaded?.painter != null -> Image(loaded.painter, description, modifier, contentScale = fit)
            loaded?.source != null -> Image(rememberAsyncImagePainter(loaded.source), description, modifier, contentScale = fit)
            else -> Box(modifier)
        }
    }
}
