package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.iosAudioComponent

actual object A2UIComposeDemoPlatform {
    var localImageSource: ((String) -> String?)? = null
    private val httpImages by lazy { com.tencent.kuikly.a2ui.compose.iosImageSourceLoader() }
    private val images = com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader { url ->
        if (url.startsWith("assets://") || url.startsWith("data:image/")) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                requireNotNull(localImageSource?.invoke(url)) { "Invalid or unavailable local Compose image: $url" }
            }
        } else httpImages.load(url)
    }
    actual fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader? = images

    actual fun registerAudio(builder: A2UIComposeRegistry.Builder) {
        builder.iosAudioComponent(manageAudioSession = true)
        builder.register("demo_custom_catalog_v1_0.json", "A2UIWeb") { ComposeIosWeb(it) }
    }
}
