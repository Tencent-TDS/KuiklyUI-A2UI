package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry

actual object A2UIComposeDemoPlatform {
    actual fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader? = null

    actual fun registerAudio(builder: A2UIComposeRegistry.Builder) = Unit
}
