plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    compileSdk = 34
    namespace = "com.tencent.kuikly.a2ui.demo"

    defaultConfig {
        applicationId = "com.tencent.kuikly.a2ui.demo.kuiklypage"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        multiDexEnabled = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {
    // A2UI runtime + Android render — dual-mode (`a2ui.useSource`, default
    // source). See `buildSrc/src/main/java/A2uiDep.kt`.
    implementation(A2uiDep.a2ui(project))
    implementation(A2uiDep.a2uiRenderAndroid(project))
    // KMP business module holding the @Page-annotated DSL example pages
    // (A2UISurfaceDemoPager for the "card scene", A2UIJsonHostPager for the
    // component / custom-function / custom-component / custom-icon details,
    // ComposeSamplePager for the Compose integration entry). Consumed via
    // KuiklyBaseView.onAttach(pageName=...).
    implementation(project(":demo"))
    // Kuikly render engine — required to host the DSL page inside a native
    // Android Activity (provides KuiklyBaseView / KuiklyRenderView).
    implementation(KuiklyDep.coreRenderAndroid(project))
    // Kuikly Compose module — used by the "Compose Page integration" entry to
    // showcase embedding A2UI inside a Kuikly Compose page.
    implementation(KuiklyDep.compose(project))
    implementation("androidx.appcompat:appcompat:1.4.2")
    implementation("androidx.core:core-ktx:1.7.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")
    // Video playback for the A2UI v1.0 "Video" component (KRVideoView adapter)
    implementation("com.google.android.exoplayer:exoplayer:2.16.1")
    androidTestImplementation("androidx.recyclerview:recyclerview:1.2.1")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
}
