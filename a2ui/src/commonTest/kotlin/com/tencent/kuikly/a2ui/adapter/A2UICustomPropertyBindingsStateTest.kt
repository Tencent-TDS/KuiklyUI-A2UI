package com.tencent.kuikly.a2ui.adapter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UICustomPropertyBindingsStateTest {
    @Test fun tokensFollowInstancePathAndTypeRatherThanViewTagsAlone() {
        val state = A2UICustomPropertyBindings()
        val spec = mapOf("value" to A2UICustomPropertyBindingSpec("/form/name", "string"))
        state.replace(7, "editor", spec)
        val token = state.tokens(7).getValue("value")
        assertNotNull(state.resolve(7, "value", token, "new"))
        state.replace(7, "editor", spec)
        assertEquals(token, state.tokens(7)["value"])
        val renewed = state.renew(7).getValue("value")
        assertNotEquals(token, renewed)
        assertNull(state.resolve(7, "value", token, "late"))
        assertEquals("/form/name", assertNotNull(state.resolve(7, "value", renewed, "current")).path)
        state.replace(7, "editor", mapOf("value" to A2UICustomPropertyBindingSpec("/form/other", "string")))
        assertNotEquals(token, state.tokens(7)["value"])
        assertNull(state.resolve(7, "value", token, "late"))
        val changed = state.tokens(7).getValue("value")
        state.replace(7, "other-instance", spec)
        assertNotEquals(changed, state.tokens(7)["value"])
        state.replace(7, "other-instance", emptyMap())
        assertTrue(state.tokens(7).isEmpty())
        assertNull(state.resolve(7, "value", changed, "late"))
        state.replace(7, "editor", spec)
        val beforeReset = state.tokens(7).getValue("value")
        state.reset()
        state.replace(7, "editor", spec)
        assertNotEquals(beforeReset, state.tokens(7)["value"])
    }

    @Test fun rejectsStringifiedTypesAndNonJsonValues() {
        val state = A2UICustomPropertyBindings()
        val specs = mapOf(
            "enabled" to A2UICustomPropertyBindingSpec("/enabled", "boolean"),
            "count" to A2UICustomPropertyBindingSpec("/count", "number"),
            "selected" to A2UICustomPropertyBindingSpec("/selected", "stringList"),
        )
        state.replace(1, "editor", specs)
        for ((property, valid) in mapOf("enabled" to false, "count" to 2.5, "selected" to listOf("a"))) {
            val token = state.tokens(1).getValue(property)
            assertNotNull(state.resolve(1, property, token, valid))
            assertNull(state.resolve(1, property, token, valid.toString()))
            assertNull(state.resolve(1, property, "stale", valid))
        }
        assertNull(state.resolve(1, "count", state.tokens(1).getValue("count"), Double.NaN))
        assertNull(state.resolve(1, "selected", state.tokens(1).getValue("selected"), listOf(1)))
        assertNotNull(state.resolve(1, "enabled", state.tokens(1).getValue("enabled"), null))
        state.release(1)
        assertTrue(state.tokens(1).isEmpty())
    }
}
