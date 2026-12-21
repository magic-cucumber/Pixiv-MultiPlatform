package top.kagg886.pmf2.backend.database

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.Path
import top.kagg886.pmf2.config.BuildConfig
import top.kagg886.pmf2.backend.database.dao.AppLog
import top.kagg886.pmf2.backend.database.dao.AppLogDao
import top.kagg886.pmf2.util.absolutePath
import top.kagg886.pmf2.util.dataPath

@Database(
    entities = [
        AppLog::class,
    ],
    version = BuildConfig.DATABASE_VERSION,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appLogDao(): AppLogDao
}

// The Room compiler generates the `actual` implementations.
@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

val databasePath: Path by lazy {
    dataPath.resolve("app.db").absolutePath()
}

expect fun commonDatabaseBuilder(path: Path): RoomDatabase.Builder<AppDatabase>

fun databaseBuilder(path: Path = databasePath): RoomDatabase.Builder<AppDatabase> =
    commonDatabaseBuilder(path)
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigrationOnDowngrade()
