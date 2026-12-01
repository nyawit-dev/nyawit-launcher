package dev.nyawit.launcher.core.db

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Transaction

@Entity(tableName = "cached_apps")
data class CachedAppEntity(
    @PrimaryKey val fullName: String,
    val name: String,
    val description: String,
    val repoUrl: String,
    val releaseUrl: String,
    val category: String,
    val packageName: String,
    val platformsCsv: String,
    val accent: Int,
    val pinned: Boolean,
    val ownerWeb: String?,
    val directDownloadUrl: String?,
    val directVersion: String?,
    val releasesUrl: String?,
    val versionsJson: String,
    val isExternalSource: Boolean,
    val sortOrder: Int,
)

@Entity(tableName = "custom_apps")
data class CustomAppEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sourceKind: String,
    val downloadUrl: String,
    val version: String,
    val packageName: String,
    val category: String,
    val description: String,
    val platformsCsv: String,
    val releasesUrl: String,
    val platformDownloadsJson: String,
)

@Entity(tableName = "catalog_meta")
data class CatalogCacheMetaEntity(
    @PrimaryKey val id: String = "default",
    val sourceUrl: String,
    val rawJson: String,
    val updatedAtMillis: Long,
)

@Dao
interface NyawitCatalogDao {
    @Query("SELECT * FROM cached_apps ORDER BY sortOrder ASC")
    suspend fun getCachedApps(): List<CachedAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCachedApps(apps: List<CachedAppEntity>)

    @Query("DELETE FROM cached_apps")
    suspend fun clearCachedApps()

    @Transaction
    suspend fun replaceCachedApps(apps: List<CachedAppEntity>) {
        clearCachedApps()
        if (apps.isNotEmpty()) {
            insertCachedApps(apps)
        }
    }

    @Query("SELECT * FROM custom_apps ORDER BY name COLLATE NOCASE ASC")
    suspend fun getCustomApps(): List<CustomAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomApp(app: CustomAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomApps(apps: List<CustomAppEntity>)

    @Query("DELETE FROM custom_apps WHERE id = :id")
    suspend fun deleteCustomApp(id: String)

    @Query("SELECT * FROM catalog_meta WHERE id = 'default' LIMIT 1")
    suspend fun getCatalogMeta(): CatalogCacheMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogMeta(meta: CatalogCacheMetaEntity)

    @Query("DELETE FROM catalog_meta")
    suspend fun clearCatalogMeta()
}

@Database(
    entities = [
        CachedAppEntity::class,
        CustomAppEntity::class,
        CatalogCacheMetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(NyawitDatabaseConstructor::class)
abstract class NyawitDatabase : RoomDatabase() {
    abstract fun catalogDao(): NyawitCatalogDao
}

@Suppress("KotlinNoActualForExpect")
expect object NyawitDatabaseConstructor : RoomDatabaseConstructor<NyawitDatabase> {
    override fun initialize(): NyawitDatabase
}

expect fun getNyawitDatabase(platformContext: Any?): NyawitDatabase
