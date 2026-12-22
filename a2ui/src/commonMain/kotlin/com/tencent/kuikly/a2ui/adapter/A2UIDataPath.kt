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

internal object A2UIDataPath {
    /** Canonical A2UI 1.0 pointer; root-relative internal keys use the root scope. */
    fun normalizePath(path: String): String {
        if (path.isEmpty() || path == ".") return "/"
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return "/"
        return segments.joinToString(separator = "/", prefix = "/") {
            encodeSegment(decodeSegment(it))
        }
    }

    /** Resolve relative bindings against their template scope, preserving absolute bindings. */
    fun resolveScopedPath(path: String, scopePath: String = ""): String {
        if (path.startsWith('/')) return normalizePath(path)
        val scope = normalizePath(scopePath)
        if (path.isEmpty() || path == ".") return scope
        return normalizePath("${scope.removeSuffix("/")}/$path")
    }

    /** Only `/` separates segments; dots and brackets are ordinary key characters. */
    fun parsePathSegments(path: String): List<String> {
        val normalized = normalizePath(path)
        if (normalized == "/") return emptyList()
        return normalized.substring(1).split('/').map { decodeSegment(it) }
    }

    /** Resolve pointers by container type, without exact flattened-key precedence. */
    fun resolveNestedDataPath(dataModel: Map<String, Any?>, key: String): Any? {
        var current: Any? = dataModel
        for (segment in parsePathSegments(key)) {
            current = when (val container = current) {
                is Map<*, *> -> container[segment]
                is List<*> -> container.getOrNull(arrayIndex(segment) ?: return null)
                else -> return null
            }
        }
        return current
    }

    /**
     * Replace the selected value, creating absent containers but preserving existing types.
     * Null removes object keys. Array deletion keeps indices stable using a null placeholder,
     * since Kotlin Lists cannot represent the undefined slots used by the reference renderer.
     * Root replacement must be an object (or null to clear) because this API owns a Map root.
     */
    @Suppress("UNCHECKED_CAST")
    fun setNestedDataPath(dataModel: MutableMap<String, Any?>, key: String, value: Any?) {
        val segments = parsePathSegments(key)
        if (segments.isEmpty()) {
            require(value == null || value is Map<*, *>) {
                "The data model root must be an object or null"
            }
            val replacement = if (value == null) emptyMap() else {
                require((value as Map<*, *>).keys.all { it is String }) {
                    "Data model object keys must be strings"
                }
                (value as Map<String, Any?>).toMap()
            }
            dataModel.clear()
            dataModel.putAll(replacement)
            return
        }
        val replacement = updateContainer(dataModel, segments, 0, value) as Map<String, Any?>
        if (replacement !== dataModel) {
            dataModel.clear()
            dataModel.putAll(replacement)
        }
    }

    /** Decoded root key for internal dependency tracking; the root uses the empty key. */
    fun getRootDataKey(key: String): String = parsePathSegments(key).firstOrNull() ?: ""

    private fun decodeSegment(segment: String): String {
        val decoded = StringBuilder()
        var index = 0
        while (index < segment.length) {
            val character = segment[index++]
            if (character != '~') {
                decoded.append(character)
                continue
            }
            require(index < segment.length) { "Invalid JSON Pointer escape in '$segment'" }
            decoded.append(when (segment[index++]) {
                '0' -> '~'
                '1' -> '/'
                else -> throw IllegalArgumentException("Invalid JSON Pointer escape in '$segment'")
            })
        }
        return decoded.toString()
    }

    private fun encodeSegment(segment: String): String = segment.replace("~", "~0").replace("/", "~1")

    private fun arrayIndex(segment: String): Int? {
        if (segment.isEmpty() || (segment.length > 1 && segment[0] == '0')) return null
        if (segment.any { it !in '0'..'9' }) return null
        return segment.toIntOrNull()?.takeIf { it < Int.MAX_VALUE }
    }

    @Suppress("UNCHECKED_CAST")
    private fun updateContainer(container: Any?, segments: List<String>, depth: Int, value: Any?): Any? {
        val segment = segments[depth]
        val leaf = depth == segments.lastIndex
        val current = container ?: if (value == null) return null else {
            if (arrayIndex(segment) != null) emptyList<Any?>() else emptyMap<String, Any?>()
        }
        return when (current) {
            is Map<*, *> -> {
                require(current.keys.all { it is String }) { "Data model object keys must be strings" }
                val map = current as Map<String, Any?>
                if (leaf) {
                    if (value == null && !map.containsKey(segment)) return current
                    map.toMutableMap().apply {
                        if (value == null) remove(segment) else put(segment, value)
                    }
                } else {
                    val child = map[segment]
                    val updated = updateContainer(child, segments, depth + 1, value)
                    if (updated === child) return current
                    map.toMutableMap().apply { put(segment, updated) }
                }
            }
            is List<*> -> {
                val index = arrayIndex(segment)
                    ?: throw IllegalArgumentException("Invalid array index '$segment'")
                if (value == null && index >= current.size) return current
                val child = current.getOrNull(index)
                val updated = if (leaf) value else updateContainer(child, segments, depth + 1, value)
                if (value == null && updated === child) return current
                current.toMutableList().apply {
                    while (size <= index) add(null)
                    this[index] = updated
                }
            }
            else -> {
                if (value == null) return current
                throw IllegalArgumentException("Cannot traverse primitive data at '$segment'")
            }
        }
    }
}
