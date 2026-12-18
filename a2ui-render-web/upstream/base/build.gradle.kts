plugins {
    kotlin("multiplatform")
}

kotlin {
    js(IR) { browser() }
    sourceSets {
        val jsMain by getting {
            val checkout = project.extra["a2uiWebRendererDir"] as File
            kotlin.srcDir(checkout.resolve("core-render-web/base/src/jsMain/kotlin"))
            resources.srcDir(checkout.resolve("core-render-web/base/src/jsMain/resources"))
            languageSettings.optIn("kotlin.js.ExperimentalJsExport")
        }
    }
}
