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
