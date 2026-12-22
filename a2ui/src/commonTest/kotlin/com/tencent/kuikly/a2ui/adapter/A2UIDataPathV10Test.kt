/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class A2UIDataPathV10Test {
    @Test
    fun normalizationUsesOnlySlashSeparators() {
        for (path in listOf("", ".", "/", "///")) {
            assertEquals("/", A2UIDataPath.normalizePath(path))
            assertEquals(emptyList(), A2UIDataPath.parsePathSegments(path))
            assertEquals("", A2UIDataPath.getRootDataKey(path))
        }
        assertEquals("/users/0/name", A2UIDataPath.normalizePath("//users///0/name//"))
        assertEquals("/users/0/name", A2UIDataPath.normalizePath("users/0/name"))
        assertEquals(listOf("chart.items[0].label"), A2UIDataPath.parsePathSegments("chart.items[0].label"))
        assertEquals(listOf("a", "b[unclosed"), A2UIDataPath.parsePathSegments("a/b[unclosed"))
        assertEquals(listOf("."), A2UIDataPath.parsePathSegments("/."))
        assertEquals(listOf("a", ".", ".."), A2UIDataPath.parsePathSegments("a/./.."))
    }

    @Test
    fun relativeBindingsResolveAgainstTemplateScopes() {
        assertEquals("/users/2/name", A2UIDataPath.resolveScopedPath("name", "//users//2/"))
        assertEquals("/users/2/address/city", A2UIDataPath.resolveScopedPath("address//city/", "users/2"))
        assertEquals("/company", A2UIDataPath.resolveScopedPath("/company", "/users/2"))
        assertEquals("/company", A2UIDataPath.resolveScopedPath("/company", "/bad~escape"))
        assertEquals("/name", A2UIDataPath.resolveScopedPath("name"))
        for (path in listOf("", ".")) {
            assertEquals("/", A2UIDataPath.resolveScopedPath(path))
            assertEquals("/users/2", A2UIDataPath.resolveScopedPath(path, "//users/2//"))
        }
        assertEquals("/users/2/a.b[0]", A2UIDataPath.resolveScopedPath("a.b[0]", "/users/2"))
        assertEquals("/a~1b/0/~0name", A2UIDataPath.resolveScopedPath("~0name", "/a~1b/0"))
    }

    @Test
    fun pointerEscapesDecodeExactlyOnce() {
        assertEquals(listOf("a/b", "~", "~1", "/0", "~01"),
            A2UIDataPath.parsePathSegments("/a~1b/~0/~01/~10/~001"))
        assertEquals("/a~1b/~01", A2UIDataPath.normalizePath("//a~1b///~01/"))
        assertEquals("a/b", A2UIDataPath.getRootDataKey("/a~1b/name"))
        val model = mutableMapOf<String, Any?>()
        A2UIDataPath.setNestedDataPath(model, "/a~1b/~01", "escaped")
        assertEquals(mapOf<String, Any?>("a/b" to mapOf("~1" to "escaped")), model)
        assertEquals("escaped", A2UIDataPath.resolveNestedDataPath(model, "/a~1b/~01"))
        A2UIDataPath.setNestedDataPath(model, "/a~1b/~01", null)
        assertEquals(mapOf<String, Any?>("a/b" to emptyMap<String, Any?>()), model)
    }

    @Test
    fun malformedEscapesAreRejectedConsistentlyBeforeWrites() {
        val model = mutableMapOf<String, Any?>("keep" to "value")
        for (path in listOf("/bad~", "/bad~2", "/bad~~0", "/good/bad~x")) {
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.normalizePath(path) }
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.parsePathSegments(path) }
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.getRootDataKey(path) }
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.resolveScopedPath(path) }
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.resolveNestedDataPath(model, path) }
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.setNestedDataPath(model, path, "new") }
        }
        assertFailsWith<IllegalArgumentException> { A2UIDataPath.resolveScopedPath("name", "/bad~2") }
        assertEquals(mapOf<String, Any?>("keep" to "value"), model)
    }

    @Test
    fun dottedAndBracketedKeysAreLiteralNotFlattenedPaths() {
        val model = mutableMapOf<String, Any?>(
            "chart" to mapOf("items" to listOf(mapOf("label" to "nested"))),
        )
        assertNull(A2UIDataPath.resolveNestedDataPath(model, "chart.items[0].label"))
        A2UIDataPath.setNestedDataPath(model, "chart.items[0].label", "literal")
        assertEquals("literal", A2UIDataPath.resolveNestedDataPath(model, "/chart.items[0].label"))
        assertEquals("nested", A2UIDataPath.resolveNestedDataPath(model, "/chart/items/0/label"))
        assertEquals("chart.items[0].label", A2UIDataPath.getRootDataKey("chart.items[0].label"))
        A2UIDataPath.setNestedDataPath(model, "/chart.items[0].label", null)
        assertFalse(model.containsKey("chart.items[0].label"))
        assertEquals("nested", A2UIDataPath.resolveNestedDataPath(model, "/chart/items/0/label"))
    }

    @Test
    fun slashSeparatedPathsNeverPreferExactRootKeys() {
        val model = mutableMapOf<String, Any?>(
            "user/name" to "literal",
            "user" to mapOf("name" to "nested"),
        )
        assertEquals("nested", A2UIDataPath.resolveNestedDataPath(model, "user/name"))
        assertEquals("literal", A2UIDataPath.resolveNestedDataPath(model, "/user~1name"))
        A2UIDataPath.setNestedDataPath(model, "user/name", "updated")
        assertEquals("updated", A2UIDataPath.resolveNestedDataPath(model, "/user/name"))
        assertEquals("literal", model["user/name"])
    }

    @Test
    fun existingMapsKeepNumericObjectKeysAndSiblings() {
        val original = mapOf<String, Any?>("0" to mapOf("name" to "old"), "other" to true)
        val model = mutableMapOf<String, Any?>("records" to original)
        A2UIDataPath.setNestedDataPath(model, "/records/0/name", "new")
        for (key in listOf("01", "-1", "+1", "2147483648")) {
            A2UIDataPath.setNestedDataPath(model, "/records/$key", key)
            assertEquals(key, A2UIDataPath.resolveNestedDataPath(model, "/records/$key"))
        }
        assertTrue(model["records"] is Map<*, *>)
        assertEquals("new", A2UIDataPath.resolveNestedDataPath(model, "/records/0/name"))
        assertEquals(true, A2UIDataPath.resolveNestedDataPath(model, "/records/other"))
        assertEquals("old", (original["0"] as Map<*, *>)["name"])
        A2UIDataPath.setNestedDataPath(model, "/records/0", null)
        assertFalse((model["records"] as Map<*, *>).containsKey("0"))
    }

    @Test
    fun missingPathsCreateMapsAndIndexableArrays() {
        val model = mutableMapOf<String, Any?>()
        A2UIDataPath.setNestedDataPath(model, "users/2/name", "third")
        A2UIDataPath.setNestedDataPath(model, "/settings/display/theme", "dark")
        assertEquals(listOf(null, null, mapOf("name" to "third")), model["users"])
        assertEquals("third", A2UIDataPath.resolveNestedDataPath(model, "/users/2/name"))
        assertEquals("dark", A2UIDataPath.resolveNestedDataPath(model, "settings/display/theme"))
        assertEquals("users", A2UIDataPath.getRootDataKey("//users/2/name/"))
    }

    @Test
    fun existingArraysRequireCanonicalNonNegativeIndices() {
        val model = mutableMapOf<String, Any?>("items" to listOf("first", "second"))
        for (index in listOf("01", "-1", "+1", "1.0", "-", "[1]", "2147483648", "١")) {
            assertNull(A2UIDataPath.resolveNestedDataPath(model, "/items/$index"))
            assertFailsWith<IllegalArgumentException> {
                A2UIDataPath.setNestedDataPath(model, "/items/$index", "invalid")
            }
            assertEquals(listOf("first", "second"), model["items"])
        }
        A2UIDataPath.setNestedDataPath(model, "/items/1", "updated")
        assertEquals(listOf("first", "updated"), model["items"])
    }

    @Test
    fun nullDeletionKeepsArrayIndicesAndNeverCreatesMissingBranches() {
        val model = mutableMapOf<String, Any?>(
            "items" to listOf("first", "second", "third"),
            "user" to mapOf("name" to "Alice", "active" to true),
        )
        A2UIDataPath.setNestedDataPath(model, "/items/1", null)
        assertEquals(listOf("first", null, "third"), model["items"])
        assertEquals("third", A2UIDataPath.resolveNestedDataPath(model, "/items/2"))
        A2UIDataPath.setNestedDataPath(model, "/items/20/name", null)
        A2UIDataPath.setNestedDataPath(model, "/missing/20/name", null)
        assertEquals(listOf("first", null, "third"), model["items"])
        assertFalse(model.containsKey("missing"))
        A2UIDataPath.setNestedDataPath(model, "/user/name", null)
        assertEquals(mapOf("active" to true), model["user"])
    }

    @Test
    fun writesCopyReadOnlyContainersWithoutChangingTheirShape() {
        val originalItem = mapOf("name" to "old", "keep" to true)
        val originalItems = listOf(originalItem)
        val model = mutableMapOf<String, Any?>("items" to originalItems)
        A2UIDataPath.setNestedDataPath(model, "/items/0/name", "new")
        assertEquals("new", A2UIDataPath.resolveNestedDataPath(model, "/items/0/name"))
        assertEquals(true, A2UIDataPath.resolveNestedDataPath(model, "/items/0/keep"))
        assertEquals("old", originalItem["name"])
        assertEquals(listOf(originalItem), originalItems)
        assertTrue(model["items"] is List<*>)
    }

    @Test
    fun invalidWritesDoNotReplaceContainersOrPartiallyMutateTheModel() {
        val original = mapOf("name" to "scalar")
        val model = mutableMapOf<String, Any?>("user" to original, "items" to listOf("scalar"))
        assertFailsWith<IllegalArgumentException> {
            A2UIDataPath.setNestedDataPath(model, "/user/name/child", "invalid")
        }
        assertFailsWith<IllegalArgumentException> {
            A2UIDataPath.setNestedDataPath(model, "/items/name", "invalid")
        }
        assertSame(original, model["user"])
        assertEquals(listOf("scalar"), model["items"])
    }

    @Test
    fun rootReadsAndWritesReplaceTheWholeObjectAndPreserveRootIdentity() {
        val model = mutableMapOf<String, Any?>("old" to 1)
        for (path in listOf("/", "", ".", "///")) {
            assertSame(model, A2UIDataPath.resolveNestedDataPath(model, path))
            A2UIDataPath.setNestedDataPath(model, path, mapOf("new" to path))
            assertEquals(mapOf<String, Any?>("new" to path), model)
        }
        A2UIDataPath.setNestedDataPath(model, "/", model)
        assertEquals(mapOf<String, Any?>("new" to "///"), model)
        for (value in listOf<Any?>(listOf(1), "invalid", 1, true, mapOf(1 to "invalid"))) {
            assertFailsWith<IllegalArgumentException> { A2UIDataPath.setNestedDataPath(model, "/", value) }
            assertEquals(mapOf<String, Any?>("new" to "///"), model)
        }
        A2UIDataPath.setNestedDataPath(model, "/", null)
        assertTrue(model.isEmpty())
    }

    @Test
    fun scopedPointersReadAndWriteTheSelectedTemplateItem() {
        val model = mutableMapOf<String, Any?>(
            "users" to listOf(mapOf("name" to "Alice"), mapOf("name" to "Bob")),
            "company" to "Acme",
        )
        val path = A2UIDataPath.resolveScopedPath("name", "/users/1")
        assertEquals("Bob", A2UIDataPath.resolveNestedDataPath(model, path))
        A2UIDataPath.setNestedDataPath(model, path, "Bobby")
        assertEquals("Alice", A2UIDataPath.resolveNestedDataPath(model, "/users/0/name"))
        assertEquals("Bobby", A2UIDataPath.resolveNestedDataPath(model, path))
        assertEquals("Acme", A2UIDataPath.resolveNestedDataPath(model,
            A2UIDataPath.resolveScopedPath("/company", "/users/1")))
    }
}
