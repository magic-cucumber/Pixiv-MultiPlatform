import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.application
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import top.kagg886.pmf2.App
import top.kagg886.pmf2.LocalDatabase
import top.kagg886.pmf2.backend.database.databaseBuilder
import top.kagg886.pmf2.backend.database.logger.registerKermitLoggerIfExists
import top.kagg886.pmf2.installCoilConfig
import top.kagg886.pmf2.util.asTaggedLogger
import top.kagg886.pmf2.util.initializeMMKV
import java.awt.Dimension

@OptIn(ExperimentalComposeUiApi::class)
public fun main() {
    val logger = "DesktopMain".asTaggedLogger
    Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)

    val database = databaseBuilder().build()
    registerKermitLoggerIfExists(database.appLogDao())
    initializeMMKV()

    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        logger.e(throwable) { "Uncaught exception on thread ${thread.name}" }
    }

    application {
        CompositionLocalProvider(
            LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory {
                WindowExceptionHandler { throwable ->
                    logger.e(throwable) { "Unhandled window exception" }
                }
            },
        ) {
            Window(
                title = "Pixiv-MultiPlatform",
                onCloseRequest = ::exitApplication,
            ) {
                window.minimumSize = Dimension(350, 600)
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
}
