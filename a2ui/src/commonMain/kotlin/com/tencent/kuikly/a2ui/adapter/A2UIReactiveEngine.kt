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

internal data class A2UIImpactSet(
    val components: Set<String>,
    val checks: Set<String>,
)

/** Owns subscriptions, not data, expressions, tags or rendering. */
internal class A2UIReactiveEngine {
    private val functionReads = mutableMapOf<String, MutableSet<String>>()
    private val pathReads = mutableMapOf<String, MutableSet<String>>()
    private val checkReads = mutableMapOf<String, MutableSet<String>>()
    private val rules = mutableMapOf<String, List<Map<String, Any?>>>()

    fun functionDependents(key: String): Set<String> = functionReads[A2UIDataPath.resolveScopedPath(key)]?.toSet() ?: emptySet()
    fun pathDependents(key: String): Set<String> = pathReads[A2UIDataPath.resolveScopedPath(key)]?.toSet() ?: emptySet()
    fun checksDependents(key: String): Set<String> = checkReads[A2UIDataPath.resolveScopedPath(key)]?.toSet() ?: emptySet()
    fun hasChecks(id: String): Boolean = rules.containsKey(id)
    fun checksFor(id: String): List<Map<String, Any?>> = rules[id] ?: emptyList()

    fun registerPath(id: String, key: String) {
        pathReads.getOrPut(A2UIDataPath.resolveScopedPath(key)) { mutableSetOf() }.add(id)
    }

    fun registerFunction(id: String, key: String) {
        functionReads.getOrPut(A2UIDataPath.resolveScopedPath(key)) { mutableSetOf() }.add(id)
    }

    fun registerChecks(id: String, checks: List<*>, paths: Set<String>) {
        val validRules = checks.filterIsInstance<Map<*, *>>().map {
            @Suppress("UNCHECKED_CAST")
            it as Map<String, Any?>
        }
        if (validRules.isEmpty()) return
        rules[id] = validRules
        for (path in paths) {
            checkReads.getOrPut(A2UIDataPath.resolveScopedPath(path)) { mutableSetOf() }.add(id)
        }
    }

    fun impact(change: A2UIDataChange, excludedPathComponents: Set<String> = emptySet()): A2UIImpactSet {
        if (change.origin == A2UIUpdateOrigin.FUNCTION) {
            val components = (functionReads.values.flatten() + pathReads.values.flatten()).filterNot { it.startsWith("__childlist__") }.toSet()
            return A2UIImpactSet(components, rules.keys.toSet())
        }
        val affected = linkedSetOf<String>()
        val checked = linkedSetOf<String>()
        for (key in change.paths) {
            val changed = A2UIDataPath.resolveScopedPath(key)
            fun overlaps(read: String): Boolean {
                val path = A2UIDataPath.resolveScopedPath(read)
                return changed == "/" || path == "/" || path == changed ||
                    path.startsWith("$changed/") || changed.startsWith("$path/")
            }
            functionReads.filterKeys(::overlaps).values.forEach { affected.addAll(it) }
            pathReads.filterKeys(::overlaps).values.forEach { ids ->
                affected.addAll(ids.filterNot { it.startsWith("__childlist__") || it in excludedPathComponents })
            }
            checkReads.filterKeys(::overlaps).values.forEach { checked.addAll(it) }
        }
        checked.addAll(affected.filter(::hasChecks))
        return A2UIImpactSet(affected, checked)
    }

    fun release(id: String) {
        functionReads.values.forEach { it.remove(id) }
        pathReads.values.forEach { it.remove(id) }
        checkReads.values.forEach { it.remove(id) }
        rules.remove(id)
        functionReads.keys.filter { functionReads[it].isNullOrEmpty() }.forEach(functionReads::remove)
        pathReads.keys.filter { pathReads[it].isNullOrEmpty() }.forEach(pathReads::remove)
        checkReads.keys.filter { checkReads[it].isNullOrEmpty() }.forEach(checkReads::remove)
    }

    fun reset() {
        functionReads.clear()
        pathReads.clear()
        rules.clear()
        checkReads.clear()
    }
}
