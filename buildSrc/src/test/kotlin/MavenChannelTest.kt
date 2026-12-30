import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Usage
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MavenChannelTest {
    @Rule @JvmField
    val temporary = TemporaryFolder()

    private fun project(vararg properties: Pair<String, String>): Project {
        val project = ProjectBuilder.builder().withProjectDir(temporary.newFolder()).build()
        project.gradle.startParameter.projectProperties = mapOf(*properties)
        return project
    }

    private val legacyRepositoryKeys = listOf(
        "a2ui.maven.releaseUrl", "a2ui.maven.snapshotUrl", "kuiklyChart.repositoryUrl"
    )

    private fun selectedModules(project: Project): List<Pair<String, String>> = listOf(
        MavenConfig.kuiklyGroup(project) to "core",
        MavenConfig.kuiklyGroup(project) to "core-iosarm64",
        MavenConfig.kuiklyGroup(project) to "core-android",
        MavenConfig.a2uiGroup(project) to "a2ui",
        MavenConfig.a2uiGroup(project) to "a2ui-iosarm64",
        MavenConfig.a2uiGroup(project) to "a2ui-compose",
        MavenConfig.a2uiGroup(project) to "a2ui-compose-android",
        MavenConfig.a2uiGroup(project) to "a2ui-compose-iosarm64",
        MavenConfig.a2uiGroup(project) to "a2ui-render-android",
        "com.tencent.kuiklybase" to "KuiklyChart",
        "com.tencent.kuiklybase" to "KuiklyChart-iosarm64",
        "com.tencent.kuiklybase" to "KuiklyChart-iossimulatorarm64",
        "com.tencent.kuiklybase" to "KuiklyChart-android"
    ) + if (MavenChannel.isInternal(project)) emptyList() else listOf(
        MavenConfig.GROUP_WEB to "h5",
        MavenConfig.GROUP_WEB to "base",
        MavenConfig.GROUP_WEB to "base-js"
    )

    private val customOhosModules = listOf(
        Triple("org.jetbrains.compose.runtime", "runtime", "1.7.3-kuikly3"),
        Triple("org.jetbrains.compose.runtime", "runtime-ohosarm64", "1.7.3-kuikly3"),
        Triple("androidx.collection", "collection", "1.4.0-kuikly1"),
        Triple("androidx.collection", "collection-ohosarm64", "1.4.0-kuikly1")
    )

    private fun writePom(repository: java.io.File, group: String, module: String, version: String = "1.0") {
        val pom = repository.resolve("${group.replace('.', '/')}/$module/$version/$module-$version.pom")
        pom.parentFile.mkdirs()
        pom.writeText("<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>$module</artifactId><version>$version</version></project>")
    }

    private fun writeJar(repository: java.io.File, group: String, module: String, origin: String, version: String = "1.0") {
        val artifact = repository.resolve("${group.replace('.', '/')}/$module/$version/$module-$version.jar")
        artifact.parentFile.mkdirs()
        java.util.jar.JarOutputStream(artifact.outputStream()).use { jar ->
            jar.putNextEntry(java.util.jar.JarEntry("origin.txt"))
            jar.write(origin.toByteArray(Charsets.UTF_8))
            jar.closeEntry()
        }
    }

    @Test fun channelDefaultsToOpen() {
        assertEquals("open", MavenChannel.parse(null))
        assertEquals("open", MavenChannel.parse(" "))
    }

    @Test fun channelAcceptsOnlyKnownValues() {
        assertEquals("internal", MavenChannel.parse(" internal "))
        assertEquals("open", MavenChannel.parse("open"))
        assertThrows(GradleException::class.java) { MavenChannel.parse("interal") }
    }

    @Test fun propertyPriorityIsExplicitEnvironmentLocalGradle() {
        assertEquals("explicit", BuildProperties.resolve(" explicit ", "env", "local", "gradle"))
        assertEquals("env", BuildProperties.resolve(null, "env", "local", "gradle"))
        assertEquals("local", BuildProperties.resolve(" ", null, "local", "gradle"))
        assertEquals("gradle", BuildProperties.resolve(null, null, null, "gradle"))
        assertNull(BuildProperties.resolve(null, " "))
    }

    @Test fun explicitPropertyOverridesLocalAndProjectProperties() {
        val project = project("kuikly.maven.channel" to "internal")
        project.file("local.properties").writeText("kuikly.maven.channel=open\n")
        project.extensions.extraProperties.set("kuikly.maven.channel", "open")
        assertEquals("internal", MavenChannel.get(project))
    }

    @Test fun localPropertyOverridesLoadedGradleProperty() {
        val project = project()
        project.file("local.properties").writeText("channel=internal\n")
        project.extensions.extraProperties.set("channel", "open")
        assertEquals("internal", BuildProperties.read(project, "channel", "A2UI_TEST_UNSET_CHANNEL"))
    }

    @Test fun loadedGradlePropertyIsUsedAsFallback() {
        val project = project()
        project.extensions.extraProperties.set("channel", "internal")
        assertEquals("internal", BuildProperties.read(project, "channel", "A2UI_TEST_UNSET_CHANNEL"))
    }

    @Test fun openCoordinatesStayUnchanged() {
        val project = project("kuikly.maven.channel" to "open", "kuikly.useSource" to "false")
        assertEquals("com.tencent.kuikly-open", MavenConfig.kuiklyGroup(project))
        assertEquals("com.tencent.kuikly-a2ui-open", MavenConfig.a2uiGroup(project))
        assertTrue(KuiklyDep.core(project).toString().startsWith("com.tencent.kuikly-open:core:"))
    }

    @Test fun defaultKuiklyBaseVersionIsChannelSpecific() {
        assertEquals("2.31.0", KuiklyDep.kuiklyBaseVersion(project("kuikly.maven.channel" to "open")))
        assertEquals("2.31.0-beta", KuiklyDep.kuiklyBaseVersion(project("kuikly.maven.channel" to "internal")))
    }

    @Test fun internalBetaVersionCanStillBeOverridden() {
        val project = project("kuikly.maven.channel" to "internal", "kuikly.version" to "2.30.0-beta.2")
        assertEquals("2.30.0-beta.2", KuiklyDep.kuiklyBaseVersion(project))
    }

    @Test fun chartDefaultsUsePublished143Versions() {
        assertEquals("1.4.3-2.1.21", KuiklyChartDep.defaultVersion("2.1.21", false))
        assertEquals("1.4.3-2.1.21", KuiklyChartDep.defaultVersion("2.1.21", true))
        assertEquals("1.4.3-2.0.21-KBA-010", KuiklyChartDep.defaultVersion("2.0.21-KBA-010", false))
        assertEquals("1.4.3-2.0.21-mini-009", KuiklyChartDep.defaultVersion("2.0.21-KBA-010", true))
    }

    @Test fun chartFullVersionOverrideIsPreserved() {
        assertEquals("1.4.3-custom", KuiklyChartDep.version(project("kuiklyChart.version" to "1.4.3-custom")))
    }

    @Test fun allInternalKuiklyModulesUseTheSameGroupAndFullVersion() {
        val project = project(
            "kuikly.maven.channel" to "internal", "kuikly.useSource" to "false",
            "kuikly.artifactVersion" to "2.30.0-2.1.21-SNAPSHOT"
        )
        val modules = mapOf(
            "core" to KuiklyDep.core(project), "core-annotations" to KuiklyDep.coreAnnotations(project),
            "core-ksp" to KuiklyDep.coreKsp(project), "compose" to KuiklyDep.compose(project),
            "core-render-android" to KuiklyDep.coreRenderAndroid(project)
        )
        modules.forEach { (name, dependency) ->
            assertEquals("com.tencent.kuikly:$name:2.30.0-2.1.21-SNAPSHOT", dependency)
        }
    }

    @Test fun a2uiConsumersSwitchAllPublishedModules() {
        listOf("open" to "com.tencent.kuikly-a2ui-open", "internal" to "com.tencent.kuikly-a2ui").forEach { (channel, group) ->
            val project = project("kuikly.maven.channel" to channel, "a2ui.useSource" to "false")
            assertEquals(group, MavenConfig.a2uiGroup(project))
            assertTrue(A2uiDep.a2ui(project).toString().startsWith("$group:a2ui:"))
            assertTrue(A2uiDep.a2uiCompose(project).toString().startsWith("$group:a2ui-compose:"))
            assertTrue(A2uiDep.a2uiRenderAndroid(project).toString().startsWith("$group:a2ui-render-android:"))
        }
    }

    @Test fun sourceModeUsesCompositeCoordinatesAndKeepsA2uiProjectsLocal() {
        listOf("open" to "com.tencent.kuikly-open", "internal" to "com.tencent.kuikly").forEach { (channel, group) ->
            val project = project(
                "kuikly.maven.channel" to channel, "kuikly.useSource" to "true", "a2ui.useSource" to "true",
                "kuikly.artifactVersion" to "2.30.0-2.1.21-SNAPSHOT"
            )
            val modules = mapOf(
                "core" to KuiklyDep.core(project), "core-annotations" to KuiklyDep.coreAnnotations(project),
                "core-ksp" to KuiklyDep.coreKsp(project), "compose" to KuiklyDep.compose(project),
                "core-render-android" to KuiklyDep.coreRenderAndroid(project)
            )
            assertTrue(KuiklyDep.useSource(project))
            assertTrue(project.subprojects.none { it.name in modules.keys })
            modules.forEach { (name, dependency) ->
                assertEquals("$group:$name:2.30.0-2.1.21-SNAPSHOT", dependency)
            }
            val a2ui = ProjectBuilder.builder().withName("a2ui").withParent(project).build()
            val compose = ProjectBuilder.builder().withName("a2ui-compose").withParent(project).build()
            val renderer = ProjectBuilder.builder().withName("a2ui-render-android").withParent(project).build()
            assertEquals(a2ui, A2uiDep.a2ui(project))
            assertEquals(compose, A2uiDep.a2uiCompose(project))
            assertEquals(renderer, A2uiDep.a2uiRenderAndroid(project))
        }
    }

    @Test fun upstreamVersionFormattingPreservesSnapshotTail() {
        assertEquals("2.30.0-2.1.21", KuiklyDep.formatCoordinateVersion("2.30.0", "2.1.21", true))
        assertEquals("2.30.0-2.1.21-SNAPSHOT", KuiklyDep.formatCoordinateVersion("2.30.0-SNAPSHOT", "2.1.21", true))
    }

    @Test fun ohosUpstreamFormattingIsChannelSpecific() {
        assertEquals("2.30.0-2.0.21-ohos", KuiklyDep.formatCoordinateVersion("2.30.0", "2.0.21-KBA-010", false))
        assertEquals("2.30.0-2.0.21-mini-009", KuiklyDep.formatCoordinateVersion("2.30.0", "2.0.21-KBA-010", true))
        assertEquals("2.30.0-2.0.21-mini-009", KuiklyDep.formatCoordinateVersion("2.30.0", "2.0.21-mini-009", true))
    }

    @Test fun a2uiVersionRulesRemainIndependentOfUpstream() {
        assertEquals("1.0.0-2.1.21", A2uiVersion.formatArtifactVersion("1.0.0", "2.1.21"))
        assertEquals("1.0.0-2.1.21-SNAPSHOT", A2uiVersion.formatArtifactVersion("1.0.0-SNAPSHOT", "2.1.21"))
        assertEquals("1.0.0-2.0.21-ohos", A2uiVersion.formatArtifactVersion("1.0.0", "2.0.21-KBA-010"))
    }

    @Test fun bothChannelsUseTheirFixedRepositoryUrls() {
        assertEquals("https://mirrors.tencent.com/repository/maven/kuikly-open/", MavenConfig.OPEN_REPOSITORY_URL)
        assertEquals("https://mirrors.tencent.com/repository/maven/kuikly/", MavenConfig.INTERNAL_REPOSITORY_URL)
        assertEquals(MavenConfig.OPEN_REPOSITORY_URL, MavenConfig.getRepoUrl(project()))
        listOf("open" to MavenConfig.OPEN_REPOSITORY_URL, "internal" to MavenConfig.INTERNAL_REPOSITORY_URL)
            .forEach { (channel, expected) ->
                assertEquals(expected, MavenConfig.repositoryUrl(channel))
                assertEquals(expected, MavenConfig.getRepoUrl(project("kuikly.maven.channel" to channel)))
            }
        assertThrows(GradleException::class.java) { MavenConfig.repositoryUrl("interal") }
    }

    @Test fun downloadAndPublicationShareOneUrlWithoutChangingReleaseOrSnapshotVersions() {
        listOf("open", "internal").forEach { channel ->
            listOf("1.0.0-2.1.21", "1.0.0-2.1.21-SNAPSHOT").forEach { version ->
                val project = project("kuikly.maven.channel" to channel)
                project.version = version
                MavenRepositories.configureDependencies(project)
                project.pluginManager.apply("maven-publish")
                val publishing = project.extensions.getByType(PublishingExtension::class.java)
                MavenRepositories.configurePublishing(project, publishing)
                val download = project.repositories.withType(MavenArtifactRepository::class.java).single()
                val publication = publishing.repositories.withType(MavenArtifactRepository::class.java).single()
                assertEquals(if (channel == "open") "KuiklyOpen" else "KuiklyInternal", download.name)
                assertEquals("maven", publication.name)
                assertEquals(MavenConfig.getRepoUrl(project), download.url.toString())
                assertEquals(download.url, publication.url)
                assertEquals(version, project.version)
            }
        }
    }

    @Test fun legacyRepositoryKeysAcceptOnlyTheSelectedChannelUrl() {
        listOf("open", "internal").forEach { channel ->
            val selected = MavenConfig.repositoryUrl(channel)
            legacyRepositoryKeys.forEach { key ->
                listOf(null, "", " ", selected, selected.trimEnd('/'), " $selected ").forEach { configured ->
                    MavenConfig.validateLegacyRepositoryUrl(key, configured, selected)
                }
                listOf(MavenConfig.repositoryUrl(if (channel == "open") "internal" else "open"), "https://example.test/legacy")
                    .forEach { configured ->
                        val failure = assertThrows(GradleException::class.java) {
                            MavenConfig.validateLegacyRepositoryUrl(key, configured, selected)
                        }
                        assertTrue(failure.message.orEmpty().contains(key))
                        assertTrue(failure.message.orEmpty().contains("kuikly.maven.channel"))
                        assertTrue(failure.message.orEmpty().contains(selected))
                    }
            }
        }
    }

    @Test fun matchingAndBlankLegacyProjectPropertiesKeepTheChannelUrl() {
        listOf("open", "internal").forEach { channel ->
            val selected = MavenConfig.repositoryUrl(channel)
            legacyRepositoryKeys.forEach { key ->
                listOf("", " ", selected.trimEnd('/')).forEach { configured ->
                    assertEquals(selected, MavenConfig.getRepoUrl(project("kuikly.maven.channel" to channel, key to configured)))
                }
            }
        }
    }

    @Test fun legacyProjectPropertyConflictsFailBeforeCreatingRepositories() {
        listOf("open", "internal").forEach { channel ->
            legacyRepositoryKeys.forEach { key ->
                val project = project("kuikly.maven.channel" to channel, key to "https://example.test/legacy")
                val failure = assertThrows(GradleException::class.java) { MavenRepositories.configureDependencies(project) }
                assertTrue(failure.message.orEmpty().contains(key))
                assertTrue(project.repositories.isEmpty())
            }
        }
    }

    @Test fun legacyLocalPropertiesAreCheckedForMigrationInBothChannels() {
        listOf("open", "internal").forEach { channel ->
            val selected = MavenConfig.repositoryUrl(channel)
            legacyRepositoryKeys.forEach { key ->
                listOf("", " ", selected.trimEnd('/'), "https://example.test/legacy").forEach { configured ->
                    val project = project("kuikly.maven.channel" to channel)
                    project.file("local.properties").writeText("$key=$configured\n")
                    if (configured.startsWith("https://example.test")) {
                        val failure = assertThrows(GradleException::class.java) { MavenConfig.getRepoUrl(project) }
                        assertTrue(failure.message.orEmpty().contains(key))
                    } else {
                        assertEquals(selected, MavenConfig.getRepoUrl(project))
                    }
                }
            }
        }
    }

    @Test fun singleUrlInjectionDoesNotReadLegacyProjectOrLocalConfiguration() {
        listOf("open", "internal").forEach { channel ->
            val selected = temporary.newFolder()
            val project = project("kuikly.maven.channel" to channel, "a2ui.maven.releaseUrl" to "https://example.test/legacy")
            project.file("local.properties").writeText("a2ui.maven.snapshotUrl=https://example.test/local-legacy\n")
            MavenRepositories.configureDependencies(project, selected.toURI().toString())
            val repository = project.repositories.withType(MavenArtifactRepository::class.java).single()
            assertEquals(selected.toURI(), repository.url)
        }
    }

    @Test fun blankInjectedRepositoryUrlFailsBeforeCreatingRepositories() {
        listOf("open", "internal").forEach { channel ->
            listOf("", " ").forEach { url ->
                val project = project("kuikly.maven.channel" to channel)
                assertThrows(IllegalArgumentException::class.java) { MavenRepositories.configureDependencies(project, url) }
                assertTrue(project.repositories.isEmpty())
            }
        }
    }

    @Test fun selectedRootAndPlatformModulesNeverFallBackInEitherChannel() {
        listOf("open", "internal").forEach { channel ->
            val selected = temporary.newFolder()
            val fallback = temporary.newFolder()
            val project = project("kuikly.maven.channel" to channel)
            val modules = selectedModules(project)
            modules.forEach { (group, module) -> writePom(fallback, group, module) }
            project.repositories.maven { setUrl(fallback.toURI()) }
            MavenRepositories.configureDependencies(project, selected.toURI().toString())
            project.repositories.maven { setUrl(fallback.toURI()) }
            val configuration = project.configurations.create("iosMainResolvableDependenciesMetadata")
            modules.forEach { (group, module) -> project.dependencies.add(configuration.name, "$group:$module:1.0") }
            val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
            assertEquals(channel, modules.size, failures.size)
            assertEquals(
                modules.map { (group, module) -> "$group:$module:1.0" }.toSet(),
                failures.map { it.requested.displayName }.toSet()
            )
        }
    }

    @Test fun selectedModulesResolveAndExactGroupAndNonChartBoundariesRemainOpen() {
        listOf("open", "internal").forEach { channel ->
            val selected = temporary.newFolder()
            val fallback = temporary.newFolder()
            val project = project("kuikly.maven.channel" to channel)
            val modules = selectedModules(project)
            val ordinary = listOf(
                "com.tencent.kuiklybase" to "KuiklyChartExtra",
                "com.tencent.kuiklybase" to "OtherModule",
                "com.tencent.kuiklybase.extra" to "KuiklyChart",
                "${MavenConfig.kuiklyGroup(project)}.extra" to "core",
                "${MavenConfig.a2uiGroup(project)}.extra" to "a2ui"
            )
            modules.forEach { (group, module) ->
                writePom(selected, group, module)
                writeJar(selected, group, module, "selected:$channel:$group:$module")
                writePom(fallback, group, module)
                writeJar(fallback, group, module, "wrong-channel:$group:$module")
            }
            ordinary.forEach { (group, module) ->
                writePom(fallback, group, module)
                writeJar(fallback, group, module, "ordinary:$group:$module")
            }
            project.repositories.maven { setUrl(fallback.toURI()) }
            MavenRepositories.configureDependencies(project, selected.toURI().toString())
            val configuration = project.configurations.create("releaseCompileClasspath")
            (modules + ordinary).forEach { (group, module) ->
                project.dependencies.add(configuration.name, "$group:$module:1.0")
            }
            assertFalse(configuration.incoming.resolutionResult.allDependencies.any { it is UnresolvedDependencyResult })
            val origins = configuration.resolve().map { artifact ->
                java.util.jar.JarFile(artifact).use { jar ->
                    jar.getInputStream(jar.getJarEntry("origin.txt")).bufferedReader().use { it.readText() }
                }
            }
            val expected = modules.map { (group, module) -> "selected:$channel:$group:$module" } +
                ordinary.map { (group, module) -> "ordinary:$group:$module" }
            assertEquals(expected.size, origins.size)
            assertEquals(expected.toSet(), origins.toSet())
        }
    }

    @Test fun internalCustomOhosModulesResolveFromSelectedRepository() {
        val selected = temporary.newFolder()
        val fallback = temporary.newFolder()
        val project = project("kuikly.maven.channel" to "internal")
        customOhosModules.forEach { (group, module, version) ->
            writePom(selected, group, module, version)
            writeJar(selected, group, module, "selected:$group:$module:$version", version)
            writePom(fallback, group, module, version)
            writeJar(fallback, group, module, "fallback:$group:$module:$version", version)
        }
        project.repositories.maven { setUrl(fallback.toURI()) }
        MavenRepositories.configureDependencies(project, selected.toURI().toString())
        val configuration = project.configurations.create("releaseCompileClasspath")
        customOhosModules.forEach { (group, module, version) ->
            project.dependencies.add(configuration.name, "$group:$module:$version")
        }
        val origins = configuration.resolve().map { artifact ->
            java.util.jar.JarFile(artifact).use { jar ->
                jar.getInputStream(jar.getJarEntry("origin.txt")).bufferedReader().use { it.readText() }
            }
        }
        assertEquals(customOhosModules.size, origins.size)
        assertEquals(customOhosModules.map { (group, module, version) -> "selected:$group:$module:$version" }.toSet(), origins.toSet())
    }

    @Test fun internalCustomOhosModulesNeverFallBack() {
        val selected = temporary.newFolder()
        val fallback = temporary.newFolder()
        val project = project("kuikly.maven.channel" to "internal")
        customOhosModules.forEach { (group, module, version) -> writePom(fallback, group, module, version) }
        project.repositories.maven { setUrl(fallback.toURI()) }
        MavenRepositories.configureDependencies(project, selected.toURI().toString())
        project.repositories.maven { setUrl(fallback.toURI()) }
        val configuration = project.configurations.create("ohosMainResolvableDependenciesMetadata")
        customOhosModules.forEach { (group, module, version) ->
            project.dependencies.add(configuration.name, "$group:$module:$version")
        }
        val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
        assertEquals(customOhosModules.size, failures.size)
        assertEquals(customOhosModules.map { (group, module, version) -> "$group:$module:$version" }.toSet(),
            failures.map { it.requested.displayName }.toSet())
    }

    @Test fun openCustomOhosModulesKeepExistingRepositoryRouting() {
        val fallback = temporary.newFolder()
        val project = project("kuikly.maven.channel" to "open")
        customOhosModules.forEach { (group, module, version) -> writePom(fallback, group, module, version) }
        project.repositories.maven { setUrl(fallback.toURI()) }
        MavenRepositories.configureDependencies(project, temporary.newFolder().toURI().toString())
        val configuration = project.configurations.create("commonMainResolvableDependenciesMetadata")
        customOhosModules.forEach { (group, module, version) ->
            project.dependencies.add(configuration.name, "$group:$module:$version")
        }
        val dependencies = configuration.incoming.resolutionResult.allDependencies
        assertEquals(customOhosModules.size, dependencies.size)
        assertFalse(dependencies.any { it is UnresolvedDependencyResult })
    }

    @Test fun officialComposeAndUnrelatedToolchainModulesRemainInOrdinaryRepositories() {
        listOf("open", "internal").forEach { channel ->
            val selected = temporary.newFolder()
            val fallback = temporary.newFolder()
            val project = project("kuikly.maven.channel" to channel)
            val ordinary = listOf(
                Triple("org.jetbrains.compose.runtime", "runtime", "1.7.3"),
                Triple("org.jetbrains.compose.runtime", "runtime-iosarm64", "1.7.3"),
                Triple("androidx.collection", "collection", "1.4.0"),
                Triple("androidx.collection", "collection-jvm", "1.4.0"),
                Triple("org.jetbrains.composeextra", "runtime", "1.7.3-kuikly3"),
                Triple("androidx.collectionextra", "collection", "1.4.0-kuikly1"),
                Triple("org.jetbrains.kotlin", "kotlin-stdlib-common", "2.0.21-mini-009"),
                Triple("org.jetbrains.kotlinx", "atomicfu", "0.24.2-kn"),
                Triple("org.jetbrains.kotlinx", "kotlinx-coroutines-core", "2.0.21.1-kn")
            )
            ordinary.forEach { (group, module, version) ->
                writePom(fallback, group, module, version)
                writeJar(fallback, group, module, "ordinary:$group:$module:$version", version)
            }
            project.repositories.maven { setUrl(fallback.toURI()) }
            MavenRepositories.configureDependencies(project, selected.toURI().toString())
            val configuration = project.configurations.create("releaseCompileClasspath")
            ordinary.forEach { (group, module, version) ->
                project.dependencies.add(configuration.name, "$group:$module:$version")
            }
            val origins = configuration.resolve().map { artifact ->
                java.util.jar.JarFile(artifact).use { jar ->
                    jar.getInputStream(jar.getJarEntry("origin.txt")).bufferedReader().use { it.readText() }
                }
            }
            assertEquals(channel, ordinary.size, origins.size)
            assertEquals(ordinary.map { (group, module, version) -> "ordinary:$group:$module:$version" }.toSet(), origins.toSet())
        }
    }

    @Test fun publicationValidationOnlyResolvesProductionClasspaths() {
        listOf("releaseCompileClasspath", "iosArm64CompileKlibraries", "commonMainResolvableDependenciesMetadata").forEach {
            assertTrue(MavenRepositories.isPublicationClasspath(it))
        }
        listOf("debugCompileClasspath", "releaseUnitTestRuntimeClasspath", "commonTestResolvableDependenciesMetadata").forEach {
            assertFalse(MavenRepositories.isPublicationClasspath(it))
        }
    }

    @Test fun publicationTasksValidateDependenciesInBothChannels() {
        listOf("open", "internal").forEach { channel ->
            val project = project("kuikly.maven.channel" to channel)
            MavenRepositories.configureDependencies(project, temporary.newFolder().toURI().toString())
            val configuration = project.configurations.create("releaseCompileClasspath")
            val forbiddenGroup = if (channel == "internal") MavenConfig.GROUP else MavenConfig.INTERNAL_GROUP
            project.dependencies.add(configuration.name, "$forbiddenGroup:core:1.0")
            project.pluginManager.apply("maven-publish")
            MavenRepositories.configurePublishing(project, project.extensions.getByType(PublishingExtension::class.java))
            val name = if (channel == "internal") "validateInternalDependencies" else "validateOpenDependencies"
            val validation = project.tasks.getByName(name)
            val remote = project.tasks.create("remotePublishTest", PublishToMavenRepository::class.java)
            val local = project.tasks.create("localPublishTest", org.gradle.api.publish.maven.tasks.PublishToMavenLocal::class.java)
            listOf(remote, local).forEach { task ->
                assertTrue(task.taskDependencies.getDependencies(task).contains(validation))
            }
            val failure = assertThrows(GradleException::class.java) { validation.actions.forEach { it.execute(validation) } }
            assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
                it.message?.contains("Maven channel cannot depend") == true
            })
        }
    }

    private fun validateInternalDependencies(project: Project) {
        project.pluginManager.apply("maven-publish")
        MavenRepositories.configurePublishing(project, project.extensions.getByType(PublishingExtension::class.java))
        val task = project.tasks.getByName("validateInternalDependencies")
        task.actions.forEach { it.execute(task) }
    }

    @Test fun publicationValidationDoesNotSelectProjectArtifactVariants() {
        val project = project("kuikly.maven.channel" to "internal")
        MavenRepositories.configureDependencies(project, temporary.newFolder().toURI().toString())
        val producer = ProjectBuilder.builder().withName("a2ui").withParent(project).build()
        val apiElements = producer.configurations.create("releaseApiElements") {
            isCanBeResolved = false
            attributes.attribute(Usage.USAGE_ATTRIBUTE, producer.objects.named(Usage::class.java, Usage.JAVA_API))
        }
        listOf("android-aidl", "android-lint-local-aar", "android-lint-model-metadata").forEach { type ->
            apiElements.outgoing.variants.create(type) {
                attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, type)
                artifact(producer.file("$type.jar"))
            }
        }
        val configuration = project.configurations.create("releaseCompileClasspath") {
            isCanBeConsumed = false
            attributes.attribute(Usage.USAGE_ATTRIBUTE, project.objects.named(Usage::class.java, Usage.JAVA_API))
        }
        project.dependencies.add(configuration.name, project.dependencies.project(mapOf("path" to producer.path)))
        validateInternalDependencies(project)
        val failure = assertThrows(GradleException::class.java) { configuration.resolve() }
        assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
            it.message?.contains("cannot choose between") == true
        })
    }

    @Test fun publicationValidationRejectsUnresolvedDependencies() {
        val project = project("kuikly.maven.channel" to "internal")
        project.repositories.maven { setUrl(temporary.newFolder().toURI()) }
        MavenRepositories.configureDependencies(project, temporary.newFolder().toURI().toString())
        val configuration = project.configurations.create("releaseCompileClasspath")
        project.dependencies.add(configuration.name, "example:missing:1.0")
        val failure = assertThrows(GradleException::class.java) { validateInternalDependencies(project) }
        assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
            it.message?.contains("example:missing:1.0") == true
        })
    }

    @Test fun resolvedComponentsCannotBypassChannelValidationViaUseTarget() {
        listOf("open", "internal").forEach { channel ->
            val repository = temporary.newFolder()
            val forbiddenGroup = if (channel == "internal") MavenConfig.GROUP else MavenConfig.INTERNAL_GROUP
            val project = project("kuikly.maven.channel" to channel)
            writePom(repository, forbiddenGroup, "core")
            MavenRepositories.configureDependencies(project, repository.toURI().toString())
            project.repositories.maven { setUrl(repository.toURI()) }
            val configuration = project.configurations.create("releaseCompileClasspath")
            configuration.resolutionStrategy.eachDependency {
                if (requested.group == "example") useTarget("$forbiddenGroup:core:1.0")
            }
            project.dependencies.add(configuration.name, "example:core:1.0")
            val failure = assertThrows(GradleException::class.java) {
                configuration.incoming.resolutionResult.allComponents
            }
            assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
                it.message?.contains("Maven channel cannot depend") == true
            })
        }
    }

    @Test fun mixedGroupsAreRejectedWithoutSubstitutionInBothDirections() {
        listOf(false, true).forEach { internal ->
            val forbidden = if (internal) listOf(MavenConfig.GROUP, MavenConfig.A2UI_GROUP)
                else listOf(MavenConfig.INTERNAL_GROUP, MavenConfig.INTERNAL_A2UI_GROUP)
            forbidden.flatMap { listOf(it, "$it.platform") }.forEach {
                val failure = assertThrows(GradleException::class.java) {
                    MavenRepositories.validateDependencyGroup(it, internal)
                }
                assertTrue(failure.message.orEmpty().contains("kuikly.maven.channel"))
                assertTrue(failure.message.orEmpty().contains("POM/Gradle module metadata"))
            }
            val allowed = if (internal) listOf(MavenConfig.INTERNAL_GROUP, MavenConfig.INTERNAL_A2UI_GROUP)
                else listOf(MavenConfig.GROUP, MavenConfig.A2UI_GROUP, MavenConfig.GROUP_WEB)
            (allowed + listOf("com.tencent.kuiklybase", "com.tencent.kuikly-extra", "example")).forEach {
                MavenRepositories.validateDependencyGroup(it, internal)
            }
            MavenRepositories.validateDependencyGroup(null, internal)
        }
    }

    @Test fun directDependenciesFromTheOtherChannelAreRejected() {
        listOf("open", "internal").forEach { channel ->
            val project = project("kuikly.maven.channel" to channel)
            val groups = if (channel == "internal") listOf(MavenConfig.GROUP, MavenConfig.A2UI_GROUP)
                else listOf(MavenConfig.INTERNAL_GROUP, MavenConfig.INTERNAL_A2UI_GROUP)
            MavenRepositories.configureDependencies(project, temporary.newFolder().toURI().toString())
            val configuration = project.configurations.create("iosMainResolvableDependenciesMetadata")
            groups.forEach { project.dependencies.add(configuration.name, "$it:core:1.0") }
            val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
            assertEquals(groups.size, failures.size)
            assertTrue(failures.all { failure ->
                generateSequence<Throwable>(failure.failure) { it.cause }.any {
                    it.message?.contains("Maven channel cannot depend") == true
                }
            })
        }
    }

    @Test fun transitiveDependenciesFromChartRejectTheOtherChannelInPomAndModuleMetadata() {
        listOf("open", "internal").forEach { channel ->
            listOf(false, true).forEach { moduleMetadata ->
                val repository = temporary.newFolder()
                val project = project("kuikly.maven.channel" to channel)
                val groups = if (channel == "internal") listOf(MavenConfig.GROUP, MavenConfig.A2UI_GROUP)
                    else listOf(MavenConfig.INTERNAL_GROUP, MavenConfig.INTERNAL_A2UI_GROUP)
                val extension = if (moduleMetadata) "module" else "pom"
                val metadata = repository.resolve("com/tencent/kuiklybase/KuiklyChart/1.0/KuiklyChart-1.0.$extension")
                metadata.parentFile.mkdirs()
                metadata.writeText(if (moduleMetadata) """
                    {"formatVersion":"1.1","component":{"group":"com.tencent.kuiklybase","module":"KuiklyChart","version":"1.0"},
                    "variants":[{"name":"metadata","dependencies":[
                    {"group":"${groups[0]}","module":"core","version":{"requires":"1.0"}},
                    {"group":"${groups[1]}","module":"a2ui","version":{"requires":"1.0"}}]}]}
                """.trimIndent() else """
                    <project><modelVersion>4.0.0</modelVersion>
                    <groupId>com.tencent.kuiklybase</groupId><artifactId>KuiklyChart</artifactId><version>1.0</version>
                    <dependencies><dependency><groupId>${groups[0]}</groupId>
                    <artifactId>core</artifactId><version>1.0</version></dependency>
                    <dependency><groupId>${groups[1]}</groupId><artifactId>a2ui</artifactId><version>1.0</version></dependency>
                    </dependencies></project>
                """.trimIndent())
                MavenRepositories.configureDependencies(project, repository.toURI().toString())
                if (moduleMetadata) {
                    val name = if (channel == "internal") "KuiklyInternal" else "KuiklyOpen"
                    (project.repositories.getByName(name) as MavenArtifactRepository).metadataSources { gradleMetadata() }
                }
                val configuration = project.configurations.create("iosMainResolvableDependenciesMetadata")
                project.dependencies.add(configuration.name, "com.tencent.kuiklybase:KuiklyChart:1.0")
                val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
                assertEquals(groups.size, failures.size)
                assertTrue(failures.all { failure ->
                    generateSequence<Throwable>(failure.failure) { it.cause }.any {
                        it.message?.contains("Maven channel cannot depend") == true
                    }
                })
            }
        }
    }

    @Test fun remoteRepositoriesNeverFallBackToLocalWhenCredentialsAreMissing() {
        listOf("open", "internal").forEach { channel ->
            val project = project("kuikly.maven.channel" to channel, "kuikly.useSource" to "false", "a2ui.useSource" to "true")
            project.pluginManager.apply("maven-publish")
            project.version = "1.0.0-2.1.21"
            val publishing = project.extensions.getByType(PublishingExtension::class.java)
            MavenRepositories.configurePublishing(project, publishing)
            val repository = publishing.repositories.withType(MavenArtifactRepository::class.java).single()
            assertEquals("maven", repository.name)
            assertEquals(MavenConfig.repositoryUrl(channel), repository.url.toString())
            val publish = project.tasks.create("remotePublishTest", PublishToMavenRepository::class.java)
            val validation = project.tasks.getByName("validateRemotePublication")
            assertTrue(publish.taskDependencies.getDependencies(publish).contains(validation))
            val failure = assertThrows(GradleException::class.java) { validation.actions.forEach { it.execute(validation) } }
            assertTrue(failure.message.orEmpty().contains("requires username/password"))
        }
    }

    @Test fun remotePublishingRejectsIncompatibleSourceModes() {
        listOf("open", "internal").forEach { channel ->
            listOf("true" to "true", "false" to "false").forEach { (kuiklySource, a2uiSource) ->
                val project = project("kuikly.maven.channel" to channel, "kuikly.useSource" to kuiklySource, "a2ui.useSource" to a2uiSource)
                val failure = assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
                assertTrue(failure.message.orEmpty().contains("kuikly.useSource=false and a2ui.useSource=true"))
            }
        }
    }

    @Test fun remotePublishingRejectsEitherMissingCredentialInBothChannels() {
        listOf("open", "internal").forEach { channel ->
            listOf("" to "", "test" to "", "" to "test").forEach { (username, password) ->
                val project = project(
                    "kuikly.maven.channel" to channel, "kuikly.useSource" to "false", "a2ui.useSource" to "true",
                    "username" to username, "password" to password
                )
                val failure = assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
                assertTrue(failure.message.orEmpty().contains("requires username/password"))
            }
        }
    }

    @Test fun remotePublishingRejectsLegacyUrlConflictsEvenWithCredentials() {
        listOf("open", "internal").forEach { channel ->
            legacyRepositoryKeys.forEach { key ->
                val project = project(
                    "kuikly.maven.channel" to channel, "kuikly.useSource" to "false", "a2ui.useSource" to "true",
                    key to "https://example.test/legacy", "username" to "test", "password" to "test"
                )
                val failure = assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
                assertTrue(failure.message.orEmpty().contains("$key is no longer supported"))
            }
        }
    }

    @Test fun remotePublishingAcceptsExplicitCredentialsInBothChannels() {
        listOf("open", "internal").forEach { channel ->
            val project = project(
                "kuikly.maven.channel" to channel, "kuikly.useSource" to "false", "a2ui.useSource" to "true",
                "username" to "test", "password" to "test"
            )
            MavenRepositories.validateRemotePublishing(project)
            project.pluginManager.apply("maven-publish")
            val publishing = project.extensions.getByType(PublishingExtension::class.java)
            MavenRepositories.configurePublishing(project, publishing)
            val repository = publishing.repositories.withType(MavenArtifactRepository::class.java).single()
            assertEquals("test", repository.credentials.username)
            assertEquals("test", repository.credentials.password)
        }
    }

    @Test fun publishToMavenLocalDoesNotRequireRemoteValidationOrCredentials() {
        listOf("open", "internal").forEach { channel ->
            val project = project("kuikly.maven.channel" to channel, "kuikly.useSource" to "true", "a2ui.useSource" to "false")
            project.pluginManager.apply("maven-publish")
            MavenRepositories.configurePublishing(project, project.extensions.getByType(PublishingExtension::class.java))
            val local = project.tasks.create("localPublishTest", org.gradle.api.publish.maven.tasks.PublishToMavenLocal::class.java)
            val dependencies = local.taskDependencies.getDependencies(local)
            assertFalse(dependencies.any { it.name == "validateRemotePublication" })
            val validation = project.tasks.getByName(if (channel == "open") "validateOpenDependencies" else "validateInternalDependencies")
            assertTrue(dependencies.contains(validation))
            validation.actions.forEach { it.execute(validation) }
        }
    }
}
