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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
internal class A2UIComposeAudioSession(private val accept: (A2UIComposeAudioState) -> Unit) {
    private var backend: A2UIComposeAudioBackend? = null
    private var live = true
    private var begun = false
    var state = A2UIComposeAudioState()
        private set

    fun begin(factory: () -> A2UIComposeAudioBackend, url: String?, dispatch: (() -> Unit) -> Unit) {
        check(live && !begun)
        begun = true
        if (url == null) return
        try {
            val engine = factory()
            if (!live) { engine.release(); return }
            backend = engine
            engine.prepare(url) { next -> dispatch { deliver(next) } }
        } catch (error: Exception) { fail(error.message ?: "Audio preparation failed") }
    }

    fun deliver(next: A2UIComposeAudioState) {
        if (!live || state.error != null) return
        val duration = next.durationMillis.coerceAtLeast(0)
        val ready = next.prepared && next.error == null
        state = next.copy(prepared = ready, playing = ready && next.playing,
            durationMillis = duration, positionMillis = next.positionMillis.coerceIn(0, duration))
        accept(state)
        if (state.error != null) releaseEngine()
    }

    private fun fail(message: String) { deliver(state.copy(prepared = false, playing = false, error = message)) }
    private fun command(operation: (A2UIComposeAudioBackend) -> Unit): Boolean {
        val engine = backend ?: return false
        if (!live || !state.prepared || state.error != null) return false
        return try { operation(engine); true } catch (error: Exception) { fail(error.message ?: "Audio command failed"); false }
    }
    fun play(): Boolean = command { it.play() }
    fun pause(): Boolean = state.playing && command { it.pause() }
    fun seekTo(position: Long): Boolean = state.durationMillis > 0 && command { it.seekTo(position.coerceIn(0, state.durationMillis)) }
    private fun releaseEngine() {
        val engine = backend
        backend = null
        try { engine?.release() } catch (error: Exception) {
            if (live) { state = state.copy(prepared = false, playing = false, error = "${state.error.orEmpty()} Audio release failed: ${error.message}"); accept(state) }
            else throw error
        }
    }
    fun close() { if (live) { live = false; releaseEngine() } }
}

internal fun audioUrl(raw: Any?): String? {
    require(raw == null || raw is String) { "Audio URL must resolve to a string" }
    val url = raw as? String ?: return null
    if (url.isBlank()) return null
    require(url == url.trim() && url.none { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) { "Invalid audio URL" }
    val scheme = url.substringBefore(':', "").lowercase()
    require(scheme in setOf("http", "https", "file", "content")) { "Audio URL scheme is not supported" }
    require(url.length <= 8192 && url.none { it in "\"<>`{|}^" }) { "Invalid audio URL characters or length" }
    Regex("%[^%]{0,2}").findAll(url).forEach {
        val byte = it.value.drop(1).toIntOrNull(16)
        require(it.value.length == 3 && byte != null && byte >= 32 && byte != 127 && byte != 92) { "Invalid audio URL escape" }
    }
    if (scheme in setOf("http", "https")) require(safeMarkdownLink(url) != null) { "Invalid audio HTTP URL" }
    else {
        val rest = url.substringAfter("://", "")
        val host = rest.substringBefore('/')
        require('/' in rest && rest.substringAfter('/').isNotEmpty() && '?' !in rest && '#' !in rest) { "Invalid local audio URL" }
        require(if (scheme == "file") host.isEmpty() || host == "localhost" else host.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]*"))) { "Invalid local audio authority" }
    }
    return url
}

/** Opt-in: does not imply a platform ships a default engine, nor add native View dependencies. */
fun A2UIComposeRegistry.Builder.audioComponent(factory: () -> A2UIComposeAudioBackend): A2UIComposeRegistry.Builder = apply {
    for (catalog in listOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)) registerStandard(catalog, "AudioPlayer", validate = { props, theme ->
        val diagnostics = A2UIComposeContracts.standard("AudioPlayer", props, theme)
        if (audioUrl(props["url"]) == null) diagnostics + "AudioPlayer is waiting for a URL" else diagnostics
    }) { ComposeAudio(it, factory) }
}

@Composable
private fun ComposeAudio(scope: A2UIComposeComponentScope, factory: () -> A2UIComposeAudioBackend) {
    val url = audioUrl(scope.properties["url"])
    val coroutineScope = rememberCoroutineScope()
    val latestScope by rememberUpdatedState(scope)
    val latestFactory by rememberUpdatedState(factory)
    androidx.compose.runtime.key(scope.node.handle, url) {
        var state by remember { mutableStateOf(A2UIComposeAudioState()) }
        val session = remember { A2UIComposeAudioSession { state = it } }
        val resourceKey = remember { A2UIComposeResourceKey() }
        val jobs = remember { arrayOfNulls<Job>(1) }
        scope.MountEffect(resourceKey, session, cancel = {
            try { session.close() } finally { jobs[0]?.cancel(); jobs[0] = null }
        }) {
            val deliveries = SupervisorJob(coroutineScope.coroutineContext[Job])
            jobs[0] = deliveries
            session.begin({ latestFactory() }, url) { delivery -> coroutineScope.launch(deliveries) { delivery() } }
        }
        val enabled = url != null && state.prepared && state.error == null && scope.interactionEnabled(scope.node.validation.valid)
        Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(scope.properties["description"] as? String ?: "Audio")
            Column(controlSizeModifier("AudioPlayer", scope.properties), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.error != null) Text(state.error.orEmpty(), color = color("function_red", scope.theme))
                else Text(when { url == null -> "No audio source"; !state.prepared -> "Loading audio"; else -> "${state.positionMillis / 1000}s / ${state.durationMillis / 1000}s" })
                Button(onClick = {
                    if (audioUrl(latestScope.properties["url"]) == url && latestScope.interactionEnabled(latestScope.node.validation.valid)) {
                        if (state.playing) session.pause() else session.play()
                    }
                }, enabled = enabled) { Text(if (state.playing) "Pause" else "Play") }
                if (state.durationMillis > 0) Slider(value = (state.positionMillis.toDouble() / state.durationMillis).toFloat().coerceIn(0f, 1f),
                    onValueChange = { fraction ->
                        if (fraction.isFinite() && audioUrl(latestScope.properties["url"]) == url && latestScope.interactionEnabled(latestScope.node.validation.valid))
                            session.seekTo((fraction.coerceIn(0f, 1f).toDouble() * session.state.durationMillis).toLong())
                    }, enabled = enabled, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
