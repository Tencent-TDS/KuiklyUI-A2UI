package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import kotlin.test.Test
import kotlin.test.assertEquals

class A2UIComposeInputModeTest {
    @Test fun standardVariantsMapToPublishedKeyboardTypes() {
        mapOf("number" to KeyboardType.Number, "email" to KeyboardType.Email,
            "phone" to KeyboardType.Phone, "obscured" to KeyboardType.Password,
            "shortText" to KeyboardType.Text, "longText" to KeyboardType.Text).forEach { (variant, expected) ->
            assertEquals(expected, A2UIComposeInputMode.keyboardType(variant))
        }
        assertEquals(KeyboardType.Text, A2UIComposeInputMode.keyboardType(null))
    }
}
