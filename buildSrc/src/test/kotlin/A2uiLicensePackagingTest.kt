import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class A2uiLicensePackagingTest {
    @Rule @JvmField
    val temporary = TemporaryFolder()

    private fun project(name: String): Project {
        val root = ProjectBuilder.builder().withProjectDir(temporary.newFolder()).build()
        root.file("LICENSE").writeText("Apache License 2.0")
        root.file("THIRD_PARTY_LICENSES").writeText("Third-party notices")
        root.file("licenses").mkdirs()
        root.file("licenses/KuiklyUI-LICENSE").writeText("Upstream license")
        return ProjectBuilder.builder().withName(name).withParent(root).build()
    }

    @Test fun ownPublicationsIncludeIndependentLicenseBundle() {
        for (name in listOf("a2ui", "a2ui-render-android", "a2ui-render-web")) {
            val project = project(name)
            project.configureA2uiLicensePackaging()
            project.pluginManager.apply("maven-publish")
            val publication = project.extensions.getByType(PublishingExtension::class.java)
                .publications.create("release", MavenPublication::class.java)
            val bundle = project.tasks.getByName("a2uiLicenseBundle") as Zip
            assertEquals("licenses", bundle.archiveClassifier.get())
            assertEquals(setOf("LICENSE", "THIRD_PARTY_LICENSES", "KuiklyUI-LICENSE"), bundle.source.files.map { it.name }.toSet())
            assertEquals(listOf("licenses"), publication.artifacts.map { it.classifier })
            val jar = project.tasks.create("sampleJar", Jar::class.java)
            assertTrue(jar.source.files.containsAll(bundle.source.files))
        }
    }

    @Test fun upstreamAndDemoProjectsAreNotRelicensed() {
        for (name in listOf("core", "core-render-android", "compose", "demo")) {
            val project = project(name)
            project.configureA2uiLicensePackaging()
            assertFalse(project.tasks.names.contains("a2uiLicenseBundle"))
        }
    }
}
