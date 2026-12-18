pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "KuiklyA2UIWeb"
rootProject.buildFileName = "build.2.1.21.gradle.kts"
apply(from = "gradle/maven-channel.settings.gradle.kts")

include(":a2ui")
project(":a2ui").buildFileName = "build.2.1.21.gradle.kts"
include(":a2ui-render-web")

val rendererDir = providers.gradleProperty("a2ui.web.rendererDir").orNull
    ?: System.getenv("A2UI_WEB_RENDERER_DIR")
if (!rendererDir.isNullOrBlank()) {
    val checkout = file(rendererDir).canonicalFile
    require(file("$checkout/core-render-web/h5/src/jsMain/kotlin").isDirectory) {
        "a2ui.web.rendererDir must point to a Kuikly checkout containing core-render-web/h5"
    }
    include(":web-render-base", ":web-render-h5")
    project(":web-render-base").projectDir = file("a2ui-render-web/upstream/base")
    project(":web-render-h5").projectDir = file("a2ui-render-web/upstream/h5")
    gradle.beforeProject {
        extensions.extraProperties["a2uiWebRendererDir"] = checkout
    }
}
