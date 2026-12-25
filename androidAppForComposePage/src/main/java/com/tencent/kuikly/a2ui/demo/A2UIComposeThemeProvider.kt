package com.tencent.kuikly.a2ui.demo

import com.tencent.kuikly.a2ui.demo.pages.A2UIComposeDemoHost

object A2UIComposeThemeProvider {
    val tokens: String get() = A2UIComposeDemoHost.themeTokens
    val mode: String get() = A2UIComposeDemoHost.colorMode

    fun pageData(): Map<String, Any> = mapOf("themeTokens" to tokens, "colorMode" to mode)
}
