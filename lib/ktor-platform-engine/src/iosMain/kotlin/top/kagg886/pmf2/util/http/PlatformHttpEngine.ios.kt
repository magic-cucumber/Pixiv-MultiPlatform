package top.kagg886.pmf2.util.http

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.KtorNSURLSessionDelegate
import io.ktor.utils.io.KtorDsl
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration

@KtorDsl
public actual fun HttpClient(block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) {
    block()
    engine {
        val delegate = KtorNSURLSessionDelegate(challengeHandler)

        val session = NSURLSession.sessionWithConfiguration(
            configuration = NSURLSessionConfiguration
                .defaultSessionConfiguration()
                .apply { setHTTPCookieStorage(null) },
            delegate = TraceNSURLSessionDelegate(delegate),
            delegateQueue = null,
        )

        usePreconfiguredSession(session, delegate)
    }
}
