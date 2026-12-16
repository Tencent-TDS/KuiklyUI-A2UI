import org.gradle.api.Project
import java.io.File
import java.util.Properties

object BuildProperties {
    fun read(project: Project, key: String, environmentKey: String): String? = resolve(
        project.gradle.startParameter.projectProperties[key],
        System.getenv(environmentKey),
        readFile(File(project.rootDir, "local.properties"), key),
        project.findProperty(key) as? String
    )

    internal fun resolve(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    private fun readFile(file: File, key: String): String? {
        if (!file.isFile) return null
        val properties = Properties()
        file.inputStream().use { properties.load(it) }
        return properties.getProperty(key)
    }
}
