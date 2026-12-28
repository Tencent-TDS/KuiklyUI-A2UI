/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 */

// ─────────────────────────────────────────────────────────────────────────
// kuikly-path.settings.gradle.kts — resolve `kuikly.projectDir` and include
// its isolated composite build. The external checkout's active settings
// must select the same Kotlin/platform build mode as the A2UI consumer.
//
// **Contract**: after `apply(from = …)`, the following `extra`
// properties are set on `Settings`:
//
//   * `kuiklyProjectDir` — `java.io.File`, canonical path to the
//     external Kuikly checkout that contains `core/`,
//     `core-render-android/`, `compose/`, etc.
//
// **Resolution order** (first non-blank wins):
//   1. `-Pkuikly.projectDir=…` on the Gradle command line
//   2. `KUIKLY_PROJECT_DIR` environment variable
//   3. `<root>/local.properties`   → key `kuikly.projectDir`
//   4. `<root>/gradle.properties`  → key `kuikly.projectDir` (default)
// ─────────────────────────────────────────────────────────────────────────

val KEY = "kuikly.projectDir"
val ENV_KEY = "KUIKLY_PROJECT_DIR"

fun readProperty(file: java.io.File, key: String): String? {
    if (!file.exists()) return null
    val props = java.util.Properties().apply {
        java.io.FileInputStream(file).use { load(it) }
    }
    return props.getProperty(key)?.takeIf { it.isNotBlank() }
}

val fromCmdOrEnv: String? =
    (settings.startParameter.projectProperties[KEY])?.takeIf { it.isNotBlank() }
        ?: System.getenv(ENV_KEY)?.takeIf { it.isNotBlank() }

val raw: String = fromCmdOrEnv
    ?: readProperty(java.io.File(settings.rootDir, "local.properties"), KEY)
    ?: readProperty(java.io.File(settings.rootDir, "gradle.properties"), KEY)
    ?: error(
        "A2UI standalone project requires the external KuiklyUI checkout " +
            "location to be configured via '$KEY' (in local.properties or " +
            "gradle.properties) or the '$ENV_KEY' environment variable."
    )

val resolvedKuiklyDir: java.io.File = java.io.File(raw)
    .let { if (it.isAbsolute) it else java.io.File(settings.rootDir, raw) }
    .canonicalFile

require(resolvedKuiklyDir.isDirectory && java.io.File(resolvedKuiklyDir, "core").isDirectory) {
    "Configured '$KEY' does not point to a valid KuiklyUI checkout: " +
        "$resolvedKuiklyDir (expected sub-directory 'core/' not found)."
}

settings.extra["kuiklyProjectDir"] = resolvedKuiklyDir

println("[A2UI] kuikly.projectDir → $resolvedKuiklyDir")

val channelKey = "kuikly.maven.channel"
val sourceChannel = (
    settings.startParameter.projectProperties[channelKey]?.takeIf { it.isNotBlank() }
        ?: System.getenv("KUIKLY_MAVEN_CHANNEL")?.takeIf { it.isNotBlank() }
        ?: readProperty(java.io.File(settings.rootDir, "local.properties"), channelKey)
        ?: providers.gradleProperty(channelKey).orNull?.takeIf { it.isNotBlank() }
        ?: "open"
    ).trim()
require(sourceChannel == "open" || sourceChannel == "internal") {
    "kuikly.maven.channel must be 'open' or 'internal', got '$sourceChannel'"
}
val kuiklyGroup = if (sourceChannel == "internal") "com.tencent.kuikly" else "com.tencent.kuikly-open"

settings.includeBuild(resolvedKuiklyDir) {
    name = "kuikly-source"
    dependencySubstitution {
        listOf("core", "core-annotations", "core-ksp", "core-render-android", "compose").forEach { moduleName ->
            substitute(module("$kuiklyGroup:$moduleName")).using(project(":$moduleName"))
        }
    }
}
