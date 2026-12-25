package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeImageDeliveryTest {
    @Test fun cancellationDropsLateImageAndCannotReplaceNextMount() {
        val states = mutableListOf<String>()
        val old = A2UIComposeImageDelivery<String>(states::add)
        val next = A2UIComposeImageDelivery<String>(states::add)
        old.cancel(); old.cancel()
        next.deliver("new")
        old.deliver("late old painter")
        assertEquals(listOf("new"), states)
        next.cancel(); next.deliver("late next painter")
        assertEquals(listOf("new"), states)
    }
}
