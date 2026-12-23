/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.publish.maven.MavenPom
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

/**
 * Build-script helpers for the KuiklyUI-A2UI repository.
 *
 * Scope (kept intentionally narrow):
 *   - [BuildPlugin]        — Gradle plugin classpath coordinates (Kotlin / AGP).
 *   - [MavenConfig]        — channel-specific Maven groups, repository and credentials.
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
    const val OPEN_REPOSITORY_URL = "https://mirrors.tencent.com/repository/maven/kuikly-open/"
    const val INTERNAL_REPOSITORY_URL = "https://mirrors.tencent.com/repository/maven/kuikly/"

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

    fun getRepoUrl(project: Project): String {
        val url = repositoryUrl(MavenChannel.get(project))
        listOf(
            "a2ui.maven.releaseUrl" to "A2UI_MAVEN_RELEASE_URL",
            "a2ui.maven.snapshotUrl" to "A2UI_MAVEN_SNAPSHOT_URL",
            "kuiklyChart.repositoryUrl" to "KUIKLY_CHART_REPOSITORY_URL"
        ).forEach { (key, environmentKey) ->
            val configured = BuildProperties.read(project, key, environmentKey)
            validateLegacyRepositoryUrl(key, configured, url)
            if (!configured.isNullOrBlank()) {
                project.logger.warn("$key/$environmentKey is deprecated; Maven repository follows kuikly.maven.channel")
            }
        }
        return url
    }

    internal fun repositoryUrl(channel: String): String =
        if (MavenChannel.parse(channel) == MavenChannel.INTERNAL) INTERNAL_REPOSITORY_URL else OPEN_REPOSITORY_URL

    internal fun validateLegacyRepositoryUrl(key: String, configured: String?, selected: String) {
        if (!configured.isNullOrBlank() && configured.trim().trimEnd('/') != selected.trimEnd('/')) {
            throw GradleException(
                "$key is no longer supported: remove the override and select kuikly.maven.channel; " +
                    "the selected channel uses $selected for Maven downloads and publication"
            )
        }
    }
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
            name.set("KuiklyUI")
            url.set("https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE")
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
