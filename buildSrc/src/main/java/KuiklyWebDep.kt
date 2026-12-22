import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

object KuiklyWebDep {
    const val GROUP = "com.tencent.kuikly-open.core-render-web"
    const val REPOSITORY = "https://mirrors.tencent.com/repository/maven-tencent/"

    fun version(project: Project): String {
        val version = KuiklyDep.kuiklyCoordinateVersion(project)
        require(Version.getKotlinVersion() == "2.1.21" && Regex("\\d+\\.\\d+\\.\\d+-2\\.1\\.21").matches(version)) {
            "Web SDK requires a fixed open release built with Kotlin 2.1.21, got $version"
        }
        return version
    }

    fun renderer(project: Project): String = "$GROUP:h5:${version(project)}"

    fun validateConfiguration(project: Project) {
        require(MavenChannel.get(project) == MavenChannel.OPEN) { "Web SDK supports only kuikly.maven.channel=open" }
        require(!KuiklyDep.useSource(project)) { "Web SDK requires kuikly.useSource=false; reference checkouts are analysis-only" }
        for ((key, env) in listOf(
            "a2ui.web.rendererDir" to "A2UI_WEB_RENDERER_DIR",
            "a2ui.web.rendererCoordinate" to "A2UI_WEB_RENDERER_COORDINATE",
        )) {
            require(BuildProperties.read(project, key, env).isNullOrBlank()) {
                "$key/$env is no longer supported; renderer follows the configured Kuikly release version"
            }
        }
        version(project)
    }

    fun configureDependencies(project: Project) {
        validateConfiguration(project)
        val expectedVersion = version(project)
        project.repositories.exclusiveContent {
            forRepository {
                project.repositories.maven {
                    name = "KuiklyWebOpenRelease"
                    setUrl(REPOSITORY)
                    mavenContent { releasesOnly() }
                }
            }
            filter {
                includeGroup(MavenConfig.GROUP)
                includeGroup(GROUP)
            }
        }
        project.configurations.configureEach {
            resolutionStrategy.eachDependency {
                require(requested.group != MavenConfig.INTERNAL_GROUP &&
                    !requested.group.startsWith("${MavenConfig.INTERNAL_GROUP}.")) {
                    "Web SDK cannot consume internal Kuikly dependency: $requested"
                }
            }
            incoming.afterResolve {
                resolutionResult.allComponents.forEach { component ->
                    val id = component.id as? ModuleComponentIdentifier ?: return@forEach
                    if (id.group == MavenConfig.GROUP || id.group == GROUP) {
                        require(id.version == expectedVersion) {
                            "Web SDK Kuikly dependency version drift: $id; expected $expectedVersion"
                        }
                    }
                    require(id.group != MavenConfig.INTERNAL_GROUP &&
                        !id.group.startsWith("${MavenConfig.INTERNAL_GROUP}.")) {
                        "Web SDK resolved an internal Kuikly dependency: $id"
                    }
                }
            }
        }
    }
}
