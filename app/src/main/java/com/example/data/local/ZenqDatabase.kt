package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_apps")
data class CachedAppEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val iconUrl: String,
    val repoUrl: String,
    val githubRepo: String,
    val gitlabRepo: String,
    val gitlabDomain: String,
    val codebergRepo: String,
    val releaseKeyword: String,
    val packageName: String,
    val category: String,
    val author: String,
    val downloadUrl: String,
    val screenshotsJoined: String,
    val platform: String,
    val isShizuku: Boolean,
    val latestVersion: String,
    val featured: Boolean,
    val isNew: Boolean,
    val sourceOrigin: String,
    val requiresMicroG: Boolean = false,
    val dependencyHintsJoined: String = "",
    val developer: String = "",
    val license: String = "",
    val officialSite: String = "",
    val telegram: String = "",
    val patchesJoined: String = "",
    val stars: Int? = null,
    val downloadCount: Long? = null,
    val sizeLabel: String = "",
    val isNonFree: Boolean = false,
    val tagsJoined: String = "",
    val aliasesJoined: String = "",
    val cachedAt: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val appId: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "ignored_updates")
data class IgnoredUpdateEntity(
    @PrimaryKey val packageName: String,
    val ignoredVersion: String,
    val ignoredAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "orbit_sources")
data class OrbitSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val forgeType: String,
    val repoSlug: String,
    val packageName: String,
    val latestVersion: String,
    val lastCheckedAt: Long,
    val latestAssetUrl: String,
    val releaseNotes: String,
    val checkError: String?,
)

@Entity(tableName = "download_records")
data class DownloadRecordEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val appName: String,
    val packageName: String,
    val version: String,
    val url: String,
    val fileName: String,
    val filePath: String,
    val status: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val sha256: String,
    val expectedSha256: String = "",
    val errorMessage: String?,
    val iconUrl: String,
    val timestamp: Long,
    val versionCode: Long = 0L,
)

@Entity(tableName = "tracked_installs")
data class TrackedInstallEntity(
    @PrimaryKey val packageName: String,
    val storeAppId: String,
    val appName: String,
    val repoUrl: String,
    val upstreamId: String,
    val releaseSource: String,
    val releaseKeyword: String,
    val installedVersionName: String,
    val installedVersionCode: Long,
    val selectedArchitecture: String,
    val lastSuccessfulCheckAt: Long,
    val lastCheckedVersion: String,
    val lastNotifiedVersion: String,
    val installedThroughZenq: Boolean = true,
    val lastError: String? = null,
)

@Entity(tableName = "cached_updates")
data class CachedUpdateEntity(
    @PrimaryKey val packageName: String,
    val appId: String,
    val latestVersion: String,
    val installedVersion: String,
    val releaseTitle: String,
    val changelog: String,
    val publishedAt: String,
    val forge: String,
    val htmlUrl: String,
    val assetName: String,
    val assetUrl: String,
    val assetSizeBytes: Long,
    val assetArchitecture: String,
    val assetFormat: String,
    val assetSha256: String,
    val checkedAt: Long,
    val isTrackedByZenq: Boolean,
)

@Entity(tableName = "scan_results")
data class ScanResultEntity(
    @PrimaryKey val id: String,
    val targetName: String,
    val packageName: String,
    val version: String,
    val filePath: String,
    val sha256: String,
    val sha1: String,
    val certSha256: String,
    val certSubject: String,
    val verdict: String,
    val riskScore: Int,
    val permissionCount: Int,
    val suspiciousPermissionsJoined: String,
    val findingsJson: String,
    val virusTotalSummary: String?,
    val scannedAt: Long,
)

@Entity(tableName = "local_bundles")
data class LocalBundleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val appIdsJoined: String,
    val createdAt: Long,
)

@Entity(tableName = "user_progress")
data class UserProgressEntity(
    @PrimaryKey val id: Int = 1,
    val displayName: String = "ZENQ Explorer",
    val xp: Int = 0,
    val appsViewed: Int = 0,
    val downloadsCompleted: Int = 0,
    val scansCompleted: Int = 0,
    val orbitCount: Int = 0,
    val dinoHighScore: Int = 0,
    val bundlesCreated: Int = 0,
)

@Dao
interface CachedAppDao {
    @Query("SELECT * FROM cached_apps ORDER BY name ASC")
    fun observeAll(): Flow<List<CachedAppEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedAppEntity>)

    @Query("DELETE FROM cached_apps WHERE sourceOrigin = :origin")
    suspend fun deleteByOrigin(origin: String)

    @Transaction
    suspend fun replaceByOrigin(origin: String, items: List<CachedAppEntity>) {
        deleteByOrigin(origin)
        upsertAll(items)
    }

    @Query("DELETE FROM cached_apps")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {
    @Query("SELECT appId FROM favorites ORDER BY addedAt DESC")
    fun observeIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE appId = :appId")
    suspend fun remove(appId: String)
}

@Dao
interface IgnoredUpdateDao {
    @Query("SELECT * FROM ignored_updates ORDER BY ignoredAt DESC")
    fun observeAll(): Flow<List<IgnoredUpdateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun ignore(entity: IgnoredUpdateEntity)

    @Query("DELETE FROM ignored_updates WHERE packageName = :packageName")
    suspend fun unignore(packageName: String)
}

@Dao
interface OrbitDao {
    @Query("SELECT * FROM orbit_sources ORDER BY lastCheckedAt DESC")
    fun observeAll(): Flow<List<OrbitSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OrbitSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<OrbitSourceEntity>)

    @Query("DELETE FROM orbit_sources WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM download_records ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<DownloadRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadRecordEntity)

    @Query("DELETE FROM download_records WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM download_records WHERE status IN ('COMPLETED', 'CANCELLED', 'FAILED')")
    suspend fun clearHistory()
}

@Dao
interface ScanResultDao {
    @Query("SELECT * FROM scan_results ORDER BY scannedAt DESC")
    fun observeAll(): Flow<List<ScanResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ScanResultEntity)

    @Query("DELETE FROM scan_results WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM scan_results")
    suspend fun clearAll()
}

@Dao
interface BundleDao {
    @Query("SELECT * FROM local_bundles ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<LocalBundleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalBundleEntity)

    @Query("DELETE FROM local_bundles WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM user_progress WHERE id = 1")
    fun observe(): Flow<UserProgressEntity?>

    @Query("SELECT * FROM user_progress WHERE id = 1")
    suspend fun getOnce(): UserProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: UserProgressEntity)
}

@Dao
interface TrackedInstallDao {
    @Query("SELECT * FROM tracked_installs ORDER BY appName ASC")
    fun observeAll(): Flow<List<TrackedInstallEntity>>

    @Query("SELECT * FROM tracked_installs ORDER BY appName ASC")
    suspend fun getAllOnce(): List<TrackedInstallEntity>

    @Query("SELECT * FROM tracked_installs WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): TrackedInstallEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TrackedInstallEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TrackedInstallEntity>)

    @Query("DELETE FROM tracked_installs WHERE packageName = :packageName")
    suspend fun delete(packageName: String)
}

@Dao
interface CachedUpdateDao {
    @Query("SELECT * FROM cached_updates ORDER BY checkedAt DESC")
    fun observeAll(): Flow<List<CachedUpdateEntity>>

    @Query("SELECT * FROM cached_updates ORDER BY checkedAt DESC")
    suspend fun getAllOnce(): List<CachedUpdateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedUpdateEntity>)

    @Query("DELETE FROM cached_updates WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM cached_updates")
    suspend fun clearAll()
}

@Database(
    entities = [
        CachedAppEntity::class,
        FavoriteEntity::class,
        IgnoredUpdateEntity::class,
        OrbitSourceEntity::class,
        DownloadRecordEntity::class,
        ScanResultEntity::class,
        LocalBundleEntity::class,
        UserProgressEntity::class,
        TrackedInstallEntity::class,
        CachedUpdateEntity::class,
        StoreEntity::class,
        SourceEntity::class,
        ListingEntity::class,
        ReleaseEntity::class,
        DownloadEntity::class,
        InstalledAppEntity::class,
        UpdateEntity::class,
        SourceHealthEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class ZenqDatabase : RoomDatabase() {
    abstract fun cachedAppDao(): CachedAppDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun ignoredUpdateDao(): IgnoredUpdateDao
    abstract fun orbitDao(): OrbitDao
    abstract fun downloadDao(): DownloadDao
    abstract fun scanResultDao(): ScanResultDao
    abstract fun bundleDao(): BundleDao
    abstract fun progressDao(): ProgressDao
    abstract fun trackedInstallDao(): TrackedInstallDao
    abstract fun cachedUpdateDao(): CachedUpdateDao
    abstract fun storeRegistryDao(): StoreRegistryDao
    abstract fun listingDao(): ListingDao
    abstract fun releaseCacheDao(): ReleaseCacheDao
    abstract fun downloadProvenanceDao(): DownloadProvenanceDao
    abstract fun installedAppRegistryDao(): InstalledAppRegistryDao
    abstract fun updateRecordDao(): UpdateRecordDao
    abstract fun sourceHealthDao(): SourceHealthDao

    companion object {
        @Volatile
        private var INSTANCE: ZenqDatabase? = null

        fun getInstance(context: Context): ZenqDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZenqDatabase::class.java,
                    "zenq_store.db",
                ).addMigrations(MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
