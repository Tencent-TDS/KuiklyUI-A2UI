package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class A2UIComposeThemeParityTest {
    @AfterTest fun restore() { A2UIComposeDemoHost.configureTheme(A2UIThemeDefaults.JSON, "light") }

    @Test fun defaultsAreInheritedAndControllerOverridesRemainLocal() {
        A2UIComposeDemoHost.configureTheme(A2UIThemeDefaults.JSON, "light")
        val registry = A2UIComposeRegistry.Builder().standardComponents().build()
        val first = A2UIComposeController(registry, { 0L }, { it() })
        val second = A2UIComposeController(registry, { 0L }, { it() })
        try {
            A2UIComposeDemoHost.configure(first)
            A2UIComposeDemoHost.configure(second)
            assertEquals(0, first.runtime.theme.overrideCount)
            assertEquals(0, second.runtime.theme.overrideCount)
            first.runtime.setTheme("{\"shape\":{\"card_padding\":27}}")
            val tokens = A2UIThemeDefaults.JSON.replace("\"card_padding\": 12", "\"card_padding\": 19")
            A2UIComposeDemoHost.setDefaultTheme(tokens)
            assertEquals(27f, first.runtime.theme.shape("card_padding"))
            assertEquals(A2UITheme.globalResolver.shape("card_padding"), second.runtime.theme.shape("card_padding"))
            first.runtime.clearTheme()
            assertEquals(second.runtime.theme.shape("card_padding"), first.runtime.theme.shape("card_padding"))
            A2UIComposeDemoHost.setColorMode("dark")
            assertEquals("dark", A2UITheme.mode)
            assertEquals("dark", A2UIComposeDemoHost.colorMode)
            val previous = A2UIComposeDemoHost.themeTokens
            assertFailsWith<IllegalArgumentException> { A2UIComposeDemoHost.setDefaultTheme("{}") }
            assertEquals(previous, A2UIComposeDemoHost.themeTokens)
        } finally { first.close(); second.close() }
    }
}
