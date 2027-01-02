package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Normalized Room schema introduced in database v5 via backward-compatible [MIGRATION_4_5].
 * All existing v4 tables (`cached_apps`, `favorites`, `ignored_updates`, `orbit_sources`,
 * `download_records`, `tracked_installs`, `cached_updates`, `scan_results`, `local_bundles`,
 * `user_progress`) remain untouched to preserve user data across upgrades.
 */

@Entity(tableName = "stores")
data class StoreEntity(
    @androidx.room.PrimaryKey val storeId: String,
    val displayName: String,
    val description: String,
    val isEnabled: Boolean = true,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "sources",
    indices = [
        Index(value = ["storeId"]),
        Index(value = ["isEnabled"]),
    ],
)
data class SourceEntity(
    @androidx.room.PrimaryKey val sourceId: String,
    val storeId: String,
    val name: String,
    val baseUrl: String,
    val capabilitiesCsv: String,
    val isOfficialApi: Boolean = false,
    val isEnabled: Boolean = true,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "listings",
    indices = [
        Index(value = ["storeId"]),
        Index(value = ["sourceId"]),
        Index(value = ["packageName"]),
        Index(value = ["name"]),
    ],
)
data class ListingEntity(
    @androidx.room.PrimaryKey val listingId: String,
    val storeId: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val description: String,
    val packageName: String,
    val developer: String,
    val latestVersion: String,
    val iconUrl: String,
    val category: String,
    val webUrl: String,
    val directDownloadUrl: String,
    val supportsDirectDownload: Boolean,
    val externalHandoffOnly: Boolean,
    val cachedAt: Long,
)

@Entity(
    tableName = "releases",
    indices = [
        Index(value = ["listingId"]),
        Index(value = ["storeId", "sourceId"]),
        Index(value = ["versionCode"]),
    ],
)
data class ReleaseEntity(
    @androidx.room.PrimaryKey val releaseId: String,
    val listingId: String,
    val storeId: String,
    val sourceId: String,
    val tagName: String,
    val versionName: String,
    val versionCode: Long,
    val title: String,
    val changelog: String,
    val publishedAt: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String,
    val etag: String = "",
    val lastModified: String = "",
    val fetchedAt: Long,
)

@Entity(
    tableName = "downloads_v2",
    indices = [
        Index(value = ["releaseKey"]),
        Index(value = ["storeId"]),
        Index(value = ["sourceId"]),
        Index(value = ["status"]),
    ],
)
data class DownloadEntity(
    @androidx.room.PrimaryKey val id: String,
    val releaseKey: String,
    val storeId: String,
    val sourceId: String,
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
    val expectedSha256: String,
    val errorMessage: String?,
    val updatedAt: Long,
)

@Entity(
    tableName = "installed_apps",
    indices = [
        Index(value = ["storeId"]),
        Index(value = ["sourceId"]),
        Index(value = ["lastVerifiedAt"]),
    ],
)
data class InstalledAppEntity(
    @androidx.room.PrimaryKey val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val signingCertSha256: String,
    val storeId: String,
    val sourceId: String,
    val installerPackage: String?,
    val lastVerifiedAt: Long,
)

@Entity(
    tableName = "updates_v2",
    indices = [
        Index(value = ["managerDomain"]),
        Index(value = ["storeId"]),
        Index(value = ["sourceId"]),
        Index(value = ["packageName"]),
    ],
)
data class UpdateEntity(
    @androidx.room.PrimaryKey val updateKey: String,
    val managerDomain: String,
    val storeId: String,
    val sourceId: String,
    val packageName: String,
    val appId: String,
    val appName: String,
    val installedVersion: String,
    val latestVersion: String,
    val latestVersionCode: Long,
    val releaseUrl: String,
    val assetUrl: String,
    val expectedSha256: String,
    val isExternalOnly: Boolean,
    val lastNotifiedVersion: String,
    val checkedAt: Long,
)

@Entity(
    tableName = "source_health",
    indices = [
        Index(value = ["storeId"]),
        Index(value = ["status"]),
    ],
)
data class SourceHealthEntity(
    @androidx.room.PrimaryKey val sourceId: String,
    val storeId: String,
    val status: String,
    val lastSuccessAt: Long,
    val lastAttemptAt: Long,
    val lastError: String?,
    val consecutiveFailures: Int,
    val rateLimitResetAtMs: Long,
)

@Dao
interface StoreRegistryDao {
    @Query("SELECT * FROM stores ORDER BY storeId ASC")
    fun observeStores(): Flow<List<StoreEntity>>

    @Query("SELECT * FROM sources ORDER BY storeId ASC, name ASC")
    fun observeSources(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE storeId = :storeId ORDER BY name ASC")
    suspend fun getSourcesForStore(storeId: String): List<SourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStores(stores: List<StoreEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<SourceEntity>)

    @Transaction
    suspend fun seedRegistry(stores: List<StoreEntity>, sources: List<SourceEntity>) {
        upsertStores(stores)
        upsertSources(sources)
    }
}

@Dao
interface ListingDao {
    @Query("SELECT * FROM listings WHERE storeId = :storeId ORDER BY name ASC")
    fun observeByStore(storeId: String): Flow<List<ListingEntity>>

    @Query(
        """
        SELECT * FROM listings
        WHERE (:storeId IS NULL OR storeId = :storeId)
          AND (LOWER(name) LIKE '%' || LOWER(:query) || '%'
            OR LOWER(packageName) LIKE '%' || LOWER(:query) || '%'
            OR LOWER(developer) LIKE '%' || LOWER(:query) || '%')
        ORDER BY name ASC
        LIMIT :limit
        """
    )
    suspend fun searchLocal(query: String, storeId: String? = null, limit: Int = 60): List<ListingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ListingEntity>)

    @Query("DELETE FROM listings WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: String)

    @Transaction
    suspend fun replaceForSource(sourceId: String, items: List<ListingEntity>) {
        deleteBySource(sourceId)
        if (items.isNotEmpty()) upsertAll(items)
    }
}

@Dao
interface ReleaseCacheDao {
    @Query("SELECT * FROM releases WHERE listingId = :listingId ORDER BY versionCode DESC, fetchedAt DESC")
    suspend fun getForListing(listingId: String): List<ReleaseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(release: ReleaseEntity)

    @Query("DELETE FROM releases WHERE sourceId = :sourceId AND fetchedAt < :olderThanMs")
    suspend fun pruneOlderThan(sourceId: String, olderThanMs: Long)
}

@Dao
interface DownloadProvenanceDao {
    @Query("SELECT * FROM downloads_v2 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads_v2 WHERE releaseKey = :releaseKey LIMIT 1")
    suspend fun findByReleaseKey(releaseKey: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads_v2 WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface InstalledAppRegistryDao {
    @Query("SELECT * FROM installed_apps ORDER BY appName ASC")
    fun observeAll(): Flow<List<InstalledAppEntity>>

    @Query("SELECT * FROM installed_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): InstalledAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<InstalledAppEntity>)
}

@Dao
interface UpdateRecordDao {
    @Query("SELECT * FROM updates_v2 WHERE managerDomain = :managerDomain ORDER BY checkedAt DESC")
    fun observeByManager(managerDomain: String): Flow<List<UpdateEntity>>

    @Query("SELECT * FROM updates_v2 WHERE managerDomain = :managerDomain ORDER BY checkedAt DESC")
    suspend fun getByManagerOnce(managerDomain: String): List<UpdateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<UpdateEntity>)

    @Query("DELETE FROM updates_v2 WHERE managerDomain = :managerDomain")
    suspend fun clearManager(managerDomain: String)

    @Transaction
    suspend fun replaceForManager(managerDomain: String, items: List<UpdateEntity>) {
        clearManager(managerDomain)
        if (items.isNotEmpty()) upsertAll(items)
    }
}

@Dao
interface SourceHealthDao {
    @Query("SELECT * FROM source_health ORDER BY storeId ASC, sourceId ASC")
    fun observeAll(): Flow<List<SourceHealthEntity>>

    @Query("SELECT * FROM source_health WHERE sourceId = :sourceId LIMIT 1")
    suspend fun get(sourceId: String): SourceHealthEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SourceHealthEntity)
}

/**
 * Backward-compatible Room migration from schema version 4 to 5.
 * Adds normalized storefront, source, listing, release, download provenance, installed app,
 * domain-separated update, and source-health tables without altering or dropping any existing user table.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `stores` (
                `storeId` TEXT NOT NULL,
                `displayName` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `isEnabled` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`storeId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sources` (
                `sourceId` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `baseUrl` TEXT NOT NULL,
                `capabilitiesCsv` TEXT NOT NULL,
                `isOfficialApi` INTEGER NOT NULL,
                `isEnabled` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sources_storeId` ON `sources` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sources_isEnabled` ON `sources` (`isEnabled`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `listings` (
                `listingId` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `sourceId` TEXT NOT NULL,
                `sourceName` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `packageName` TEXT NOT NULL,
                `developer` TEXT NOT NULL,
                `latestVersion` TEXT NOT NULL,
                `iconUrl` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `webUrl` TEXT NOT NULL,
                `directDownloadUrl` TEXT NOT NULL,
                `supportsDirectDownload` INTEGER NOT NULL,
                `externalHandoffOnly` INTEGER NOT NULL,
                `cachedAt` INTEGER NOT NULL,
                PRIMARY KEY(`listingId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listings_storeId` ON `listings` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listings_sourceId` ON `listings` (`sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listings_packageName` ON `listings` (`packageName`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_listings_name` ON `listings` (`name`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `releases` (
                `releaseId` TEXT NOT NULL,
                `listingId` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `sourceId` TEXT NOT NULL,
                `tagName` TEXT NOT NULL,
                `versionName` TEXT NOT NULL,
                `versionCode` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `changelog` TEXT NOT NULL,
                `publishedAt` TEXT NOT NULL,
                `assetName` TEXT NOT NULL,
                `downloadUrl` TEXT NOT NULL,
                `sizeBytes` INTEGER NOT NULL,
                `expectedSha256` TEXT NOT NULL,
                `etag` TEXT NOT NULL,
                `lastModified` TEXT NOT NULL,
                `fetchedAt` INTEGER NOT NULL,
                PRIMARY KEY(`releaseId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_releases_listingId` ON `releases` (`listingId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_releases_storeId_sourceId` ON `releases` (`storeId`, `sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_releases_versionCode` ON `releases` (`versionCode`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `downloads_v2` (
                `id` TEXT NOT NULL,
                `releaseKey` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `sourceId` TEXT NOT NULL,
                `appId` TEXT NOT NULL,
                `appName` TEXT NOT NULL,
                `packageName` TEXT NOT NULL,
                `version` TEXT NOT NULL,
                `url` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `filePath` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `downloadedBytes` INTEGER NOT NULL,
                `totalBytes` INTEGER NOT NULL,
                `sha256` TEXT NOT NULL,
                `expectedSha256` TEXT NOT NULL,
                `errorMessage` TEXT,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_v2_releaseKey` ON `downloads_v2` (`releaseKey`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_v2_storeId` ON `downloads_v2` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_v2_sourceId` ON `downloads_v2` (`sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_v2_status` ON `downloads_v2` (`status`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `installed_apps` (
                `packageName` TEXT NOT NULL,
                `appName` TEXT NOT NULL,
                `versionName` TEXT NOT NULL,
                `versionCode` INTEGER NOT NULL,
                `signingCertSha256` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `sourceId` TEXT NOT NULL,
                `installerPackage` TEXT,
                `lastVerifiedAt` INTEGER NOT NULL,
                PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_installed_apps_storeId` ON `installed_apps` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_installed_apps_sourceId` ON `installed_apps` (`sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_installed_apps_lastVerifiedAt` ON `installed_apps` (`lastVerifiedAt`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `updates_v2` (
                `updateKey` TEXT NOT NULL,
                `managerDomain` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `sourceId` TEXT NOT NULL,
                `packageName` TEXT NOT NULL,
                `appId` TEXT NOT NULL,
                `appName` TEXT NOT NULL,
                `installedVersion` TEXT NOT NULL,
                `latestVersion` TEXT NOT NULL,
                `latestVersionCode` INTEGER NOT NULL,
                `releaseUrl` TEXT NOT NULL,
                `assetUrl` TEXT NOT NULL,
                `expectedSha256` TEXT NOT NULL,
                `isExternalOnly` INTEGER NOT NULL,
                `lastNotifiedVersion` TEXT NOT NULL,
                `checkedAt` INTEGER NOT NULL,
                PRIMARY KEY(`updateKey`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_updates_v2_managerDomain` ON `updates_v2` (`managerDomain`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_updates_v2_storeId` ON `updates_v2` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_updates_v2_sourceId` ON `updates_v2` (`sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_updates_v2_packageName` ON `updates_v2` (`packageName`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `source_health` (
                `sourceId` TEXT NOT NULL,
                `storeId` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `lastSuccessAt` INTEGER NOT NULL,
                `lastAttemptAt` INTEGER NOT NULL,
                `lastError` TEXT,
                `consecutiveFailures` INTEGER NOT NULL,
                `rateLimitResetAtMs` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_health_storeId` ON `source_health` (`storeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_health_status` ON `source_health` (`status`)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `download_records` ADD COLUMN `versionCode` INTEGER NOT NULL DEFAULT 0")
    }
}
