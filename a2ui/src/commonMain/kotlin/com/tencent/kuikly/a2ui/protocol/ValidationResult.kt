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
 * Structured outcome of a component-level validation run.
 *
 * Per-component `@checks` rules are evaluated top-down. The first failing
 * rule's `message` becomes the user-visible error. The structured result
 * lets renderers:
 *
 *   * distinguish "no rules registered" from "all rules passed"
 *     (the latter is the primary driver for enabling a submit button),
 *   * surface the identifier of the failing rule for analytics /
 *     accessibility announcements,
 *   * and later attach severity / category metadata without another
 *     wire-break.
 *
 * This class is immutable by construction. Build instances via the
 * [valid] / [failure] factories rather than invoking the primary
 * constructor directly, so new optional fields can be added without
 * breaking existing call-sites.
 */
data class ValidationResult(
    /** `true` iff every registered rule passed (or no rules were registered). */
    val isValid: Boolean,
    /**
     * User-facing error message of the first failing rule, or `null` when
     * [isValid] is `true`. A non-null value is shown to the user.
     */
    val errorMessage: String?,
    /**
     * Protocol-level identifier of the first failing rule (e.g.
     * `"required"`, `"email"`, `"regex"`). `null` on success, and also
     * `null` on failure when the rule did not declare its `call` name
     * (e.g. a raw boolean condition).
     */
    val failedRuleName: String? = null,
) {
    companion object {
        /** Canonical "nothing to report" outcome. Shared singleton. */
        val VALID: ValidationResult = ValidationResult(
            isValid = true,
            errorMessage = null,
            failedRuleName = null,
        )

        /** Explicit pass — for symmetry with [failure]. */
        fun valid(): ValidationResult = VALID

        /**
         * Construct a failing [ValidationResult]. [message] is required
         * (callers should resolve the per-rule fallback text before calling
         * this factory). [ruleName] is optional for raw / inline rules.
         */
        fun failure(message: String, ruleName: String? = null): ValidationResult =
            ValidationResult(
                isValid = false,
                errorMessage = message,
                failedRuleName = ruleName,
            )
    }
}
