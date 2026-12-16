package com.tencent.kuikly.a2ui.adapter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class A2UIPropertyJsonTest {
    @Test fun preservesJsonTypesAndEscapedStrings() {
        val value = linkedMapOf<String, Any?>(
            "text" to "a\u0000\b\u000c\n\t\"\\中文",
            "selected" to listOf("first", "second"),
            "enabled" to false,
            "count" to 7L,
            "empty" to null,
        )
        assertEquals<Any?>(value, A2UIPropertyJson.parse(A2UIPropertyJson.stringify(value)))
        assertEquals(false, A2UIPropertyJson.parse("false"))
        assertEquals("true", A2UIPropertyJson.parse("\"true\""))
        assertEquals(1.25, A2UIPropertyJson.parse("1.25"))
        assertNull(A2UIPropertyJson.parse("null"))
    }

    @Test fun rejectsNonJsonInputRatherThanCoercingIt() {
        for (input in listOf("", "NaN", "Infinity", "01", "1.", "1e", "true false", "[1,]", "{\"a\":1,}",
            "{a:1}", "{\"a\" 1}", "{\"a\":1,\"a\":2}", "\"a\u0000b\"", "\"\\x\"", "[1, 2")) {
            assertFailsWith<IllegalArgumentException>(input) { A2UIPropertyJson.parse(input) }
        }
        assertFailsWith<IllegalArgumentException> { A2UIPropertyJson.stringify(Double.NaN) }
        assertFailsWith<IllegalArgumentException> { A2UIPropertyJson.stringify(mapOf(1 to "not a JSON key")) }
    }
}
