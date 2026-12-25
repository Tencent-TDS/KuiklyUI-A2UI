package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry

expect object A2UIComposeDemoPlatform {
    fun registerAudio(builder: A2UIComposeRegistry.Builder)
    fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader?
}
