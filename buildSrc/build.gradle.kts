import org.gradle.kotlin.dsl.`kotlin-dsl`

plugins {
    `kotlin-dsl`
}

dependencies {
    implementation("org.json:json:20231013")
    testImplementation("junit:junit:4.13.2")
}

repositories {
    mavenCentral()
}

tasks.test {
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    setEnvironment(environment.filterKeys { key ->
        !key.startsWith("KUIKLY_") && !key.startsWith("A2UI_") &&
            key !in setOf("kuikly.useSource", "a2ui.useSource")
    })
}
