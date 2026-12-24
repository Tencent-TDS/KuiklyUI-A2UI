package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults

object A2UIComposeDemoHost {
    var themeTokens: String = A2UIThemeDefaults.JSON
    var colorMode: String = "light"
    var invokeFunction: ((String, String, String) -> Any?)? = null
    var iconUris: Map<String, String> = emptyMap()

    fun configure(controller: A2UIComposeController) {
        A2UITheme.setDefaultTheme(themeTokens)
        A2UITheme.setColorMode(colorMode)
        com.tencent.kuikly.a2ui.adapter.A2UIIconRegistry.registerIcons(iconUris)
        controller.runtime.customFunctionInvoker = invokeFunction
    }
}
