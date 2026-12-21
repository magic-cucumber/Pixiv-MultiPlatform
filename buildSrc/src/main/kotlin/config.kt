import org.gradle.api.Project

val Project.useProguard: Boolean
    get() = (providers.environmentVariable("APP_PROGUARD").orNull
        ?: providers.systemProperty("APP_PROGUARD").orNull
        ?: providers.gradleProperty("app.proguard").orNull)
        ?.toBooleanStrictOrNull() ?: false

val Project.appVersion: String
    get() = providers.gradleProperty("app.version").orNull?.takeIf { it.isNotBlank() } ?: "1.0.0"

val Project.appVersionCode: Int
    get() = providers.gradleProperty("app.code").orNull?.toIntOrNull() ?: 1

val Project.databaseVersion: Int
    get() = providers.gradleProperty("database.version").orNull?.toIntOrNull() ?: 1

fun Project.gitHeadCommitId(): String {
    val execOutput = providers.exec {
        commandLine("git", "rev-parse", "HEAD")
        isIgnoreExitValue = true
    }
    return if (execOutput.result.get().exitValue == 0) {
        execOutput.standardOutput.asText.get().trim().ifBlank { "unknown" }
    } else {
        "unknown"
    }
}

fun Project.configureAppDependencies(ktorVersion: String) {
    configurations.configureEach {
        exclude(mapOf("group" to "io.ktor", "module" to "ktor-client-cio"))
        exclude(mapOf("group" to "io.netty", "module" to "*"))
        resolutionStrategy.eachDependency {
            if (requested.group == "io.ktor") {
                useVersion(ktorVersion)
                because("Keep all Ktor artifacts on the same version for Kotlin/Native linking")
            }
        }
    }
}
