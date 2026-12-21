package top.kagg886.pmf2.util

import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import okio.Path
import top.kagg886.mkmb.MMKV
import top.kagg886.mkmb.MMKVOptions
import top.kagg886.mkmb.initialize

public val DefaultMMKVPath: Path by lazy {
    dataPath.resolve("mmkv").also { it.mkdirs() }.absolutePath()
}

public fun initializeMMKV(path: Path = DefaultMMKVPath, logLevel: MMKVOptions.LogLevel = MMKVOptions.LogLevel.Info) {
    if (MMKV.initialized) return
    val resolvedPath = path.also { it.mkdirs() }.absolutePath()
    MMKV.initialize(resolvedPath.toString()) {
        this.logLevel = logLevel
        this.logFunc = { level, tag, message ->
            val severity = when (level) {
                MMKVOptions.LogLevel.Debug -> Severity.Debug
                MMKVOptions.LogLevel.Info -> Severity.Info
                MMKVOptions.LogLevel.Warning -> Severity.Warn
                MMKVOptions.LogLevel.Error -> Severity.Error
                MMKVOptions.LogLevel.None -> null
            }
            if (severity != null) {
                Logger.log(
                    severity = severity,
                    tag = "MMKV - $tag",
                    throwable = null,
                    message = message,
                )
            }
        }
    }
}
