package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeAudioLifecycleTest {
    private class Engine : A2UIComposeAudioBackend {
        var listener: ((A2UIComposeAudioState) -> Unit)? = null
        var prepares = 0; var plays = 0; var pauses = 0; var releases = 0
        var failPlay = false
        val seeks = mutableListOf<Long>()
        override fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit) { prepares++; listener = onState }
        override fun play() { plays++; if (failPlay) error("decode failed") }
        override fun pause() { pauses++ }
        override fun seekTo(positionMillis: Long) { seeks.add(positionMillis) }
        override fun release() { releases++ }
        fun emit(state: A2UIComposeAudioState) { listener?.invoke(state) }
    }
    @Test fun creationHasNoEffectBeforeBeginAndCancellationDuringCreationNeverPrepares() {
        val engine = Engine()
        val session = A2UIComposeAudioSession {}
        assertEquals(0, engine.prepares)
        session.begin({ session.close(); engine }, "https://example.com/a") { it() }
        assertEquals(0, engine.prepares)
        assertEquals(1, engine.releases)
        session.close()
        assertEquals(1, engine.releases)
    }
    @Test fun missingSourceDoesNotCreateAnEngine() {
        var creations = 0
        val session = A2UIComposeAudioSession {}
        session.begin({ creations++; Engine() }, null) { it() }
        assertEquals(0, creations)
        assertFalse(session.play()); assertFalse(session.pause()); assertFalse(session.seekTo(1))
        session.close()
    }
    @Test fun callbacksRunThroughOwningDispatcherAndRetirementDropsQueuedAndLateStates() {
        val engine = Engine()
        val queue = mutableListOf<() -> Unit>()
        val changes = mutableListOf<A2UIComposeAudioState>()
        val session = A2UIComposeAudioSession(changes::add)
        session.begin({ engine }, "https://example.com/a", queue::add)
        engine.emit(A2UIComposeAudioState(prepared = true))
        assertTrue(changes.isEmpty())
        session.close(); session.close()
        engine.emit(A2UIComposeAudioState(prepared = true, playing = true))
        queue.forEach { it() }
        assertTrue(changes.isEmpty()); assertEquals(1, engine.releases)
    }
    @Test fun actualPreparedStateNormalizesDurationAndDoesNotOptimisticallyChangeTransport() {
        val engine = Engine()
        val session = A2UIComposeAudioSession {}
        session.begin({ engine }, "https://example.com/a") { it() }
        assertFalse(session.play())
        engine.emit(A2UIComposeAudioState(true, false, 5000, 1000))
        assertEquals(1000, session.state.positionMillis)
        assertTrue(session.play()); assertFalse(session.state.playing)
        assertFalse(session.pause())
        engine.emit(A2UIComposeAudioState(true, true, -10, 1000))
        assertEquals(0, session.state.positionMillis)
        assertTrue(session.pause()); assertTrue(session.state.playing)
        assertTrue(session.seekTo(-1)); assertTrue(session.seekTo(Long.MAX_VALUE))
        assertEquals(listOf(0L, 1000L), engine.seeks)
        engine.emit(A2UIComposeAudioState(true, true, 1, -1))
        assertEquals(0, session.state.durationMillis); assertFalse(session.seekTo(1))
        session.close()
    }
    @Test fun commandAndDecoderErrorsAreTerminalAndReleaseExactlyOnce() {
        for (command in listOf(true, false)) {
            val engine = Engine()
            val session = A2UIComposeAudioSession {}
            session.begin({ engine }, "https://example.com/a") { it() }
            engine.emit(A2UIComposeAudioState(prepared = true))
            if (command) { engine.failPlay = true; assertFalse(session.play()) }
            else engine.emit(A2UIComposeAudioState(error = "decoder"))
            assertNotNull(session.state.error)
            engine.emit(A2UIComposeAudioState(true, true, 1, 1000))
            assertNotNull(session.state.error); assertFalse(session.play()); assertFalse(session.seekTo(1))
            session.close(); assertEquals(1, engine.releases)
        }
    }
    @Test fun localSourcesAndEscapesAreValidatedWithoutHostSideEffects() {
        assertEquals("content://media/external/audio/1", audioUrl("content://media/external/audio/1"))
        assertEquals("file:///tmp/a%20b.mp3", audioUrl("file:///tmp/a%20b.mp3"))
        for (url in listOf("file://remote/tmp/a", "content:///audio/1", "https://example.com/a%00", "https://example.com/a%5c", "https://example.com/a%", "https://example.com/a%GG"))
            assertFailsWith<IllegalArgumentException>(url) { audioUrl(url) }
    }
}
