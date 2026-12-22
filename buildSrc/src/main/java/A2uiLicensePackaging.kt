/*
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip

fun Project.configureA2uiLicensePackaging() {
    if (path !in setOf(":a2ui", ":a2ui-render-android", ":a2ui-render-web")) return

    val licenseFiles = rootProject.files("LICENSE", "THIRD_PARTY_LICENSES")
    val upstreamLicenses = rootProject.file("licenses")
    val bundle = tasks.register("a2uiLicenseBundle", Zip::class.java) {
        archiveClassifier.set("licenses")
        destinationDirectory.set(project.layout.buildDirectory.dir("distributions"))
        from(licenseFiles)
        from(upstreamLicenses) { into("licenses") }
    }
    tasks.withType(Jar::class.java).configureEach {
        from(licenseFiles) { into("META-INF") }
        from(upstreamLicenses) { into("META-INF/licenses") }
    }
    plugins.withId("maven-publish") {
        extensions.getByType(PublishingExtension::class.java).publications
            .withType(MavenPublication::class.java).configureEach {
                artifact(bundle)
            }
    }
}
