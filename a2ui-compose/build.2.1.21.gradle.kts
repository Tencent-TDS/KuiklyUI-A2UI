plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.library")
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
    androidTarget {
        compilations.all {
            kotlinOptions {
                jvmTarget = "1.8"
                moduleName = "${project.group}.${project.name}"
            }
        }
        publishLibraryVariantsGroupedByFlavor = true
        publishLibraryVariants("release")
    }
    iosSimulatorArm64()
    iosX64()
    iosArm64()

    sourceSets {
        commonMain.dependencies {
            api(A2uiDep.a2ui(project))
            api(KuiklyDep.compose(project))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("androidMain").dependencies {
            implementation("com.squareup.okhttp3:okhttp:4.12.0")
        }
    }
}

android {
    compileSdk = 34
    namespace = "com.tencent.kuikly.a2ui.compose"
    defaultConfig { minSdk = 21 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
