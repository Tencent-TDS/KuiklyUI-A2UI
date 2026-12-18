plugins {
    kotlin("multiplatform")
}

kotlin {
    js(IR) { browser() }
    sourceSets {
        val jsMain by getting {
            val checkout = project.extra["a2uiWebRendererDir"] as File
            kotlin.srcDir(checkout.resolve("core-render-web/h5/src/jsMain/kotlin"))
            resources.srcDir(checkout.resolve("core-render-web/h5/src/jsMain/resources"))
            languageSettings.optIn("kotlin.js.ExperimentalJsExport")
            dependencies { api(project(":web-render-base")) }
        }
    }
}
