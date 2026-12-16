import org.gradle.api.Project

object KuiklyChartDep {
    fun version(project: Project): String =
        BuildProperties.read(project, "kuiklyChart.version", "KUIKLY_CHART_VERSION")
            ?: defaultVersion(Version.getKotlinVersion(), MavenChannel.isInternal(project))

    internal fun defaultVersion(kotlin: String, internal: Boolean): String {
        val suffix = if (internal && kotlin == "2.0.21-KBA-010") "2.0.21-mini-009" else kotlin
        return "1.4.3-$suffix"
    }
}
