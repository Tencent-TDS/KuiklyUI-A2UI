import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KuiklyWebDepTest {
    @Rule @JvmField
    val temporary = TemporaryFolder()

    private fun project(vararg properties: Pair<String, String>): Project {
        val project = ProjectBuilder.builder().withProjectDir(temporary.newFolder()).build()
        project.gradle.startParameter.projectProperties = mapOf(
            "kuikly.maven.channel" to "open",
            "kuikly.useSource" to "false",
            "kuikly.artifactVersion" to "2.30.0-2.1.21",
            *properties,
        )
        return project
    }

    private fun writePom(repository: java.io.File, group: String, module: String, version: String) {
        val pom = repository.resolve("${group.replace('.', '/')}/$module/$version/$module-$version.pom")
        pom.parentFile.mkdirs()
        pom.writeText("<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>$module</artifactId><version>$version</version></project>")
    }

    @Test fun unifiedOpenRepositoryResolvesCoreRendererPlatformsAndChartTogether() {
        listOf(false, true).forEach { webFirst ->
            val repository = temporary.newFolder()
            val project = project()
            val version = "2.30.0-2.1.21"
            val modules = listOf(
                MavenConfig.GROUP to "core",
                MavenConfig.GROUP to "core-js",
                KuiklyWebDep.GROUP to "h5",
                KuiklyWebDep.GROUP to "h5-js",
                KuiklyWebDep.GROUP to "base",
                KuiklyWebDep.GROUP to "base-js"
            )
            val chartModules = listOf("KuiklyChart", "KuiklyChart-js")
            modules.forEach { (group, module) -> writePom(repository, group, module, version) }
            chartModules.forEach { writePom(repository, "com.tencent.kuiklybase", it, "1.4.3-2.1.21") }
            if (webFirst) KuiklyWebDep.configureDependencies(project)
            MavenRepositories.configureDependencies(project, repository.toURI().toString())
            if (!webFirst) KuiklyWebDep.configureDependencies(project)
            val selected = project.repositories.withType(MavenArtifactRepository::class.java).single()
            assertEquals("KuiklyOpen", selected.name)
            assertEquals(repository.toURI(), selected.url)
            val configuration = project.configurations.create("releaseCompileClasspath")
            modules.forEach { (group, module) -> project.dependencies.add(configuration.name, "$group:$module:$version") }
            chartModules.forEach { project.dependencies.add(configuration.name, "com.tencent.kuiklybase:$it:1.4.3-2.1.21") }
            assertEquals(0, configuration.incoming.resolutionResult.allDependencies
                .filterIsInstance<UnresolvedDependencyResult>().size)
        }
    }

    @Test fun webConfigurationDoesNotCreateOrChangeRepositories() {
        val project = project()
        KuiklyWebDep.configureDependencies(project)
        assertTrue(project.repositories.isEmpty())
        val repository = project.repositories.maven { setUrl(temporary.newFolder().toURI()) }
        val url = repository.url
        KuiklyWebDep.configureDependencies(project)
        assertEquals(listOf(repository), project.repositories.toList())
        assertEquals(url, repository.url)
    }

    @Test fun resolvedCoreAndRendererVersionDriftCannotBypassValidation() {
        listOf(MavenConfig.GROUP to "core-js", KuiklyWebDep.GROUP to "h5", KuiklyWebDep.GROUP to "base-js")
            .forEach { (group, module) ->
                val repository = temporary.newFolder()
                val project = project()
                writePom(repository, group, module, "2.31.0-2.1.21")
                MavenRepositories.configureDependencies(project, repository.toURI().toString())
                KuiklyWebDep.configureDependencies(project)
                val configuration = project.configurations.create("releaseCompileClasspath")
                configuration.resolutionStrategy.eachDependency {
                    if (requested.group == group && requested.name == module) useVersion("2.31.0-2.1.21")
                }
                project.dependencies.add(configuration.name, "$group:$module:2.30.0-2.1.21")
                val failure = assertThrows(Exception::class.java) { configuration.incoming.resolutionResult.allComponents }
                assertTrue(generateSequence<Throwable>(failure) { it.cause }.any {
                    it.message?.contains("Web SDK Kuikly dependency version drift") == true &&
                        it.message?.contains("expected 2.30.0-2.1.21") == true
                })
            }
    }

    @Test fun rendererUsesConfiguredCoreVersion() {
        val project = project()
        KuiklyWebDep.validateConfiguration(project)
        assertEquals("com.tencent.kuikly-open.core-render-web:h5:2.30.0-2.1.21", KuiklyWebDep.renderer(project))
        assertEquals("com.tencent.kuikly-open.core-render-web:h5:2.31.0-2.1.21",
            KuiklyWebDep.renderer(project("kuikly.artifactVersion" to "2.31.0-2.1.21")))
    }

    @Test fun rejectsInternalChannelAndSourceMode() {
        assertThrows(IllegalArgumentException::class.java) {
            KuiklyWebDep.validateConfiguration(project("kuikly.maven.channel" to "internal"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            KuiklyWebDep.validateConfiguration(project("kuikly.useSource" to "true"))
        }
    }

    @Test fun rejectsLegacyRendererOverrides() {
        for ((key, value) in listOf("a2ui.web.rendererDir" to "/reference-only", "a2ui.web.rendererCoordinate" to "other:renderer:1.0")) {
            assertThrows(IllegalArgumentException::class.java) { KuiklyWebDep.validateConfiguration(project(key to value)) }
        }
    }

    @Test fun rejectsNonReleaseVersionsAndDifferentKotlinAbi() {
        for (version in listOf("2.30.0-2.1.21-SNAPSHOT", "2.+", "latest.release", "2.30.0-2.0.21")) {
            assertThrows(IllegalArgumentException::class.java) {
                KuiklyWebDep.validateConfiguration(project("kuikly.artifactVersion" to version))
            }
        }
    }
}
