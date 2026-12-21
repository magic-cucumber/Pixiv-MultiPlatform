package top.kagg886.pmf2.backend.database

import androidx.room3.Room
import androidx.room3.RoomDatabase
import okio.Path
import top.kagg886.pmf2.util.requireAndroidContext

actual fun commonDatabaseBuilder(path: Path): RoomDatabase.Builder<AppDatabase> =
    Room.databaseBuilder<AppDatabase>(
        name = path.toString(),
        context = requireAndroidContext(),
    )
