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

import org.gradle.api.Project
import org.gradle.api.publish.maven.MavenPom
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

/**
 * Build-script helpers for the KuiklyUI-A2UI repository.
 *
 * Scope (kept intentionally narrow):
 *   - [BuildPlugin]        — Gradle plugin classpath coordinates (Kotlin / AGP).
 *   - [MavenConfig]        — Maven Central publication group + credential helpers.
 *   - [Version]            — Kotlin / AGP toolchain versions consumed by [BuildPlugin].
 *   - [configureMavenCentralMetadata] / [signPublicationIfKeyPresent] /
 *     [getSensitiveProperty] — publication POM + signing helpers.
 *
 * [MavenConfig] owns channel-specific groups and repository URLs.
 * [KuiklyDep] owns upstream versions and source/artifact mode switching.
 */

object BuildPlugin {
    val kotlin by lazy {
        "org.jetbrains.kotlin:kotlin-gradle-plugin:${Version.getKotlinVersion()}"
    }

    val android by lazy {
        "com.android.tools.build:gradle:${Version.getAGPVersion()}"
    }
}

object MavenConfig {
    const val GROUP = "com.tencent.kuikly-open"
    const val A2UI_GROUP = "com.tencent.kuikly-a2ui-open"
    const val GROUP_WEB = "com.tencent.kuikly-open.core-render-web"
    const val INTERNAL_GROUP = "com.tencent.kuikly"
    const val INTERNAL_A2UI_GROUP = "com.tencent.kuikly-a2ui"
    const val REPO_URL = ""
    const val SNAPSHOT_REPO_URL = "https://central.sonatype.com/repository/maven-snapshots/"

    fun kuiklyGroup(project: Project): String =
        if (MavenChannel.isInternal(project)) INTERNAL_GROUP else GROUP

    fun a2uiGroup(project: Project): String =
        if (MavenChannel.isInternal(project)) INTERNAL_A2UI_GROUP else A2UI_GROUP

    const val RENDER_ANDROID_ARTIFACT_ID = "core-render-android"
    const val RENDER_WEB_BASE_ARTIFACT_ID = "core-render-web-base"
    const val RENDER_WEB_H5_ARTIFACT_ID = "core-render-web-h5"
    const val RENDER_WEB_MINI_APP_ARTIFACT_ID = "core-render-web-miniapp"

    private const val KEY_USER_NAME = "username"
    private const val KEY_USER_PASSWORD = "password"

    fun getUsername(project: Project): String =
        BuildProperties.read(project, KEY_USER_NAME, "KUIKLY_MAVEN_USERNAME") ?: ""

    fun getPassword(project: Project): String =
        BuildProperties.read(project, KEY_USER_PASSWORD, "KUIKLY_MAVEN_PASSWORD") ?: ""

    fun getReleaseRepoUrl(project: Project): String =
        BuildProperties.read(project, "a2ui.maven.releaseUrl", "A2UI_MAVEN_RELEASE_URL") ?: REPO_URL

    fun getSnapshotRepoUrl(project: Project): String =
        BuildProperties.read(project, "a2ui.maven.snapshotUrl", "A2UI_MAVEN_SNAPSHOT_URL") ?: SNAPSHOT_REPO_URL

    fun getRepoUrl(project: Project, version: String): String =
        repoUrl(version, getReleaseRepoUrl(project), getSnapshotRepoUrl(project))

    fun getRepoUrl(version: String): String = repoUrl(version, REPO_URL, SNAPSHOT_REPO_URL)

    internal fun repoUrl(version: String, release: String, snapshot: String): String =
        if (version.endsWith("-SNAPSHOT")) snapshot else release
}

object Version {

    private const val DEFAULT_KOTLIN_VERSION = "2.1.21"
    private const val DEFAULT_AGP_VERSION = "7.4.2"

    private const val KEY_KOTLIN_VERSION = "KUIKLY_KOTLIN_VERSION"
    private const val KEY_AGP_VERSION = "KUIKLY_AGP_VERSION"

    /**
     * Resolve the Kotlin toolchain version.
     * Honours `KUIKLY_KOTLIN_VERSION` (same env var name as Kuikly Core)
     * and falls back to [DEFAULT_KOTLIN_VERSION].
     */
    fun getKotlinVersion() : String {
        var kotlinVersion = System.getenv(KEY_KOTLIN_VERSION)
        if (kotlinVersion == null || kotlinVersion.isEmpty()) {
            kotlinVersion = DEFAULT_KOTLIN_VERSION
        }
        return kotlinVersion
    }

    /**
     * Resolve the Android Gradle Plugin version.
     * Honours `KUIKLY_AGP_VERSION` and falls back to [DEFAULT_AGP_VERSION].
     */
    fun getAGPVersion() : String {
        var agpVersion = System.getenv(KEY_AGP_VERSION)
        if (agpVersion == null || agpVersion.isEmpty()) {
            agpVersion = DEFAULT_AGP_VERSION
        }
        return agpVersion
    }
}

fun MavenPom.configureMavenCentralMetadata() {
    name.set("KuiklyUI-A2UI")
    description.set("`KuiklyUI-A2UI` is the standalone A2UI protocol (v0.9) implementation for Kuikly — a rendering engine that lets a server-side LLM stream JSON messages and drive real native UI on Android / iOS / HarmonyOS via Kuikly Core.")
    url.set("https://github.com/Tencent-TDS/KuiklyUI-A2UI")

    licenses {
        license {
            name.set("Apache License, Version 2.0")
            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
        }
    }

    developers {
        developer {
            id.set("tds-Kuikly")
            name.set("tds-Kuikly Team")
        }
    }
    scm {
        url.set("https://github.com/Tencent-TDS/KuiklyUI-A2UI")
    }
}

fun MavenPublication.signPublicationIfKeyPresent(project: Project) {
    if (MavenChannel.isInternal(project)) return
    val keyId = getSensitiveProperty(project, "signing.keyId")
    val secretKey = getSensitiveProperty(project, "signing.secretKey")
    val password = getSensitiveProperty(project, "signing.password")
    if (!secretKey.isNullOrBlank()) {
        project.extensions.configure<SigningExtension>("signing") {
            useInMemoryPgpKeys(keyId, secretKey, password)
            sign(this@signPublicationIfKeyPresent)
        }
    }
}

fun getSensitiveProperty(project: Project, name: String): String? {
    return project.findProperty(name) as? String ?: System.getenv(name)
}
