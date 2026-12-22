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

package com.tencent.kuikly.a2ui.protocol

/**
 * Reserved A2UI 1.0 mixin keys.
 * ChildList.path and updateDataModel.path remain ordinary protocol fields.
 * Version parameters are retained for source compatibility.
 */
object ProtocolKeys {

    fun path(v: A2UIProtocolVersion): String = AT_PATH

    fun call(v: A2UIProtocolVersion): String = AT_CALL

    fun accessibility(v: A2UIProtocolVersion): String = AT_ACCESSIBILITY

    fun checks(v: A2UIProtocolVersion): String = AT_CHECKS

    /** Optional free-form metadata envelope. v1.0 only. */
    const val META: String = "@metadata"

    /** Per-component catalog override. v1.0 only. */
    const val CATALOG_ID: String = "@catalogId"

    /** Reserved key that resolves to the current loop index inside a
     *  ChildList template. v1.0 only. */
    const val INDEX: String = "@index"

    // ----- String literals (exposed for grep-ability and tests) -----

    const val AT_PATH: String = "@path"
    const val AT_CALL: String = "@call"
    const val AT_ACCESSIBILITY: String = "@accessibility"
    const val AT_CHECKS: String = "@checks"

    /**
     * The exhaustive set of `@`-prefixed reserved keys recognised by v1.0.
     * Strict-mode parsing uses this to reject unknown `@foo` keys at the
     * root of a dynamic value.
     */
    val RESERVED_AT_KEYS: Set<String> = setOf(
        AT_PATH,
        AT_CALL,
        AT_ACCESSIBILITY,
        AT_CHECKS,
        META,
        CATALOG_ID,
        INDEX,
    )

    /**
     * Convert a user-escaped key into its literal form.
     *
     * In v1.0 a key that must render as a literal `@xxx` string (i.e. NOT be
     * interpreted as a reserved directive) is escaped by doubling the leading
     * `@`, so the wire value `"@@path"` means "a map key whose literal name
     * is `@path`". This helper strips exactly one leading `@` when it detects
     * the double-at escape sequence; all other inputs are returned unchanged.
     *
     * Examples:
     * - `unescapeAtKey("@@path")` -> `"@path"`
     * - `unescapeAtKey("@@@foo")` -> `"@@foo"`
     * - `unescapeAtKey("@path")`  -> `"@path"` (reserved, not touched here)
     * - `unescapeAtKey("foo")`    -> `"foo"`
     */
    fun unescapeAtKey(key: String): String =
        if (key.startsWith("@@")) key.substring(1) else key

    /**
     * Whether [key] is an `@`-prefixed key that v1.0 reserves for protocol
     * directives (as opposed to a user-escaped literal like `"@@foo"` or a
     * plain property name).
     */
    fun isReservedAtKey(key: String): Boolean =
        key.startsWith("@") && !key.startsWith("@@") && key in RESERVED_AT_KEYS

    /**
     * Whether [key] starts with a single `@` but is NOT one of the recognised
     * reserved keys. Strict v1.0 mode should reject such keys at parse time;
     * lenient mode may surface them as warnings.
     */
    fun isUnknownAtKey(key: String): Boolean =
        key.startsWith("@") && !key.startsWith("@@") && key !in RESERVED_AT_KEYS
}
