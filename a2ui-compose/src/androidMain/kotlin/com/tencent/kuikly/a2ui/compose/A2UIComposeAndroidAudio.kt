package com.tencent.kuikly.a2ui.compose

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit registration. Context enables content URI access; grants and network policy belong to the host. */
fun A2UIComposeRegistry.Builder.androidAudioComponent(context: Context? = null): A2UIComposeRegistry.Builder =
    androidAudioComponent(context, manageAudioFocus = false)

fun A2UIComposeRegistry.Builder.androidAudioComponent(context: Context?, manageAudioFocus: Boolean): A2UIComposeRegistry.Builder {
    require(!manageAudioFocus || context != null) { "Audio focus requires an application Context" }
    return audioComponent { AndroidAudioBackend(context?.applicationContext ?: context, manageAudioFocus) }
}

private class AndroidAudioBackend(private val context: Context?, private val manageAudioFocus: Boolean) : A2UIComposeAudioBackend {
    private val handler = Handler(Looper.getMainLooper())
    private val queueOwner = Any()
    private val lock = Any()
    private val released = AtomicBoolean(false)
    private val begun = AtomicBoolean(false)
    private var player: MediaPlayer? = null
    private var prepared = false
    private var callback: ((A2UIComposeAudioState) -> Unit)? = null
    private var state = A2UIComposeAudioState()
    private val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var focused = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change -> submit {
        if (audioFocusMustPause(change) && prepared && state.error == null) {
            if (player?.isPlaying == true) player?.pause()
            handler.removeCallbacks(tick)
            abandonFocus()
            publish()
        }
    } }
    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (released.get() || !prepared || state.error != null) return
            try { publish(); scheduleTick() } catch (error: Exception) { fail("Audio progress: ${error.message}") }
        }
    }

    override fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit) {
        require(audioUrl(url) != null)
        check(begun.compareAndSet(false, true)) { "Audio engine prepares only once" }
        submit {
            callback = onState
            val media = MediaPlayer()
            player = media
            media.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            media.setOnPreparedListener { current ->
                if (isCurrent(current)) try { prepared = true; publish() } catch (error: Exception) { fail("Audio preparation: ${error.message}") }
            }
            media.setOnCompletionListener { current ->
                if (isCurrent(current)) { handler.removeCallbacks(tick); abandonFocus(); emit(state.copy(playing = false, positionMillis = state.durationMillis)) }
            }
            media.setOnSeekCompleteListener { current ->
                if (isCurrent(current) && prepared) try { publish() } catch (error: Exception) { fail("Audio seek: ${error.message}") }
            }
            media.setOnErrorListener { current, what, extra ->
                if (isCurrent(current)) fail("Audio playback error ($what/$extra)")
                true
            }
            val uri = Uri.parse(url)
            when (uri.scheme?.lowercase()) {
                "content" -> media.setDataSource(requireNotNull(context) { "content audio requires androidAudioComponent(applicationContext) and URI read grant" }, uri)
                "file" -> media.setDataSource(requireNotNull(uri.path))
                else -> media.setDataSource(url)
            }
            media.prepareAsync()
        }
    }

    private fun isCurrent(media: MediaPlayer) = !released.get() && state.error == null && player === media
    override fun play() = submit {
        if (prepared && state.error == null) {
            check(acquireFocus()) { "Audio focus was denied" }
            player?.start(); publish(); scheduleTick()
        }
    }
    override fun pause() = submit {
        if (prepared && state.error == null) {
            if (state.playing) player?.pause()
            handler.removeCallbacks(tick); abandonFocus(); publish()
        }
    }
    @Suppress("DEPRECATION")
    private fun acquireFocus(): Boolean {
        if (!manageAudioFocus || focused) return true
        val manager = requireNotNull(audioManager) { "Android AudioManager is unavailable" }
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(focusListener, handler).build()
            focusRequest = request
            manager.requestAudioFocus(request)
        } else manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        focused = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!focused) abandonFocus()
        return focused
    }
    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        val request = focusRequest
        focusRequest = null
        if (manageAudioFocus && (focused || request != null)) {
            focused = false
            if (Build.VERSION.SDK_INT >= 26 && request != null) audioManager?.abandonAudioFocusRequest(request)
            else audioManager?.abandonAudioFocus(focusListener)
        }
    }
    @Suppress("DEPRECATION")
    override fun seekTo(positionMillis: Long) = submit {
        if (prepared && state.error == null && state.durationMillis > 0)
            player?.seekTo(positionMillis.coerceIn(0, state.durationMillis).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    private fun submit(block: () -> Unit) = synchronized(lock) {
        if (!released.get()) check(handler.postAtTime(Runnable {
            if (!released.get()) try { block() } catch (error: Exception) { fail("Audio engine: ${error.message}") }
        }, queueOwner, SystemClock.uptimeMillis())) { "Android main audio queue is unavailable" }
        Unit
    }

    private fun publish() {
        if (released.get() || !prepared || state.error != null) return
        val media = player ?: return
        val duration = media.duration.toLong().coerceAtLeast(0)
        emit(A2UIComposeAudioState(true, media.isPlaying, media.currentPosition.toLong().coerceIn(0, duration), duration))
    }
    private fun emit(next: A2UIComposeAudioState) {
        if (released.get()) return
        state = next
        callback?.invoke(next)
    }
    private fun scheduleTick() = synchronized(lock) {
        handler.removeCallbacks(tick)
        if (!released.get() && prepared && state.playing && state.error == null)
            check(handler.postAtTime(tick, queueOwner, SystemClock.uptimeMillis() + 250L)) { "Android progress queue is unavailable" }
    }
    private fun fail(message: String) {
        if (released.get() || state.error != null) return
        state = A2UIComposeAudioState(error = message)
        handler.removeCallbacks(tick)
        try { clearPlayer() } finally { callback?.invoke(state) }
    }
    private fun clearPlayer() {
        prepared = false
        val media = player
        player = null
        try {
            if (media != null) try {
                media.setOnPreparedListener(null); media.setOnCompletionListener(null)
                media.setOnSeekCompleteListener(null); media.setOnErrorListener(null)
            } finally { media.release() }
        } finally { abandonFocus() }
    }

    override fun release() {
        synchronized(lock) {
            if (!released.compareAndSet(false, true)) return
            handler.removeCallbacksAndMessages(queueOwner)
        }
        val cleanup = Runnable { handler.removeCallbacksAndMessages(queueOwner); callback = null; clearPlayer() }
        if (Looper.myLooper() == handler.looper) cleanup.run()
        else check(handler.post(cleanup)) { "Android main audio release queue is unavailable" }
    }
}
