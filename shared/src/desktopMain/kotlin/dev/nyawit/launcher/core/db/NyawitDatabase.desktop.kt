package dev.nyawit.launcher.core.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.nyawit.launcher.core.platform.launcherHome
import kotlinx.coroutines.Dispatchers

@Volatile
private var cachedDesktopDb: NyawitDatabase? = null

actual fun getNyawitDatabase(platformContext: Any?): NyawitDatabase {
    cachedDesktopDb?.let { return it }
    val dbFile = launcherHome().resolve("nyawit_launcher.db")
    dbFile.parentFile?.mkdirs()
    return synchronized(Unit) {
        cachedDesktopDb ?: Room.databaseBuilder<NyawitDatabase>(
            name = dbFile.absolutePath,
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
            .also { cachedDesktopDb = it }
    }
}
