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
 * Supported A2UI wire protocol version.
 * Every wire envelope must explicitly declare the exact string `"1.0"`.
 * Internal defaults do not substitute for a missing wire version.
 */
enum class A2UIProtocolVersion(val wireValue: String) {
    V1_0("1.0");

    /**
     * Whether this version uses the v1.0 `@`-prefixed mixin key convention
     * (`@path`, `@call`, `@accessibility`, `@checks`, ...).
     */
    val usesAtPrefixedKeys: Boolean
        get() = true

    companion object {
        /** Default for internal configuration, never for incoming envelopes. */
        val DEFAULT_VERSION: A2UIProtocolVersion = V1_0

        /** Reject missing, malformed or unsupported wire versions. */
        fun detectVersion(map: Map<String, Any?>?): A2UIProtocolVersion {
            require(map?.get("version") == V1_0.wireValue) {
                "A2UI envelope requires version=\"1.0\""
            }
            return V1_0
        }

        /** Resolve an explicitly supplied configuration version without aliases. */
        fun fromWireString(value: String?): A2UIProtocolVersion =
            detectVersion(mapOf("version" to value))
    }
}

/**
 * Centralised holder for protocol-wide defaults. Kept as a dedicated object so
 * callers can reference `A2UIProtocolDefaults.DEFAULT_VERSION` without pulling
 * in the enum's companion directly, which keeps call-sites easier to grep.
 */
object A2UIProtocolDefaults {
    val DEFAULT_VERSION: A2UIProtocolVersion = A2UIProtocolVersion.DEFAULT_VERSION

    /**
     * Default value for the strict-mode switch applied to v1.0 streams. The
     * Kuikly A2UI stack opts into strict mode out of the box so that any
     * non-conformant v1.0 payload fails fast during development.
     */
    const val STRICT_V10_BY_DEFAULT: Boolean = true
}
