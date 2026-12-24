package com.tencent.kuikly.a2ui.demo.pages

import android.content.Context
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.compose.androidAudioComponent

actual object A2UIComposeDemoPlatform {
    actual fun imageLoader(): com.tencent.kuikly.a2ui.compose.A2UIComposeImageSourceLoader? = com.tencent.kuikly.a2ui.compose.androidImageSourceLoader()

    private var applicationContext: Context? = null

    fun attach(context: Context) {
        applicationContext = context.applicationContext
    }

    actual fun registerAudio(builder: A2UIComposeRegistry.Builder) {
        val context = applicationContext ?: return
        builder.androidAudioComponent(context, manageAudioFocus = true)
    }
}
