import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.tasks.PublishToMavenLocal
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository

object MavenRepositories {
    const val OPEN_CHART_REPOSITORY = "https://mirrors.tencent.com/repository/maven/kuikly-open/"

    fun configureDependencies(project: Project) {
        val internal = MavenChannel.isInternal(project)
        val repositories = project.repositories
        if (internal) configureInternalRepositories(project)
        val chartRepository = BuildProperties.read(project, "kuiklyChart.repositoryUrl", "KUIKLY_CHART_REPOSITORY_URL")
            ?: if (internal) MavenConfig.getReleaseRepoUrl(project) else OPEN_CHART_REPOSITORY
        if (chartRepository.isBlank()) {
            throw GradleException(
                "Internal KuiklyChart repository is missing. " +
                    "Configure kuiklyChart.repositoryUrl or a2ui.maven.releaseUrl; " +
                    "Chart cannot fall back to an open repository."
            )
        }
        repositories.exclusiveContent {
            forRepository {
                repositories.maven {
                    name = if (internal) "KuiklyInternalChart" else "KuiklyOpenChart"
                    setUrl(chartRepository)
                }
            }
            filter { includeModuleByRegex("com\\.tencent\\.kuiklybase", "KuiklyChart(?:-.*)?") }
        }
        project.configurations.configureEach {
            resolutionStrategy.eachDependency {
                validateDependencyGroup(requested.group, internal)
            }
            incoming.afterResolve {
                resolutionResult.allComponents.forEach { component ->
                    val id = component.id as? ModuleComponentIdentifier
                    if (id != null) validateDependencyGroup(id.group, internal)
                }
            }
        }
    }

    private fun configureInternalRepositories(project: Project) {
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
        val dependencies = project.tasks.register(if (internal) "validateInternalDependencies" else "validateOpenDependencies") {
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

    internal fun validateDependencyGroup(group: String?, internal: Boolean) {
        val forbiddenGroups = if (internal) {
            listOf(MavenConfig.GROUP, MavenConfig.A2UI_GROUP)
        } else {
            listOf(MavenConfig.INTERNAL_GROUP, MavenConfig.INTERNAL_A2UI_GROUP)
        }
        if (forbiddenGroups.any { group == it || group?.startsWith("$it.") == true }) {
            val channel = if (internal) "Internal" else "Open"
            val coreGroup = if (internal) MavenConfig.INTERNAL_GROUP else MavenConfig.GROUP
            throw GradleException(
                "$channel Maven channel cannot depend on '$group'. " +
                    "Use artifacts built against $coreGroup. " +
                    "Check the KuiklyChart repository (kuiklyChart.repositoryUrl) and its POM/Gradle module metadata; " +
                    "the same Chart version must resolve from the selected channel's repository."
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
