plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    google()
    gradlePluginPortal()
}

dependencies {
    api(gradleApi())
    api(gradleKotlinDsl())

    api(libs.kotlin.gradle.plugin) {
        exclude("org.jetbrains.kotlin", "kotlin-stdlib")
        exclude("org.jetbrains.kotlin", "kotlin-stdlib-common")
        exclude("org.jetbrains.kotlin", "kotlin-reflect")
    }

    api(libs.android.gradle.plugin)
    api(libs.android.application.gradle.plugin)
    api(libs.android.library.gradle.plugin)
    api(libs.compose.multiplatform.gradle.plugin)
    api(libs.kotlin.compose.compiler.gradle.plugin)
}

gradlePlugin {
    plugins {
        create("iosXcconfig") {
            id = "top.kagg886.ios-xcconfig"
            implementationClass = "top.kagg886.build.IosXcconfigPlugin"
        }
    }
}
