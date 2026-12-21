package top.kagg886.pmf2.util

import kotlinx.cinterop.ExperimentalForeignApi
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
public actual val dataPath: Path by lazy {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    requireNotNull(url?.path) { "Failed to resolve NSApplicationSupportDirectory" }
        .toPath()
        .also { it.mkdirs() }
}

@OptIn(ExperimentalForeignApi::class)
public actual val cachePath: Path by lazy {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSCachesDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    requireNotNull(url?.path) { "Failed to resolve NSCachesDirectory" }
        .toPath()
        .also { it.mkdirs() }
}
