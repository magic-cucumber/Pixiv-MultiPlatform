// Core KMP / AGP / Compose plugins are managed by buildSrc.
plugins {
    alias(libs.plugins.benmanes.versions)
    alias(libs.plugins.version.catalog.update)
    alias(libs.plugins.kotlinx.serialization).apply(false)
    alias(libs.plugins.room).apply(false)
    alias(libs.plugins.ksp).apply(false)
    alias(libs.plugins.buildConfig).apply(false)
}

// Work around Gradle retaining a stale problems report between invocations.
gradle.taskGraph.whenReady {
    rootProject.layout.buildDirectory.file("reports/problems/problems-report.html").get().asFile.delete()
}
