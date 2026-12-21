@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package top.kagg886.pmf2

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import androidx.compose.ui.window.ComposeUIViewController
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import platform.UIKit.UIViewController
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.backend.database.databaseBuilder
import top.kagg886.pmf2.backend.database.logger.registerKermitLoggerIfExists
import top.kagg886.pmf2.util.asTaggedLogger
import top.kagg886.pmf2.util.initializeMMKV
import kotlin.experimental.ExperimentalNativeApi

private val logger = "IosApplication".asTaggedLogger

class IosApplication {
    @OptIn(ExperimentalNativeApi::class)
    private val db: AppDatabase by lazy {
        Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)
        setUnhandledExceptionHook { throwable ->
            logger.a(throwable) { "App crashed" }
        }
        databaseBuilder().build().also { database ->
            registerKermitLoggerIfExists(database.appLogDao())
            initializeMMKV()
        }
    }

    fun appController(): UIViewController {
        val database = db
        return ComposeUIViewController {
            setSingletonImageLoaderFactory { context ->
                ImageLoader.Builder(context)
                    .installCoilConfig()
                    .build()
            }
            CompositionLocalProvider(LocalDatabase provides database) {
                App()
            }
        }
    }
}
