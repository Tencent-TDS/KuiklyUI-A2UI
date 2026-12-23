import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack

plugins {
    kotlin("multiplatform")
    id("maven-publish")
    signing
}

KuiklyWebDep.validateConfiguration(project)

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
                implementation(KuiklyWebDep.renderer(project)) {
                    version { strictly(KuiklyWebDep.version(project)) }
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
        val expectedVersion = KuiklyWebDep.version(project)
        require(cores == listOf("${MavenConfig.GROUP}:core-js:$expectedVersion")) {
            "Expected the configured open Core JS release $expectedVersion, got $cores"
        }
        val renderers = modules.filter { it.group == KuiklyWebDep.GROUP }
        for (module in listOf("h5-js", "base-js")) {
            require(renderers.any { it.module == module && it.version == expectedVersion }) {
                "Missing configured open Web renderer $module:$expectedVersion"
            }
        }
        val info = mapOf(
            "a2uiVersion" to A2uiVersion.getSemantic(project),
            "kotlinVersion" to Version.getKotlinVersion(),
            "coreCoordinate" to cores.single(),
            "mavenChannel" to MavenChannel.OPEN,
            "renderer" to mapOf(
                "mode" to "maven",
                "coordinate" to KuiklyWebDep.renderer(project),
                "repository" to MavenConfig.getRepoUrl(project),
                "dependencies" to renderers.map { "${it.group}:${it.module}:${it.version}" }.sorted(),
            ),
            "dependencies" to modules.map { "${it.group}:${it.module}:${it.version}" }.sorted(),
        )
        val target = layout.buildDirectory.file("web-sdk/build-info.json").get().asFile
        target.parentFile.mkdirs()
        target.writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(info)))
    }
}

tasks.withType<KotlinWebpack>().configureEach {
    doFirst {
        require(rootProject.findProperty("kotlin.js.webpack.major.version") != "4") {
            "Web SDK requires -Pkotlin.js.webpack.major.version=5"
        }
    }
}
