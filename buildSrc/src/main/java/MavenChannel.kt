import org.gradle.api.GradleException
import org.gradle.api.Project

object MavenChannel {
    const val KEY = "kuikly.maven.channel"
    const val ENV = "KUIKLY_MAVEN_CHANNEL"
    const val OPEN = "open"
    const val INTERNAL = "internal"

    fun get(project: Project): String = parse(BuildProperties.read(project, KEY, ENV))

    fun isInternal(project: Project): Boolean = get(project) == INTERNAL

    internal fun parse(value: String?): String {
        val channel = value?.trim()?.takeIf { it.isNotEmpty() } ?: OPEN
        if (channel != OPEN && channel != INTERNAL) {
            throw GradleException("$KEY must be 'open' or 'internal', got '$channel'")
        }
        return channel
    }
}
