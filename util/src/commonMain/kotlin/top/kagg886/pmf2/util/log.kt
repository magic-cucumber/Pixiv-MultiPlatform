package top.kagg886.pmf2.util

import co.touchlab.kermit.Logger

public val Any.logger: Logger
    get() = Logger.withTag(this::class.qualifiedName ?: this::class.simpleName ?: "Unknown")

public val String.asTaggedLogger: Logger
    get() = Logger.withTag(this)

public val Logger.asKtorLogger: io.ktor.client.plugins.logging.Logger
    get() = object : io.ktor.client.plugins.logging.Logger {
        override fun log(message: String) = d(message)
    }
