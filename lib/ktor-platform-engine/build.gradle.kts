plugins {
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.multiplatform")
}

group = "top.kagg886.pmf2.util.http"
version = "1.0"

kotlin {
    library(module = "util.http")
    applyNonIosHierarchy()
    sourceSets {
        commonMain.dependencies {
            api(libs.ktor.client.core)
            implementation(project(":util"))
        }
        named("nonIosMain") {
            dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
