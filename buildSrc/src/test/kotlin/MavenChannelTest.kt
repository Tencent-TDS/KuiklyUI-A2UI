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

    private fun repositoryProject(vararg properties: Pair<String, String>): Project = project(
        "a2ui.maven.releaseUrl" to "https://example.test/releases",
        "a2ui.maven.snapshotUrl" to "https://example.test/snapshots",
        *properties
    )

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
        assertEquals("2.30.0", KuiklyDep.kuiklyBaseVersion(project("kuikly.maven.channel" to "open")))
        assertEquals("2.30.0-beta", KuiklyDep.kuiklyBaseVersion(project("kuikly.maven.channel" to "internal")))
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

    @Test fun a2uiConsumersSwitchBothPublishedModules() {
        val project = project("kuikly.maven.channel" to "internal", "a2ui.useSource" to "false")
        assertEquals("com.tencent.kuikly-a2ui", MavenConfig.a2uiGroup(project))
        assertEquals("com.tencent.kuikly", MavenConfig.kuiklyGroup(project))
        assertTrue(A2uiDep.a2ui(project).toString().startsWith("com.tencent.kuikly-a2ui:a2ui:"))
        assertTrue(A2uiDep.a2uiRenderAndroid(project).toString().startsWith("com.tencent.kuikly-a2ui:a2ui-render-android:"))
    }

    @Test fun sourceModeStillReturnsLocalProjects() {
        val project = project("kuikly.useSource" to "true", "a2ui.useSource" to "true")
        val core = ProjectBuilder.builder().withName("core").withParent(project).build()
        val a2ui = ProjectBuilder.builder().withName("a2ui").withParent(project).build()
        assertEquals(core, KuiklyDep.core(project))
        assertEquals(a2ui, A2uiDep.a2ui(project))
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

    @Test fun bothChannelsUseTheSameDefaultRepositoryConfiguration() {
        listOf("open", "internal").forEach { channel ->
            val project = project("kuikly.maven.channel" to channel)
            assertEquals(MavenConfig.REPO_URL, MavenConfig.getReleaseRepoUrl(project))
            assertEquals(MavenConfig.SNAPSHOT_REPO_URL, MavenConfig.getSnapshotRepoUrl(project))
            assertEquals(MavenConfig.REPO_URL, MavenConfig.getRepoUrl(project, "1.0.0-2.1.21"))
            assertEquals(MavenConfig.SNAPSHOT_REPO_URL, MavenConfig.getRepoUrl(project, "1.0.0-2.1.21-SNAPSHOT"))
        }
    }

    @Test fun bothChannelsHonorTheSameRepositoryOverrides() {
        listOf("open", "internal").forEach { channel ->
            val project = repositoryProject("kuikly.maven.channel" to channel)
            assertEquals("https://example.test/releases", MavenConfig.getRepoUrl(project, "1.0.0-2.1.21"))
            assertEquals("https://example.test/snapshots", MavenConfig.getRepoUrl(project, "1.0.0-2.1.21-SNAPSHOT"))
        }
    }

    @Test fun openRepositoryDefaultsAndOverrideArePreserved() {
        val project = project("kuikly.maven.channel" to "open", "a2ui.maven.releaseUrl" to "https://example.test/releases")
        assertEquals("https://example.test/releases", MavenConfig.getRepoUrl(project, "1.0.0"))
        assertEquals(MavenConfig.SNAPSHOT_REPO_URL, MavenConfig.getRepoUrl(project, "1.0.0-SNAPSHOT"))
        assertEquals(MavenConfig.REPO_URL, MavenConfig.getRepoUrl("1.0.0"))
        assertEquals(MavenConfig.SNAPSHOT_REPO_URL, MavenConfig.getRepoUrl("1.0.0-SNAPSHOT"))
    }

    @Test fun repositoryRoutingUsesConfiguredReleaseAndSnapshotUrls() {
        val release = "https://example.test/releases"
        val snapshot = "https://example.test/snapshots"
        assertEquals(release, MavenConfig.repoUrl("1.0.0-2.1.21", release, snapshot))
        assertEquals(snapshot, MavenConfig.repoUrl("1.0.0-2.1.21-SNAPSHOT", release, snapshot))
    }

    @Test fun internalDownloadRepositoriesUseSharedConfiguration() {
        val project = repositoryProject("kuikly.maven.channel" to "internal")
        MavenRepositories.configureDependencies(project)
        val repositories = project.repositories.withType(MavenArtifactRepository::class.java)
        assertEquals(3, repositories.size)
        assertEquals(
            "https://example.test/releases",
            (project.repositories.getByName("KuiklyInternalChart") as MavenArtifactRepository).url.toString()
        )
        assertTrue(repositories.any { it.url.toString() == "https://example.test/releases" })
        assertTrue(repositories.any { it.url.toString() == "https://example.test/snapshots" })
        assertFalse(repositories.any { it.name == "TencentInternalPublic" })
    }

    @Test fun blankSharedUrlsDoNotCreateInvalidDependencyRepositories() {
        val project = repositoryProject("kuikly.maven.channel" to "internal")
        project.gradle.startParameter.projectProperties = project.gradle.startParameter.projectProperties + mapOf(
            "a2ui.maven.releaseUrl" to " ", "a2ui.maven.snapshotUrl" to " "
        )
        project.extensions.extraProperties.set("a2ui.maven.releaseUrl", "")
        project.extensions.extraProperties.set("a2ui.maven.snapshotUrl", "")
        MavenRepositories.configureDependencies(project)
        val repositories = project.repositories.withType(MavenArtifactRepository::class.java)
        assertEquals(MavenConfig.REPO_URL.isNotBlank(), repositories.any { it.name == "KuiklyInternalRelease" })
        assertEquals(MavenConfig.SNAPSHOT_REPO_URL.isNotBlank(), repositories.any { it.name == "KuiklyInternalSnapshot" })
    }

    @Test fun compatibleChartCanUseItsOwnInternalRepository() {
        val project = project(
            "kuikly.maven.channel" to "internal",
            "kuiklyChart.repositoryUrl" to "https://example.test/chart"
        )
        MavenRepositories.configureDependencies(project)
        val repository = project.repositories.getByName("KuiklyInternalChart") as MavenArtifactRepository
        assertEquals("https://example.test/chart", repository.url.toString())
    }

    @Test fun internalChartDoesNotUseAnOpenArtifactWithTheSameCoordinate() {
        val fallback = temporary.newFolder()
        val internal = temporary.newFolder()
        val project = project(
            "kuikly.maven.channel" to "internal",
            "kuiklyChart.repositoryUrl" to internal.toURI().toString()
        )
        val pom = fallback.resolve("com/tencent/kuiklybase/KuiklyChart/1.4.3-2.1.21/KuiklyChart-1.4.3-2.1.21.pom")
        pom.parentFile.mkdirs()
        pom.writeText("<project><modelVersion>4.0.0</modelVersion><groupId>com.tencent.kuiklybase</groupId><artifactId>KuiklyChart</artifactId><version>1.4.3-2.1.21</version></project>")
        project.repositories.maven { setUrl(fallback.toURI()) }
        MavenRepositories.configureDependencies(project)
        val configuration = project.configurations.create("releaseCompileClasspath")
        project.dependencies.add(configuration.name, "com.tencent.kuiklybase:KuiklyChart:1.4.3-2.1.21")
        assertTrue(configuration.incoming.resolutionResult.allDependencies.any { it is UnresolvedDependencyResult })
    }

    @Test fun internalCoordinatesDoNotFallBackToOtherRepositories() {
        val project = repositoryProject("kuikly.maven.channel" to "internal")
        val fallback = temporary.newFolder()
        val modules = listOf("com.tencent.kuikly" to "core", "com.tencent.kuikly-a2ui" to "a2ui")
        modules.forEach { (group, module) ->
            val pom = fallback.resolve("${group.replace('.', '/')}/$module/1.0/$module-1.0.pom")
            pom.parentFile.mkdirs()
            pom.writeText("<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>$module</artifactId><version>1.0</version></project>")
        }
        project.repositories.maven { setUrl(fallback.toURI()) }
        MavenRepositories.configureDependencies(project)
        listOf("KuiklyInternalRelease", "KuiklyInternalSnapshot").forEach { name ->
            (project.repositories.getByName(name) as MavenArtifactRepository).setUrl(temporary.newFolder().toURI())
        }
        val configuration = project.configurations.create("releaseCompileClasspath")
        modules.forEach { (group, module) -> project.dependencies.add(configuration.name, "$group:$module:1.0") }
        val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
        assertEquals(2, failures.size)
    }

    @Test fun openDownloadRepositoriesAreUntouched() {
        val project = project("kuikly.maven.channel" to "open")
        MavenRepositories.configureDependencies(project)
        assertTrue(project.repositories.isEmpty())
    }

    @Test fun publicationValidationOnlyResolvesProductionClasspaths() {
        listOf("releaseCompileClasspath", "iosArm64CompileKlibraries", "commonMainResolvableDependenciesMetadata").forEach {
            assertTrue(MavenRepositories.isPublicationClasspath(it))
        }
        listOf("debugCompileClasspath", "releaseUnitTestRuntimeClasspath", "commonTestResolvableDependenciesMetadata").forEach {
            assertFalse(MavenRepositories.isPublicationClasspath(it))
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
        MavenRepositories.configureDependencies(project)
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
        MavenRepositories.configureDependencies(project)
        val configuration = project.configurations.create("releaseCompileClasspath")
        project.dependencies.add(configuration.name, "example:missing:1.0")
        val failure = assertThrows(GradleException::class.java) { validateInternalDependencies(project) }
        assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
            it.message?.contains("example:missing:1.0") == true
        })
    }

    @Test fun mixedOpenGroupsAreRejectedWithoutSubstitution() {
        listOf("com.tencent.kuikly-open", "com.tencent.kuikly-a2ui-open", "com.tencent.kuikly-open.core-render-web").forEach {
            assertThrows(GradleException::class.java) { MavenRepositories.validateDependencyGroup(it) }
        }
        MavenRepositories.validateDependencyGroup("com.tencent.kuikly")
        MavenRepositories.validateDependencyGroup("com.tencent.kuiklybase")
    }

    @Test fun transitiveOpenCoreFromChartIsRejected() {
        val project = project("kuikly.maven.channel" to "internal")
        val repository = temporary.newFolder()
        val pom = repository.resolve("com/tencent/kuiklybase/KuiklyChart/1.0/KuiklyChart-1.0.pom")
        pom.parentFile.mkdirs()
        pom.writeText("""
            <project><modelVersion>4.0.0</modelVersion>
            <groupId>com.tencent.kuiklybase</groupId><artifactId>KuiklyChart</artifactId><version>1.0</version>
            <dependencies><dependency><groupId>com.tencent.kuikly-open</groupId>
            <artifactId>core</artifactId><version>1.0</version></dependency></dependencies></project>
        """.trimIndent())
        project.gradle.startParameter.projectProperties =
            project.gradle.startParameter.projectProperties + ("kuiklyChart.repositoryUrl" to repository.toURI().toString())
        MavenRepositories.configureDependencies(project)
        val configuration = project.configurations.create("releaseCompileClasspath")
        project.dependencies.add(configuration.name, "com.tencent.kuiklybase:KuiklyChart:1.0")
        val failures = configuration.incoming.resolutionResult.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
        assertTrue(failures.any { failure ->
            generateSequence<Throwable>(failure.failure) { it.cause }.any {
                it.message?.contains("Internal Maven channel cannot depend") == true
            }
        })
    }

    @Test fun internalRemoteRepositoryDoesNotFallBackToLocal() {
        val project = project("kuikly.maven.channel" to "internal")
        project.pluginManager.apply("maven-publish")
        project.version = "1.0.0-2.1.21"
        MavenRepositories.configurePublishing(project, project.extensions.getByType(PublishingExtension::class.java))
        val repositories = project.extensions.getByType(PublishingExtension::class.java).repositories
        assertEquals(1, repositories.size)
        assertEquals("maven", repositories.single().name)
        val publish = project.tasks.create("remotePublishTest", PublishToMavenRepository::class.java)
        assertTrue(publish.taskDependencies.getDependencies(publish).any { it.name == "validateRemotePublication" })
    }

    @Test fun remotePublishingRejectsSourceMode() {
        val project = project("kuikly.maven.channel" to "internal", "kuikly.useSource" to "true")
        assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
    }

    @Test fun remotePublishingRejectsMissingCredentials() {
        val project = repositoryProject("kuikly.maven.channel" to "internal", "kuikly.useSource" to "false", "a2ui.useSource" to "true")
        val failure = assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
        assertTrue(failure.message.orEmpty().contains("requires username/password"))
    }

    @Test fun remotePublishingRejectsInvalidSharedUrlEvenWithCredentials() {
        val project = repositoryProject(
            "kuikly.maven.channel" to "internal", "kuikly.useSource" to "false", "a2ui.useSource" to "true",
            "a2ui.maven.releaseUrl" to "not-a-remote-url", "username" to "test", "password" to "test"
        )
        val failure = assertThrows(GradleException::class.java) { MavenRepositories.validateRemotePublishing(project) }
        assertTrue(failure.message.orEmpty().contains("URL is missing or invalid"))
    }

    @Test fun remotePublishingAcceptsExplicitCredentials() {
        val project = repositoryProject(
            "kuikly.maven.channel" to "internal", "kuikly.useSource" to "false", "a2ui.useSource" to "true",
            "username" to "test", "password" to "test"
        )
        MavenRepositories.validateRemotePublishing(project)
    }
}
