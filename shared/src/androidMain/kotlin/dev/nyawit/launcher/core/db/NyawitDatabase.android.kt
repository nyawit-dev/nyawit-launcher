package dev.nyawit.launcher.core.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import dev.nyawit.launcher.core.platform.currentAppContext
import kotlinx.coroutines.Dispatchers

@Volatile
private var cachedAndroidDb: NyawitDatabase? = null

actual fun getNyawitDatabase(platformContext: Any?): NyawitDatabase {
    cachedAndroidDb?.let { return it }
    val ctx = ((platformContext as? Context) ?: currentAppContext)?.applicationContext
        ?: error("Android Context belum tersedia untuk inisialisasi NyawitDatabase")
    return synchronized(Unit) {
        cachedAndroidDb ?: Room.databaseBuilder<NyawitDatabase>(
            context = ctx,
            name = ctx.getDatabasePath("nyawit_launcher.db").absolutePath,
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
            .also { cachedAndroidDb = it }
    }
}
