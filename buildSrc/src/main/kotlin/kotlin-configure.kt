import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Action
import org.gradle.api.plugins.ExtensionAware
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

fun KotlinMultiplatformExtension.library(
    module: String,
    explicitApi: Boolean = true,
    android: KotlinMultiplatformAndroidLibraryTarget.() -> Unit = {},
    jvm: KotlinJvmTarget.() -> Unit = {},
    ios: KotlinNativeTarget.() -> Unit = {},
) {
    if (explicitApi) {
        explicitApi()
    }
    jvmToolchain(25)

    (this as ExtensionAware).extensions.configure(
        "android",
        Action<KotlinMultiplatformAndroidLibraryTarget> {
            namespace = if (module.isBlank()) "top.kagg886.pmf2" else "top.kagg886.pmf2.$module"
            compileSdk {
                version = release(37) {
                    minorApiLevel = 1
                }
            }
            minSdk = 28
            withHostTest {}
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_25)
            }

            android.invoke(this)
        },
    )

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
        }
        jvm.invoke(this)
    }

    iosArm64(ios)
    iosSimulatorArm64(ios)

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
        optIn.addAll("kotlin.time.ExperimentalTime")
    }
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun KotlinMultiplatformExtension.applyNonIosHierarchy() {
    applyHierarchyTemplate {
        common {
            group("nonIos") {
                withCompilations { compilation ->
                    compilation.target.name == "android" || compilation.target.name == "jvm"
                }
            }
            group("ios") {
                withIos()
            }
        }
    }
}
