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
