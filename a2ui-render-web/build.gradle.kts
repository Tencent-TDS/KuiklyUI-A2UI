import java.io.ByteArrayOutputStream
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack

plugins {
    kotlin("multiplatform")
    id("maven-publish")
    signing
}

group = MavenConfig.a2uiGroup(project)
version = A2uiVersion.getArtifactVersion(project)

publishing {
    MavenRepositories.configurePublishing(project, this)
    publications.withType<MavenPublication>().configureEach {
        pom.configureMavenCentralMetadata()
        signPublicationIfKeyPresent(project)
    }
}

kotlin {
    js(IR) {
        moduleName = "kuikly-a2ui-web"
        browser {
            commonWebpackConfig {
                outputFileName = "kuikly-a2ui-web.js"
                output?.library = "KuiklyA2UIRuntime"
            }
        }
        binaries.executable()
        generateTypeScriptDefinitions()
    }
    sourceSets {
        val jsMain by getting {
            languageSettings.optIn("kotlin.js.ExperimentalJsExport")
            dependencies {
                api(project(":a2ui"))
                val sourceRenderer = findProject(":web-render-h5")
                if (sourceRenderer != null) {
                    implementation(sourceRenderer)
                } else {
                    val coordinate = providers.gradleProperty("a2ui.web.rendererCoordinate").orNull
                        ?: error("Configure a2ui.web.rendererDir or a verified a2ui.web.rendererCoordinate; see docs/web-sdk-plan.md")
                    implementation(coordinate)
                }
            }
        }
        val jsTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

tasks.register("writeWebBuildInfo") {
    dependsOn("jsBrowserProductionWebpack")
    doLast {
        val modules = configurations.getByName("jsRuntimeClasspath").incoming.resolutionResult.allComponents
            .mapNotNull { it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier }
        val cores = modules.filter { it.module == "core-js" }.map { "${it.group}:${it.module}:${it.version}" }.distinct()
        require(cores.size == 1) { "Expected exactly one Kuikly Core JS dependency, got $cores" }
        val checkout = project.extra.properties["a2uiWebRendererDir"] as? File
        fun git(vararg args: String): String? {
            if (checkout == null) return null
            val output = ByteArrayOutputStream()
            val result = exec {
                commandLine("git", "-C", checkout.absolutePath, *args)
                standardOutput = output
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
            return output.toString().trim().takeIf { result.exitValue == 0 }
        }
        val info = mapOf(
            "a2uiVersion" to A2uiVersion.getSemantic(project),
            "kotlinVersion" to Version.getKotlinVersion(),
            "coreCoordinate" to cores.single(),
            "renderer" to mapOf(
                "mode" to if (checkout != null) "source" else "maven",
                "revision" to git("rev-parse", "HEAD"),
                "dirty" to git("status", "--porcelain")?.isNotEmpty(),
                "coordinate" to providers.gradleProperty("a2ui.web.rendererCoordinate").orNull,
            ),
            "dependencies" to modules.map { "${it.group}:${it.module}:${it.version}" }.sorted(),
        )
        val target = layout.buildDirectory.file("web-sdk/build-info.json").get().asFile
        target.parentFile.mkdirs()
        target.writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(info)))
    }
}

tasks.withType<org.gradle.api.publish.maven.tasks.GenerateMavenPom>().configureEach {
    doFirst {
        require(findProject(":web-render-h5") == null) {
            "Source renderer mode is for npm/local development only; configure a verified Maven renderer coordinate before publishing the KMP SDK"
        }
    }
}

tasks.withType<KotlinWebpack>().configureEach {
    doFirst {
        require(rootProject.findProperty("kotlin.js.webpack.major.version") != "4") {
            "Web SDK requires -Pkotlin.js.webpack.major.version=5"
        }
    }
}
