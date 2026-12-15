import java.util.Properties

fun readMavenProperty(key: String, environmentKey: String): String? {
    fun readLocal(): String? {
        val file = File(settings.rootDir, "local.properties")
        if (!file.isFile) return null
        val properties = Properties()
        file.inputStream().use { properties.load(it) }
        return properties.getProperty(key)
    }
    return sequenceOf(
        settings.startParameter.projectProperties[key],
        System.getenv(environmentKey),
        readLocal(),
        providers.gradleProperty(key).orNull
    ).firstOrNull { !it.isNullOrBlank() }?.trim()
}

val mavenChannel = readMavenProperty("kuikly.maven.channel", "KUIKLY_MAVEN_CHANNEL") ?: "open"
require(mavenChannel == "open" || mavenChannel == "internal") {
    "kuikly.maven.channel must be 'open' or 'internal', got '$mavenChannel'"
}
println("[A2UI] kuikly.maven.channel → $mavenChannel")

if (mavenChannel == "internal") {
    dependencyResolutionManagement {
        repositories {
            val release = maven {
                name = "KuiklyInternalRelease"
                url = uri("https://mirrors.tencent.com/repository/maven/kuikly")
                mavenContent { releasesOnly() }
            }
            val snapshot = maven {
                name = "KuiklyInternalSnapshot"
                url = uri("https://mirrors.tencent.com/repository/maven/kuikly-snapshot")
                mavenContent { snapshotsOnly() }
            }
            exclusiveContent {
                forRepositories(release, snapshot)
                filter {
                    includeGroup("com.tencent.kuikly")
                    includeGroup("com.tencent.kuikly-a2ui")
                }
            }
            maven {
                name = "TencentInternalPublic"
                url = uri("https://mirrors.tencent.com/repository/maven/tencent_public")
            }
            val chartRepository = readMavenProperty("kuiklyChart.repositoryUrl", "KUIKLY_CHART_REPOSITORY_URL")
                ?: "https://mirrors.tencent.com/repository/maven/kuikly"
            exclusiveContent {
                forRepository {
                    maven {
                        name = "KuiklyInternalChart"
                        url = uri(chartRepository)
                    }
                }
                filter { includeModuleByRegex("com\\.tencent\\.kuiklybase", "KuiklyChart(?:-.*)?") }
            }
        }
    }
}
