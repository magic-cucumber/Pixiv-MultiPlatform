package top.kagg886.pmf2.util

import okio.Path
import okio.Path.Companion.toOkioPath
import java.io.File

public actual val dataPath: Path by lazy {
    File(System.getProperty("user.home"))
        .resolve(".config")
        .resolve("pmf2")
        .toOkioPath()
        .also { it.mkdirs() }
}

public actual val cachePath: Path by lazy {
    dataPath.resolve("cache").also { it.mkdirs() }
}
