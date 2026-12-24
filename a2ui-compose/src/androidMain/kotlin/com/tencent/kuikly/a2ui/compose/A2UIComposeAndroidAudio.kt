package com.tencent.kuikly.a2ui.compose

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit Android audio registration. Video output and other platforms are not implied. */
fun A2UIComposeRegistry.Builder.androidAudioComponent(): A2UIComposeRegistry.Builder = audioComponent { AndroidAudioBackend() }

private class AndroidAudioBackend : A2UIComposeAudioBackend {
    private val handler = Handler(Looper.getMainLooper())
    private val released = AtomicBoolean(false)
    private var player: MediaPlayer? = null
    private var prepared = false
    private var callback: ((A2UIComposeAudioState) -> Unit)? = null
    private var failure: String? = null
    private val tick = object : Runnable {
        override fun run() {
            if (released.get() || !prepared) return
            publish()
            if (!released.get() && prepared) handler.postDelayed(this, 250L)
        }
    }

    override fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit) = submit {
        check(player == null) { "Audio engine can prepare only one mount" }
        callback = onState
        val next = MediaPlayer()
        player = next
        next.setOnPreparedListener { media ->
            if (!released.get() && player === media) {
                prepared = true
                publish()
                handler.removeCallbacks(tick)
                handler.postDelayed(tick, 250L)
            }
        }
        next.setOnCompletionListener { media -> if (!released.get() && player === media) publish() }
        next.setOnSeekCompleteListener { media -> if (!released.get() && player === media) publish() }
        next.setOnErrorListener { media, what, extra ->
            if (!released.get() && player === media) fail("Audio playback error ($what/$extra)")
            true
        }
        next.setDataSource(url)
        next.prepareAsync()
    }

    override fun play() = submit { if (prepared && failure == null) { player?.start(); publish() } }
    override fun pause() = submit { if (prepared && failure == null) { player?.pause(); publish() } }
    override fun seekTo(positionMillis: Long) = submit {
        if (prepared && failure == null) player?.let { it.seekTo(positionMillis.coerceIn(0, it.duration.toLong()).toInt()) }
    }

    private fun submit(block: () -> Unit) {
        if (released.get()) return
        check(handler.post {
            if (!released.get()) try { block() } catch (error: Exception) { fail("Audio engine: ${error.message ?: error::class.simpleName}") }
        }) { "Android main looper is unavailable" }
    }

    private fun publish() {
        if (released.get()) return
        val media = player
        val state = if (prepared && media != null) try {
            A2UIComposeAudioState(true, media.isPlaying, media.currentPosition.toLong().coerceAtLeast(0), media.duration.toLong().coerceAtLeast(0), failure)
        } catch (error: Exception) { fail("Audio state: ${error.message}"); return }
        else A2UIComposeAudioState(error = failure)
        callback?.invoke(state)
    }

    private fun fail(message: String) {
        if (released.get()) return
        failure = message
        prepared = false
        handler.removeCallbacks(tick)
        callback?.invoke(A2UIComposeAudioState(error = message))
        clearPlayer()
    }

    private fun clearPlayer() {
        val media = player
        player = null
        if (media != null) try {
            media.setOnPreparedListener(null)
            media.setOnCompletionListener(null)
            media.setOnSeekCompleteListener(null)
            media.setOnErrorListener(null)
        } finally { media.release() }
    }

    override fun release() {
        if (!released.compareAndSet(false, true)) return
        handler.removeCallbacksAndMessages(null)
        val cleanup = {
            callback = null
            prepared = false
            clearPlayer()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup()
        else check(handler.post { cleanup() }) { "Android main looper is unavailable for audio release" }
    }
}
