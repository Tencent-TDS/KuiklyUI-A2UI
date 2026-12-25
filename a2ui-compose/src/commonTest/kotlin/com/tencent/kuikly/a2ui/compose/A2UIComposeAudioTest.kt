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
        val states = mutableListOf<A2UIComposeAudioState>()
        val session = A2UIComposeAudioSession(states::add)
        session.begin({ backend }, "https://example.com/a") { it() }
        session.deliver(A2UIComposeAudioState(prepared = true))
        session.close(); session.close()
        session.deliver(A2UIComposeAudioState(playing = true))
        assertEquals(1, backend.releases)
        assertEquals(1, states.size)
    }

    @Test fun releasedSessionCannotDeliverIntoNewMount() {
        var state = A2UIComposeAudioState()
        val old = A2UIComposeAudioSession { state = it }
        val next = A2UIComposeAudioSession { state = it }
        old.close()
        next.deliver(A2UIComposeAudioState(prepared = true))
        old.deliver(A2UIComposeAudioState(error = "late"))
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
