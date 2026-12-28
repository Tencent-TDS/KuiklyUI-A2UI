plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("maven-publish")
    signing
}

group = MavenConfig.a2uiGroup(project)
// Android/KMP Maven coordinate — keeps the Kotlin suffix so that this
// AAR aligns with the coordinate scheme of `:a2ui` and Kuikly Core.
// Under the OHOS channel the suffix resolves to `-ohos` (see
// `A2uiVersion.getArtifactVersion`), producing an AAR coordinate like
// `com.tencent.kuikly-a2ui-open:a2ui-render-android:<ver>-2.0.21-ohos`.
version = A2uiVersion.getArtifactVersion(project)

afterEvaluate {
    publishing {
        MavenRepositories.configurePublishing(project, this)

        publications {
            create<MavenPublication>("maven") {
                groupId = MavenConfig.a2uiGroup(project)
                artifactId = "a2ui-render-android"
                version = A2uiVersion.getArtifactVersion(project)
                from(components["release"])
                pom.configureMavenCentralMetadata()
                signPublicationIfKeyPresent(project)
            }
        }
    }
}

android {
    compileSdk = 34
    namespace = "com.tencent.kuikly.a2ui.render.android"

    defaultConfig {
        minSdk = 21
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
        moduleName = "${project.group}.${project.name}"
    }

    publishing {
        singleVariant("release") {

        }
    }

    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    // A2UI core module (message parsing, dispatch, surface management, etc.)
    compileOnly(project(":a2ui"))
    // Kuikly native render layer (KuiklyRenderLayerHandler, scheduler, components, etc.)
    compileOnly(KuiklyDep.coreRenderAndroid(project))
    compileOnly("androidx.recyclerview:recyclerview:1.2.1")
    // AndroidX
    implementation("androidx.appcompat:appcompat:1.4.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
    testImplementation(project(":a2ui"))
    testImplementation(KuiklyDep.coreRenderAndroid(project))
}
