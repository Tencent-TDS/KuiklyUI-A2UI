import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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

    @Test fun webAndChartExclusiveRepositoriesCanResolveTogether() {
        val repository = temporary.newFolder()
        val project = project("kuiklyChart.repositoryUrl" to repository.toURI().toString())
        val modules = listOf(
            MavenConfig.GROUP to "core",
            KuiklyWebDep.GROUP to "h5",
            "com.tencent.kuiklybase" to "KuiklyChart"
        )
        modules.forEach { (group, module) ->
            val pom = repository.resolve("${group.replace('.', '/')}/$module/2.30.0-2.1.21/$module-2.30.0-2.1.21.pom")
            pom.parentFile.mkdirs()
            pom.writeText("<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>$module</artifactId><version>2.30.0-2.1.21</version></project>")
        }
        KuiklyWebDep.configureDependencies(project)
        MavenRepositories.configureDependencies(project)
        (project.repositories.getByName("KuiklyWebOpenRelease") as org.gradle.api.artifacts.repositories.MavenArtifactRepository)
            .setUrl(repository.toURI())
        val configuration = project.configurations.create("releaseCompileClasspath")
        modules.forEach { (group, module) -> project.dependencies.add(configuration.name, "$group:$module:2.30.0-2.1.21") }
        assertEquals(0, configuration.incoming.resolutionResult.allDependencies
            .filterIsInstance<org.gradle.api.artifacts.result.UnresolvedDependencyResult>().size)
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
