plugins {
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.multiplatform")
    alias(libs.plugins.kotlinx.serialization)
}

group = "top.kagg886.pmf2.util"
version = "1.0"

kotlin {
    applyNonIosHierarchy()
    library(module = "util")
    sourceSets {
        commonMain.dependencies {
            api(libs.kermit)
            api(libs.okio)
            api(libs.ktor.client.logging)
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.datetime)
            api(libs.mkmb.core)
            api(libs.mkmb.ext)
            implementation(libs.kmp.zip)
            implementation(libs.kmp.zip.okio)
        }
        jvmMain.dependencies {
            implementation(libs.mkmb.platform.windows)
            implementation(libs.mkmb.platform.linux)
            implementation(libs.mkmb.platform.macos)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
