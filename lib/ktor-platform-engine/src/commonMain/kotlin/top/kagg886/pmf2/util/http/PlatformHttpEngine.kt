package top.kagg886.pmf2.util.http

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.utils.io.KtorDsl

@KtorDsl
public expect fun HttpClient(block: HttpClientConfig<*>.() -> Unit = {}): HttpClient
