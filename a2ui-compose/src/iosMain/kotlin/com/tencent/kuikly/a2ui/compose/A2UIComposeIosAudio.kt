@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.tencent.kuikly.a2ui.compose

import kotlinx.coroutines.*
import platform.AVFoundation.*
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSLock
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL

/** Host owns AVAudioSession, interruptions and background policy; no platform UI is mounted. */
fun A2UIComposeRegistry.Builder.iosAudioComponent(): A2UIComposeRegistry.Builder = audioComponent { IosAudioBackend() }

private class IosAudioBackend : A2UIComposeAudioBackend {
    private val lock = NSLock()
    private var released = false
    private var requested = false
    private var player: AVPlayer? = null
    private var callback: ((A2UIComposeAudioState) -> Unit)? = null
    private var scope: CoroutineScope? = null
    private var state = A2UIComposeAudioState()
    private fun alive(): Boolean { lock.lock(); return try { !released } finally { lock.unlock() } }
    private fun submit(operation: () -> Unit) {
        if (!alive()) return
        NSOperationQueue.mainQueue.addOperationWithBlock {
            if (alive()) try { operation() } catch (error: Exception) { fail(error.message ?: "iOS audio failed") }
        }
    }
    override fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit) {
        require(audioUrl(url) != null && url.substringBefore(':').lowercase() != "content") { "iOS audio supports HTTP/HTTPS/file sources" }
        lock.lock()
        try { check(!requested && !released); requested = true } finally { lock.unlock() }
        submit {
            callback = onState
            player = AVPlayer.playerWithURL(requireNotNull(NSURL.URLWithString(url)))
            val jobs = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope = jobs
            jobs.launch {
                while (isActive && alive() && state.error == null) {
                    try { snapshot() } catch (error: Exception) { fail(error.message ?: "iOS audio progress failed") }
                    delay(250)
                }
            }
        }
    }
    private fun snapshot() {
        if (!alive() || state.error != null) return
        val engine = player ?: return
        val item = engine.currentItem ?: return
        if (item.status == AVPlayerItemStatusFailed) { fail(item.error?.localizedDescription ?: "iOS audio decoder failed"); return }
        if (item.status != AVPlayerItemStatusReadyToPlay) return
        fun millis(seconds: Double): Long = if (seconds.isFinite() && seconds > 0) (seconds * 1000).toLong() else 0
        val duration = millis(CMTimeGetSeconds(item.duration))
        val position = millis(CMTimeGetSeconds(engine.currentTime())).coerceIn(0, duration)
        state = A2UIComposeAudioState(true, engine.rate != 0f, position, duration)
        callback?.invoke(state)
    }
    override fun play() = submit { if (state.prepared && state.error == null) { player?.play(); snapshot() } }
    override fun pause() = submit { if (state.prepared && state.error == null && state.playing) { player?.pause(); snapshot() } }
    override fun seekTo(positionMillis: Long) = submit {
        if (state.prepared && state.error == null && state.durationMillis > 0)
            player?.seekToTime(CMTimeMakeWithSeconds(positionMillis.coerceIn(0, state.durationMillis) / 1000.0, 1000))
    }
    private fun fail(message: String) {
        if (!alive() || state.error != null) return
        state = A2UIComposeAudioState(error = message)
        scope?.cancel(); scope = null
        player?.pause(); player?.replaceCurrentItemWithPlayerItem(null); player = null
        callback?.invoke(state)
    }
    override fun release() {
        lock.lock()
        try { if (released) return; released = true } finally { lock.unlock() }
        NSOperationQueue.mainQueue.addOperationWithBlock {
            scope?.cancel(); scope = null; callback = null
            player?.pause(); player?.replaceCurrentItemWithPlayerItem(null); player = null
        }
    }
}
