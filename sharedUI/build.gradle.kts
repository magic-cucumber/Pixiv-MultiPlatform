plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.kotlin.multiplatform.library")
    alias(libs.plugins.kotlinx.serialization)
    alias(libs.plugins.room)
    alias(libs.plugins.ksp)
    alias(libs.plugins.buildConfig)
}

configureAppDependencies(libs.versions.ktor.get())

kotlin {
    library(
        module = "sharedUI",
        explicitApi = false,
    )

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.ui)

            api(libs.kermit)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.datetime)
            api(libs.mkmb.core)
            api(libs.mkmb.ext)
            api(libs.androidx.lifecycle.viewmodel)
            api(libs.orbit.core)
            api(libs.orbit.viewmodel)
            api(libs.androidx.paging.common)
            api(libs.room.runtime)
            api(libs.room.paging)
            implementation(libs.androidx.sqlite.async)
            api(libs.coil)
            api(libs.coil.network.ktor)
            api(libs.ktor.client.content.negotiation)
            api(libs.ktor.client.serialization)
            api(libs.ktor.serialization.json)
            api(libs.ktor.client.logging)
            api(libs.ktor.client.encoding)
            api(libs.pixko)


            api(project(":util"))
            api(project(":lib:ktor-platform-engine"))
        }

        androidMain.dependencies {
            implementation(libs.kotlinx.coroutines.android)
        }

        jvmMain.dependencies {
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.androidx.sqlite.bundled)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

buildConfig {
    packageName("top.kagg886.pmf2.config")
    useKotlinOutput {
        internalVisibility = false
    }

    buildConfigField("DATABASE_VERSION", databaseVersion)
    buildConfigField("APP_VERSION_CODE", appVersionCode)
    buildConfigField("APP_VERSION_NAME", appVersion)
    buildConfigField("GIT_COMMIT_SHA", gitHeadCommitId())
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    with(libs.room.compiler) {
        add("kspAndroid", this)
        add("kspJvm", this)
        add("kspIosArm64", this)
        add("kspIosSimulatorArm64", this)
    }
}
