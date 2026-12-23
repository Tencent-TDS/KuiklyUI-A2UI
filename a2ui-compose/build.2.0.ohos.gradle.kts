plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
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

@OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
kotlin {
    ohosArm64()
    targets.all {
        compilations.all {
            kotlinOptions {
                freeCompilerArgs += listOf(
                    "-opt-in=kotlinx.cinterop.ExperimentalForeignApi",
                    "-opt-in=kotlin.experimental.ExperimentalNativeApi",
                    "-Xcontext-receivers"
                )
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(A2uiDep.a2ui(project))
            api(KuiklyDep.compose(project))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
