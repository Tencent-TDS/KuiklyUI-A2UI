package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults

object A2UIComposeDemoHost {
    private var selectedTokens: String = A2UIThemeDefaults.JSON
    private var selectedMode: String = "light"
    val themeTokens: String get() = selectedTokens
    val colorMode: String get() = selectedMode
    var invokeFunction: ((String, String, String) -> Any?)? = null
    var iconUris: Map<String, String> = emptyMap()

    fun setDefaultTheme(tokens: String) {
        A2UITheme.setDefaultTheme(tokens)
        selectedTokens = tokens
    }

    fun setColorMode(mode: String) {
        A2UITheme.setColorMode(mode)
        selectedMode = mode
    }

    fun configureTheme(tokens: String = themeTokens, mode: String = colorMode) {
        setDefaultTheme(tokens)
        setColorMode(mode)
    }

    fun configure(controller: A2UIComposeController) {
        com.tencent.kuikly.a2ui.adapter.A2UIIconRegistry.registerIcons(iconUris)
        controller.runtime.customFunctionInvoker = invokeFunction
    }
}
