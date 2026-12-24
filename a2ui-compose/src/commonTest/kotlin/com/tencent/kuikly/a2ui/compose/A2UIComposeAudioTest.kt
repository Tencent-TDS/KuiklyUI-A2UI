package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import kotlin.test.*

class A2UIComposeAudioTest {
    private class Fake : A2UIComposeAudioBackend {
        var releases = 0
        override fun prepare(url: String, onState: (A2UIComposeAudioState) -> Unit) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMillis: Long) = Unit
        override fun release() { releases++ }
    }

    @Test fun sessionDropsLateStatesAndReleasesExactlyOnce() {
        val backend = Fake()
        val session = A2UIComposeAudioSession(backend)
        val states = mutableListOf<A2UIComposeAudioState>()
        session.deliver(A2UIComposeAudioState(prepared = true), states::add)
        session.close(); session.close()
        session.deliver(A2UIComposeAudioState(playing = true), states::add)
        assertEquals(1, backend.releases)
        assertEquals(1, states.size)
    }

    @Test fun releasedSessionCannotDeliverIntoNewMount() {
        val old = A2UIComposeAudioSession(Fake())
        val next = A2UIComposeAudioSession(Fake())
        old.close()
        var state = A2UIComposeAudioState()
        next.deliver(A2UIComposeAudioState(prepared = true)) { state = it }
        old.deliver(A2UIComposeAudioState(error = "late")) { state = it }
        assertTrue(state.prepared)
        assertNull(state.error)
        next.close()
    }

    @Test fun explicitRegistrationValidatesSourcesWithoutCreatingEngine() {
        var engines = 0
        val registry = A2UIComposeRegistry.Builder().standardComponents().audioComponent { engines++; Fake() }.build()
        val entry = registry.entry(OFFICIAL_BASIC_CATALOG_ID, "AudioPlayer")
        assertTrue(entry.validate(mapOf("url" to "https://example.com/audio.mp3"), com.tencent.kuikly.a2ui.theme.A2UIThemeResolver()).isEmpty())
        assertEquals(0, engines)
        assertFailsWith<IllegalArgumentException> { entry.validate(mapOf("url" to "javascript:evil"), com.tencent.kuikly.a2ui.theme.A2UIThemeResolver()) }
        assertTrue(entry.validate(emptyMap(), com.tencent.kuikly.a2ui.theme.A2UIThemeResolver()).single().contains("waiting"))
        assertFalse(OFFICIAL_BASIC_CATALOG_ID to "AudioPlayer" in A2UIComposeRegistry.Builder().standardComponents().build().entries)
    }

    @Test fun audioSourceValidationDoesNotPermitDangerousOrAmbiguousUris() {
        assertNull(audioUrl(null)); assertNull(audioUrl(""))
        assertEquals("file:///tmp/audio.mp3", audioUrl("file:///tmp/audio.mp3"))
        for (value in listOf("javascript:x", "data:audio/x", "https://", "https://user@example.com", "https://example.com\n", " file:///tmp/a"))
            assertFailsWith<IllegalArgumentException>(value) { audioUrl(value) }
    }
}
