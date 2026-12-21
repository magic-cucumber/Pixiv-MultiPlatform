package top.kagg886.pmf2

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import co.touchlab.kermit.Logger as KermitLogger
import co.touchlab.kermit.Severity
import coil3.ImageLoader
import coil3.key.Keyer
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.util.Logger
import okio.ByteString.Companion.toByteString
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.util.http.HttpClient

val LocalDatabase = compositionLocalOf<AppDatabase> { error("AppDatabase not provided") }

@Composable
fun App() {}

fun ImageLoader.Builder.installCoilConfig(): ImageLoader.Builder = this
    .logger(
        object : Logger {
            override var minLevel: Logger.Level = Logger.Level.Verbose
            override fun log(
                tag: String,
                level: Logger.Level,
                message: String?,
                throwable: Throwable?,
            ) = KermitLogger.log(
                severity = Severity.valueOf(level.name),
                tag = "Coil - $tag",
                throwable = throwable,
                message = message ?: "",
            )
        }
    )
    .components {
        add(
            Keyer<ByteArray> { data, _ -> data.toByteString().sha256().hex() }
        )
        add(
            KtorNetworkFetcherFactory(httpClient = { HttpClient() })
        )
    }
