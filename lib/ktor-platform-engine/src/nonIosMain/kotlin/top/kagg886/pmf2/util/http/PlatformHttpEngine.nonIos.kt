package top.kagg886.pmf2.util.http

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.utils.io.KtorDsl
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

@KtorDsl
public actual fun HttpClient(block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp) {
    engine {
        config {
            ignoreSSL()
            dns(
                Dns.SYSTEM.interceptor { hostname, addresses ->
                    val addressDebugPrint = addresses.joinToString(",") { it.hostAddress }
                    Logger.withTag("OkHttp").v("query dns result: $hostname -> $addressDebugPrint")
                    addresses.sortedBy { it !is Inet4Address }
                },
            )
            eventListener(TraceEventListener())
        }
    }
    block()
}

internal fun OkHttpClient.Builder.ignoreSSL() {
    val sslContext = SSLContext.getInstance("SSL")
    val trust = @Suppress("CustomX509TrustManager") object : X509TrustManager {
        override fun checkClientTrusted(
            p0: Array<out X509Certificate>?,
            p1: String?,
        ) = Unit

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }
    sslContext.init(
        null,
        arrayOf(trust),
        SecureRandom(),
    )

    sslSocketFactory(sslContext.socketFactory, trust)
    hostnameVerifier { _, _ -> true }
}
