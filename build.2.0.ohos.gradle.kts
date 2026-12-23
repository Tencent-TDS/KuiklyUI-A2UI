plugins {
    val kuiklyKotlinVersion = System.getenv("KUIKLY_KOTLIN_VERSION")
        ?.takeIf { it.isNotEmpty() } ?: "2.0.21-KBA-010"

    kotlin("multiplatform") version kuiklyKotlinVersion apply false
    kotlin("plugin.compose") version kuiklyKotlinVersion apply false
    id("com.android.application") version "7.4.2" apply false
    id("com.android.library") version "7.4.2" apply false
    id("org.jetbrains.compose") version "1.7.3" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.27" apply false
    id("com.tencent.kuiklybase.knoi.plugin") version("0.0.4") apply false
}

buildscript {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/repository/maven-tencent/")
        }
    }
}

allprojects {
    MavenRepositories.configureDependencies(project)
    repositories {
        google()
        mavenCentral()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/repository/maven-tencent/")
        }
    }
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
        jvmTargetValidationMode.set(org.jetbrains.kotlin.gradle.dsl.jvm.JvmTargetValidationMode.WARNING)
    }
    // Under source mode, Kuikly `:compose` is included as a sub-project
    // (see settings.2.0.ohos.gradle.kts), so any transitive coordinate
    // that happens to resolve to `com.tencent.kuikly-open:compose` must
    // be substituted back to the local project. Under artifact mode the
    // sub-project does not exist and this substitution would fail
    // configuration — skip it in that case (the Maven coordinate
    // already does the right thing).
    if (KuiklyDep.useSource(project)) {
        configurations.all {
            resolutionStrategy.dependencySubstitution {
                substitute(module("${MavenConfig.kuiklyGroup(project)}:compose")).using(project(":compose"))
            }
        }
    }
}
