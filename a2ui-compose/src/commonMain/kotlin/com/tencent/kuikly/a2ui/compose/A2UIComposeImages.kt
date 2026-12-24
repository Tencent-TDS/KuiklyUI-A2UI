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

internal class A2UIComposeImageDelivery<T>(private val accept: (T) -> Unit) {
    private var live = true
    fun deliver(value: T) { if (live) accept(value) }
    fun cancel() { live = false }
}

@Composable
internal fun ComposeImage(scope: A2UIComposeComponentScope, url: String?, description: String?, modifier: Modifier,
    fit: ContentScale = ContentScale.Fit) {
    val loader = LocalA2UIComposeImageLoader.current
    if (loader == null) {
        Image(rememberAsyncImagePainter(url), description, modifier, contentScale = fit)
        return
    }
    key(scope.node.handle, url, loader) {
        var painter by remember { mutableStateOf<Painter?>(null) }
        val delivery = remember { A2UIComposeImageDelivery<Painter> { painter = it } }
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
                    val result = loader.load(url)
                    ensureActive()
                    delivery.deliver(result)
                    scope.reportRenderDiagnostic("image-load:$url", null)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { scope.reportRenderDiagnostic("image-load:$url", "Compose image load failed: ${error.message}") }
            }
        }
        val loaded = painter
        if (loaded != null) Image(loaded, description, modifier, contentScale = fit)
        else Box(modifier)
    }
}
