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
