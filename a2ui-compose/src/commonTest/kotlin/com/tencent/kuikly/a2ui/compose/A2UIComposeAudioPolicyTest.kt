package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeAudioPolicyTest {
    @Test fun permanentTransientAndDuckLossPauseButGainNeverAutoResumes() {
        for (event in listOf(-1, -2, -3)) assertTrue(audioFocusMustPause(event))
        for (event in listOf(0, 1, 2, 3, 4, -4)) assertFalse(audioFocusMustPause(event))
    }
}
