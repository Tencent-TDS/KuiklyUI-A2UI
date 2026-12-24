package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.*
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.compose.foundation.layout.*
import com.tencent.kuikly.compose.material3.Button
import com.tencent.kuikly.compose.material3.Slider
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** A non-UI platform engine. Implementations must serialize operations and release safely from the host thread. */
interface A2UIComposeAudioBackend {
    fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit)
    fun play()
    fun pause()
    fun seekTo(positionMillis: Long)
    fun release()
}

data class A2UIComposeAudioState(val prepared: Boolean = false, val playing: Boolean = false,
    val positionMillis: Long = 0, val durationMillis: Long = 0, val error: String? = null)

/** Call only after marshalling callbacks to the owning host context. */
internal class A2UIComposeAudioSession(private val backend: A2UIComposeAudioBackend) {
    private var live = true
    fun deliver(state: A2UIComposeAudioState, accept: (A2UIComposeAudioState) -> Unit) { if (live) accept(state) }
    fun close() { if (live) { live = false; backend.release() } }
}

internal fun audioUrl(raw: Any?): String? {
    require(raw == null || raw is String) { "Audio URL must resolve to a string" }
    val url = raw as? String ?: return null
    if (url.isBlank()) return null
    require(url == url.trim() && url.none { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) { "Invalid audio URL" }
    val scheme = url.substringBefore(':', "").lowercase()
    require(scheme in setOf("http", "https", "file")) { "Audio URL scheme is not supported" }
    if (scheme in setOf("http", "https")) require(safeMarkdownLink(url) != null) { "Invalid audio HTTP URL" }
    else require(url.substringAfter(':').startsWith("//") && url.substringAfter(':').length > 2) { "Invalid local audio URL" }
    return url
}

/** Opt-in: does not imply a platform ships a default engine, nor add native View dependencies. */
fun A2UIComposeRegistry.Builder.audioComponent(factory: () -> A2UIComposeAudioBackend): A2UIComposeRegistry.Builder = apply {
    for (catalog in listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)) register(catalog, "AudioPlayer", validate = { props, theme ->
        val diagnostics = A2UIComposeContracts.standard("AudioPlayer", props, theme)
        if (audioUrl(props["url"]) == null) diagnostics + "AudioPlayer is waiting for a URL" else diagnostics
    }) { ComposeAudio(it, factory) }
}

@Composable
private fun ComposeAudio(scope: A2UIComposeComponentScope, factory: () -> A2UIComposeAudioBackend) {
    val url = audioUrl(scope.properties["url"])
    val coroutineScope = rememberCoroutineScope()
    androidx.compose.runtime.key(scope.node.handle, url) {
        val engine = remember { factory() }
        val session = remember { A2UIComposeAudioSession(engine) }
        val resourceKey = remember { A2UIComposeResourceKey() }
        var state by remember { mutableStateOf(A2UIComposeAudioState()) }
        scope.MountEffect(resourceKey, url, cancel = session::close) {
            if (url != null) engine.prepare(url) { next -> coroutineScope.launch { session.deliver(next) { state = it } } }
        }
        val enabled = url != null && state.prepared && state.error == null && scope.interactionEnabled(scope.node.validation.valid)
        Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(scope.properties["description"] as? String ?: "Audio")
            if (state.error != null) Text(state.error.orEmpty(), color = color("function_red", scope.theme))
            else Text(when { url == null -> "No audio source"; !state.prepared -> "Loading audio"; else -> "${state.positionMillis / 1000}s / ${state.durationMillis / 1000}s" })
            Button(onClick = {
                if (scope.interactionEnabled(scope.node.validation.valid) && state.prepared && state.error == null) {
                    if (state.playing) engine.pause() else engine.play()
                }
            }, enabled = enabled) { Text(if (state.playing) "Pause" else "Play") }
            if (state.durationMillis > 0) Slider(value = (state.positionMillis.toDouble() / state.durationMillis).toFloat().coerceIn(0f, 1f),
                onValueChange = { fraction ->
                    if (scope.interactionEnabled(scope.node.validation.valid) && state.prepared && state.error == null)
                        engine.seekTo((fraction.coerceIn(0f, 1f).toDouble() * state.durationMillis).toLong())
                }, enabled = enabled, modifier = Modifier.fillMaxWidth())
        }
    }
}
