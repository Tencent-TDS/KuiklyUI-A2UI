pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        maven {
            url = uri("https://mirrors.tencent.com/repository/maven-tencent/")
        }
        maven {
            url = uri("https://mirrors.tencent.com/nexus/repository/gradle-plugins/")
        }
    }
}

rootProject.name = "KuiklyA2UIWeb"
rootProject.buildFileName = "build.2.1.21.gradle.kts"
apply(from = "gradle/maven-channel.settings.gradle.kts")

include(":a2ui")
project(":a2ui").buildFileName = "build.2.1.21.gradle.kts"
include(":a2ui-render-web")
