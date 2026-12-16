import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.tasks.PublishToMavenLocal
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository

object MavenRepositories {
    fun configureDependencies(project: Project) {
        if (!MavenChannel.isInternal(project)) return
        val repositories = project.repositories
        val releaseUrl = MavenConfig.getReleaseRepoUrl(project)
        val snapshotUrl = MavenConfig.getSnapshotRepoUrl(project)
        val configuredRepositories = mutableListOf<MavenArtifactRepository>()
        if (releaseUrl.isNotBlank()) {
            configuredRepositories += repositories.maven {
                name = "KuiklyInternalRelease"
                setUrl(releaseUrl)
                mavenContent { releasesOnly() }
            }
        }
        if (snapshotUrl.isNotBlank()) {
            configuredRepositories += repositories.maven {
                name = "KuiklyInternalSnapshot"
                setUrl(snapshotUrl)
                mavenContent { snapshotsOnly() }
            }
        }
        if (configuredRepositories.isNotEmpty()) {
            repositories.exclusiveContent {
                forRepositories(*configuredRepositories.toTypedArray())
                filter {
                    includeGroup(MavenConfig.INTERNAL_GROUP)
                    includeGroup(MavenConfig.INTERNAL_A2UI_GROUP)
                }
            }
        }
        val chartRepository = BuildProperties.read(project, "kuiklyChart.repositoryUrl", "KUIKLY_CHART_REPOSITORY_URL")
            ?: releaseUrl
        if (chartRepository.isNotBlank()) {
            repositories.exclusiveContent {
                forRepository {
                    repositories.maven {
                        name = "KuiklyInternalChart"
                        setUrl(chartRepository)
                    }
                }
                filter { includeModuleByRegex("com\\.tencent\\.kuiklybase", "KuiklyChart(?:-.*)?") }
            }
        }
        project.configurations.configureEach {
            resolutionStrategy.eachDependency {
                validateDependencyGroup(requested.group)
            }
            incoming.afterResolve {
                resolutionResult.allComponents.forEach { component ->
                    val id = component.id as? ModuleComponentIdentifier
                    if (id != null) validateDependencyGroup(id.group)
                }
            }
        }
    }

    fun configurePublishing(project: Project, publishing: PublishingExtension) {
        val internal = MavenChannel.isInternal(project)
        val repositoryUsername = MavenConfig.getUsername(project)
        val repositoryPassword = MavenConfig.getPassword(project)
        if (internal || (repositoryUsername.isNotEmpty() && repositoryPassword.isNotEmpty())) {
            publishing.repositories.maven {
                setUrl(MavenConfig.getRepoUrl(project, project.version.toString()))
                credentials {
                    username = repositoryUsername
                    password = repositoryPassword
                }
            }
        } else {
            publishing.repositories.mavenLocal()
        }
        val validation = project.tasks.register("validateRemotePublication") {
            group = "publishing"
            doLast { validateRemotePublishing(project) }
        }
        project.tasks.withType(PublishToMavenRepository::class.java).configureEach {
            dependsOn(validation)
        }
        if (internal) {
            val dependencies = project.tasks.register("validateInternalDependencies") {
                group = "verification"
                mustRunAfter(validation)
                doLast {
                    project.configurations.filter { configuration ->
                        configuration.isCanBeResolved && isPublicationClasspath(configuration.name)
                    }.forEach { configuration ->
                        configuration.incoming.resolutionResult.allDependencies
                            .filterIsInstance<UnresolvedDependencyResult>()
                            .forEach { throw it.failure }
                    }
                }
            }
            project.tasks.withType(PublishToMavenRepository::class.java).configureEach {
                dependsOn(dependencies)
            }
            project.tasks.withType(PublishToMavenLocal::class.java).configureEach {
                dependsOn(dependencies)
            }
        }
        project.logger.lifecycle(
            "[A2UI] ${project.path}: channel=${MavenChannel.get(project)}, " +
                "coordinate=${project.group}:${project.name}:${project.version}, " +
                "kuikly=${MavenConfig.kuiklyGroup(project)}:core:${KuiklyDep.kuiklyCoordinateVersion(project)}, " +
                "repository=${MavenConfig.getRepoUrl(project, project.version.toString())}"
        )
    }

    internal fun isPublicationClasspath(name: String): Boolean =
        !name.contains("test", ignoreCase = true) && !name.startsWith("debug", ignoreCase = true) &&
            (name.contains("compile", ignoreCase = true) || name.contains("runtime", ignoreCase = true) ||
                name.endsWith("ResolvableDependenciesMetadata"))

    internal fun validateDependencyGroup(group: String?) {
        if (group == MavenConfig.GROUP || group == MavenConfig.A2UI_GROUP ||
            group?.startsWith("${MavenConfig.GROUP}.") == true) {
            throw GradleException(
                "Internal Maven channel cannot depend on '$group'. " +
                    "Use artifacts built against ${MavenConfig.INTERNAL_GROUP}, " +
                    "including a compatible KuiklyChart (kuiklyChart.version)."
            )
        }
    }

    internal fun validateRemotePublishing(project: Project) {
        if (KuiklyDep.useSource(project) || !A2uiDep.useSource(project)) {
            throw GradleException("Remote publication requires kuikly.useSource=false and a2ui.useSource=true")
        }
        val url = MavenConfig.getRepoUrl(project, project.version.toString())
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            throw GradleException("Remote Maven repository URL is missing or invalid")
        }
        if (MavenConfig.getUsername(project).isBlank() || MavenConfig.getPassword(project).isBlank()) {
            throw GradleException("Remote Maven publication requires username/password or KUIKLY_MAVEN_USERNAME/KUIKLY_MAVEN_PASSWORD")
        }
    }
}
