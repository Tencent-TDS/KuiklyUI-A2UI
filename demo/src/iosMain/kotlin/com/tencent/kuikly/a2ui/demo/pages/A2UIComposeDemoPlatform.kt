package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.iosAudioComponent

actual object A2UIComposeDemoPlatform {
    actual fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader? = com.tencent.kuikly.a2ui.compose.iosImageSourceLoader()

    actual fun registerAudio(builder: A2UIComposeRegistry.Builder) {
        builder.iosAudioComponent(manageAudioSession = true)
    }
}
