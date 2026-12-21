package top.kagg886.pmf2.androidApp

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composer
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import coil3.ImageLoader
import coil3.SingletonImageLoader
import top.kagg886.pmf2.backend.database.AppDatabase
import top.kagg886.pmf2.backend.database.databaseBuilder
import top.kagg886.pmf2.backend.database.logger.registerKermitLoggerIfExists
import top.kagg886.pmf2.installCoilConfig
import top.kagg886.pmf2.util.initializeMMKV

public class PMFApplication : Application(), SingletonImageLoader.Factory {
    public lateinit var database: AppDatabase
        private set

    public override fun onCreate() {
        super.onCreate()
        Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)
        database = databaseBuilder().build()
        registerKermitLoggerIfExists(database.appLogDao())
        initializeMMKV()
    }

    public override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .installCoilConfig()
            .build()
}
