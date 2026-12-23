package com.tencent.kuikly.a2ui.runtime

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class A2UIDataPointerTest {
    @Test fun relativePointersUseTemplateScopeAndAbsolutePointersDoNot() {
        assertEquals("/items/2/name", A2UIDataPointer.resolve("name", "/items/2"))
        assertEquals("/shared/name", A2UIDataPointer.resolve("/shared/name", "/items/2"))
        assertEquals("/items/2", A2UIDataPointer.resolve(".", "/items/2"))
        assertEquals("/", A2UIDataPointer.resolve("", ""))
        assertEquals("/items/2/name", A2UIDataPointer.resolve("name", "//items//2/"))
    }

    @Test fun pointerEscapingAndLiteralDotsArePreserved() {
        assertEquals(listOf("a/b", "~key", "nested.name", "items[0]"), A2UIDataPointer.segments("/a~1b/~0key/nested.name/items[0]"))
        assertEquals("/a~1b/~0key", A2UIDataPointer.normalize("//a~1b//~0key/"))
        assertEquals(emptyList(), A2UIDataPointer.segments("/"))
        assertEquals("/items/2/../name", A2UIDataPointer.resolve("../name", "/items/2"))
    }

    @Test fun invalidEscapesKeepExplicitErrors() {
        assertEquals("Invalid JSON Pointer escape in 'bad~2'", assertFailsWith<IllegalArgumentException> { A2UIDataPointer.normalize("/bad~2") }.message)
        assertEquals("Invalid JSON Pointer escape in 'bad~'", assertFailsWith<IllegalArgumentException> { A2UIDataPointer.segments("/bad~") }.message)
    }
}
