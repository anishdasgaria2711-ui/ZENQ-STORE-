package com.example.domain

import androidx.compose.runtime.Immutable

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Charcoal"),
    DUSK("Dusk"),
    OLED("OLED Black"),
    LIGHT("Light"),
}

enum class AnimationMode(val label: String, val subtitle: String) {
    FULL("Full Animations", "Expressive springs, floating accents, transitions & Lottie feedback"),
    REDUCED("Reduced Animations", "Quick subtle fades; pauses decorative loops"),
    OFF("Disable Decorative", "Minimal instant motion; respects accessibility needs"),
}

@Immutable
data class HomeDiscoverySections(
    val trendingNow: List<StoreApp> = emptyList(),
    val mostDownloaded: List<StoreApp> = emptyList(),
    val popularApps: List<StoreApp> = emptyList(),
    val newAndRising: List<StoreApp> = emptyList(),
    val recentlyUpdated: List<StoreApp> = emptyList(),
    val newlyAdded: List<StoreApp> = emptyList(),
    val recommendedApps: List<StoreApp> = emptyList(),
    val productivity: List<StoreApp> = emptyList(),
    val entertainment: List<StoreApp> = emptyList(),
    val communication: List<StoreApp> = emptyList(),
    val photography: List<StoreApp> = emptyList(),
    val toolsAndUtilities: List<StoreApp> = emptyList(),
    val securityAndPrivacy: List<StoreApp> = emptyList(),
    val customization: List<StoreApp> = emptyList(),
    val openSourceDiscoveries: List<StoreApp> = emptyList(),
    val spotlight: List<StoreApp> = emptyList(),
    val categoryCounts: List<Pair<String, Int>> = emptyList(),
    val mostStarred: List<StoreApp> = emptyList(),
    val resolvedBundles: List<Pair<CuratedBundle, List<StoreApp>>> = emptyList(),
    val newArrivals: List<StoreApp> = emptyList(),
    val hiddenGems: List<StoreApp> = emptyList(),
    val topByCategory: List<Pair<String, List<StoreApp>>> = emptyList(),
)

enum class PalettePreset(val label: String, val orionId: String) {
    ORION("Orion", "orion"),
    OCEAN("Ocean", "ocean"),
    FOREST("Forest", "forest"),
    SUNSET("Sunset", "sunset"),
    ROSE("Rose", "rose"),
    MONO("Mono", "mono"),
    GRAPE("Grape", "grape"),
    MINT("Mint", "mint"),
    EMBER("Ember", "ember"),
    AMBER("Amber", "amber"),
    CYBER("Cyber", "cyber"),
    MIDNIGHT("Midnight", "midnight"),
    LIME("Lime", "lime"),
    COCOA("Cocoa", "cocoa"),
}

enum class InstallerMethod(val label: String, val subtitle: String) {
    STANDARD("PackageInstaller", "Native Android install confirmation prompt"),
    SHIZUKU("Shizuku (Guided)", "Requires Shizuku app running & authorized"),
    DHIZUKU("Dhizuku (Guided)", "Requires Dhizuku device-owner setup"),
    WIRELESS_ADB("Wireless ADB", "Guided pairing via Developer Options"),
}

enum class SortOption(val label: String) {
    RELEVANCE("Best Match"),
    MOST_STARRED("Most Starred"),
    MOST_DOWNLOADED("Most Downloaded"),
    NEWEST("Recently Added"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    CATEGORY("Category"),
    SOURCE("Source Forge"),
    INSTALLED_FIRST("Installed First"),
}

enum class StoreCollectionFilter(val label: String) {
    ALL("All"),
    GOOGLE_APPS("Google Apps"),
    YOUTUBE("YouTube"),
    YOUTUBE_MUSIC("YouTube Music"),
    MORPHE("Morphe"),
    REVANCED("ReVanced"),
    COMPANIONS("Companion Apps"),
}

data class CuratedBundle(
    val id: String,
    val title: String,
    val description: String,
    val badge: String,
    val appIds: List<String>,
)

data class StoreConfigData(
    val announcement: String = "",
    val latestStoreVersion: String = "",
    val curatedSpotlightIds: List<String> = emptyList(),
    val recommendedBundles: List<CuratedBundle> = emptyList(),
)

enum class ForgeType(val label: String) {
    GITHUB("GitHub"),
    GITLAB("GitLab"),
    CODEBERG("Codeberg"),
    DIRECT("Direct URL"),
    WEBSITE("Website"),
    UNKNOWN("Unknown"),
}

enum class StoreFilterMode(val label: String) {
    ALL("All Sources"),
    TRENDING("Trending"),
    POPULAR("Popular"),
    NEW("New"),
    RECENTLY_UPDATED("Recently Updated"),
    OPEN_SOURCE("Open Source"),
    GENUINE("Genuine"),
    COMMUNITY("Community"),
}

enum class AppTab(val label: String) {
    STORE("Store"),
    MODDED("Modded"),
    SEARCH("Search"),
    MY_APPS("My Apps"),
    ORBIT("Orbit"),
    XTRA("Xtra"),
}

sealed interface ZenqRoute {
    data object Main : ZenqRoute
    data object Updates : ZenqRoute
    data object StoreUpdates : ZenqRoute
    data class AppDetail(val appId: String, val sourceHint: String = "store") : ZenqRoute
    data class CatalogueAppDetail(val stableId: String) : ZenqRoute
    data object Sentinel : ZenqRoute
    data object ShizukuCatalog : ZenqRoute
    data object MagiskModules : ZenqRoute
    data object AdvancedTools : ZenqRoute
    data object AiAssistant : ZenqRoute
    data object Profile : ZenqRoute
    data object Settings : ZenqRoute
    data object DinoRun : ZenqRoute
    data object Bundles : ZenqRoute
    data object Privacy : ZenqRoute
    data object About : ZenqRoute
    data object Marketplace : ZenqRoute
    data object SourceTransparency : ZenqRoute
}

enum class StorePlatform(val label: String) {
    ALL("All"),
    ANDROID("Android"),
    ANDROID_TV("Android TV"),
    WINDOWS("Windows"),
}

data class UpdateEntry(
    val app: StoreApp,
    val installed: InstalledAppInfo,
    val release: ReleaseInfo,
    val recommendedAsset: ReleaseAsset?,
    val lastCheckedAt: Long = System.currentTimeMillis(),
    val isTrackedByZenq: Boolean = false,
)

enum class UpdateCheckPhase(val label: String) {
    IDLE("Ready"),
    CHECKING("Checking for updates…"),
    PROCESSING("Comparing installed versions…"),
    COMPLETED("Check complete"),
    FAILED("Check failed"),
}

enum class SourceCheckPhase {
    PENDING,
    CHECKING,
    DONE,
    FAILED,
}

data class UpdateSourceStatus(
    val sourceId: String,
    val sourceName: String,
    val phase: SourceCheckPhase = SourceCheckPhase.PENDING,
    val checkedCount: Int = 0,
    val updatesFound: Int = 0,
    val errorMessage: String? = null,
)

data class UpdateCheckState(
    val isChecking: Boolean = false,
    val lastCheckedAt: Long = 0L,
    val checkedCount: Int = 0,
    val errorMessage: String? = null,
    val phase: UpdateCheckPhase = UpdateCheckPhase.IDLE,
    val updatesFoundCount: Int = 0,
    val failedCount: Int = 0,
    val sourceStatuses: List<UpdateSourceStatus> = emptyList(),
)

sealed interface CardActionStatus {
    data object DownloadLatest : CardActionStatus
    data object OpenApp : CardActionStatus
    data class UpdateAvailable(val latestVersion: String) : CardActionStatus
    data object Resolving : CardActionStatus
    data class Downloading(val task: DownloadTask) : CardActionStatus
    data class InstallReady(val task: DownloadTask) : CardActionStatus
    data class Failed(val message: String) : CardActionStatus
}

data class StoreApp(
    val id: String,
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
    val screenshots: List<String>,
    val platform: String,
    val isShizuku: Boolean = false,
    val latestVersion: String = "",
    val featured: Boolean = false,
    val isNew: Boolean = false,
    val sourceOrigin: String = "Orion-Data",
    val requiresMicroG: Boolean = false,
    val dependencyHints: List<String> = emptyList(),
    val developer: String = "",
    val license: String = "",
    val officialSite: String = "",
    val telegram: String = "",
    val patches: List<String> = emptyList(),
    val stars: Int? = null,
    val downloadCount: Long? = null,
    val sizeLabel: String = "",
    val isNonFree: Boolean = false,
    val tags: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
    val lastUpdatedMs: Long = 0L,
    val addedAtMs: Long = 0L,
    val releaseDate: String = "",
    val supportedAndroidVersion: String = "",
    val supportedArchitectures: List<String> = emptyList(),
    val changelog: String = "",
) {
    val availableForges: List<ForgeType>
        get() = buildList {
            if (githubRepo.isNotBlank()) add(ForgeType.GITHUB)
            if (gitlabRepo.isNotBlank()) add(ForgeType.GITLAB)
            if (codebergRepo.isNotBlank()) add(ForgeType.CODEBERG)
            if (isEmpty() && downloadUrl.isNotBlank() && downloadUrl != "#") add(ForgeType.DIRECT)
            if (isEmpty() && repoUrl.isNotBlank()) {
                when {
                    repoUrl.contains("github.com", ignoreCase = true) -> add(ForgeType.GITHUB)
                    repoUrl.contains("gitlab", ignoreCase = true) -> add(ForgeType.GITLAB)
                    repoUrl.contains("codeberg.org", ignoreCase = true) -> add(ForgeType.CODEBERG)
                    else -> add(ForgeType.WEBSITE)
                }
            }
        }

    val primaryForge: ForgeType
        get() = availableForges.firstOrNull() ?: ForgeType.UNKNOWN
}

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String = "",
    val architecture: String = "universal",
    val packageFormat: String = "APK",
    val isCompatible: Boolean = true,
    val expectedSha256: String = "",
)

data class ReleaseInfo(
    val tagName: String,
    val version: String,
    val title: String,
    val changelog: String,
    val publishedAt: String,
    val forge: ForgeType,
    val htmlUrl: String,
    val assets: List<ReleaseAsset>,
    val isPrerelease: Boolean = false,
    val alternateVersions: List<ReleaseInfo> = emptyList(),
)

data class RateLimitInfo(
    val forge: ForgeType,
    val remaining: Int?,
    val limit: Int?,
    val resetEpochSec: Long?,
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class DownloadTask(
    val id: String,
    val appId: String,
    val appName: String,
    val packageName: String,
    val version: String,
    val url: String,
    val fileName: String,
    val filePath: String,
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long = 0L,
    val sha256: String = "",
    val expectedSha256: String = "",
    val errorMessage: String? = null,
    val iconUrl: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val storeId: String = "COMMUNITY_HUB",
    val sourceId: String = "community_orion_data",
    val releaseKey: String = "",
    val versionCode: Long = 0L,
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val sourceDir: String,
    val installerPackage: String?,
    val apkSizeBytes: Long,
    val requestedPermissions: List<String>,
    val targetSdk: Int,
    val minSdk: Int,
    val lastUpdateTime: Long,
)

enum class SecurityVerdict(val label: String) {
    CLEAN("Clean"),
    INFO("Review Info"),
    WARNING("Caution"),
    UNKNOWN("Unknown"),
}

data class SecurityFinding(
    val title: String,
    val detail: String,
    val severity: SecurityVerdict,
)

data class SentinelScanReport(
    val id: String,
    val targetName: String,
    val packageName: String,
    val version: String,
    val filePath: String,
    val sha256: String,
    val sha1: String,
    val certSha256: String,
    val certSubject: String,
    val verdict: SecurityVerdict,
    val riskScore: Int,
    val permissionCount: Int,
    val suspiciousPermissions: List<String>,
    val findings: List<SecurityFinding>,
    val virusTotalSummary: String? = null,
    val scannedAt: Long = System.currentTimeMillis(),
)

data class OrbitSource(
    val id: String,
    val name: String,
    val url: String,
    val forgeType: ForgeType,
    val repoSlug: String,
    val packageName: String,
    val latestVersion: String,
    val lastCheckedAt: Long,
    val latestAssetUrl: String,
    val releaseNotes: String,
    val checkError: String? = null,
)

data class MagiskModule(
    val id: String,
    val name: String,
    val description: String,
    val author: String,
    val version: String,
    val versionCode: Int,
    val propUrl: String,
    val zipUrl: String,
    val repoUrl: String,
    val lastUpdate: Long,
    val stars: Int,
)

data class LocalBundle(
    val id: String,
    val name: String,
    val description: String,
    val appIds: List<String>,
    val createdAt: Long = System.currentTimeMillis(),
)

data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val xpReward: Int,
    val unlocked: Boolean,
)

data class UserProgress(
    val displayName: String = "ZENQ Explorer",
    val xp: Int = 0,
    val appsViewed: Int = 0,
    val downloadsCompleted: Int = 0,
    val scansCompleted: Int = 0,
    val orbitCount: Int = 0,
    val dinoHighScore: Int = 0,
    val bundlesCreated: Int = 0,
) {
    val level: Int get() = (xp / 100) + 1
    val xpIntoLevel: Int get() = xp % 100
    val tier: String
        get() = when {
            level >= 10 -> "Gold"
            level >= 4 -> "Silver"
            else -> "Bronze"
        }
}

sealed interface InstallState {
    data object Idle : InstallState
    data class Installing(
        val packageName: String,
        val message: String,
        val appName: String = "",
        val progress: Float = -1f,
        val stageLabel: String = "",
        val filePath: String = "",
        val iconUrl: String = "",
    ) : InstallState
    data class PendingUserAction(
        val packageName: String,
        val appName: String = "",
        val confirmationId: Long = 0L,
        val handedOffToSystem: Boolean = false,
        val iconUrl: String = "",
    ) : InstallState
    data class Success(val packageName: String, val appName: String) : InstallState
    data class Cancelled(
        val packageName: String,
        val reason: String,
        val appName: String = "",
        val filePath: String = "",
        val iconUrl: String = "",
        val canRetry: Boolean = false,
    ) : InstallState
    data class Failed(
        val packageName: String,
        val reason: String,
        val appName: String = "",
        val filePath: String = "",
        val iconUrl: String = "",
        val canRetry: Boolean = false,
    ) : InstallState
}

enum class CatalogueRefreshOutcome {
    IDLE,
    REFRESHING,
    SUCCESS,
    PARTIAL,
    FAILED,
}

data class CatalogueRefreshStatus(
    val outcome: CatalogueRefreshOutcome = CatalogueRefreshOutcome.IDLE,
    val startedAtMs: Long = 0L,
    val lastSuccessfulRefreshAtMs: Long = 0L,
    val completedAtMs: Long = 0L,
    val succeededSources: List<String> = emptyList(),
    val failedSources: List<String> = emptyList(),
    val message: String = "",
) {
    val isRefreshing: Boolean get() = outcome == CatalogueRefreshOutcome.REFRESHING
}

data class ReleaseNoteEntry(
    val version: String,
    val date: String,
    val title: String,
    val notes: String,
)

data class ZenqSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val palettePreset: PalettePreset = PalettePreset.ORION,
    val dynamicColor: Boolean = false,
    val animationMode: AnimationMode = AnimationMode.FULL,
    val reducedMotion: Boolean = animationMode != AnimationMode.FULL,
    val isGridView: Boolean = false,
    val installerMethod: InstallerMethod = InstallerMethod.STANDARD,
    val concurrentDownloads: Int = 2,
    val wifiOnlyDownloads: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val updateCheckIntervalHours: Int = 6,
    val autoInstallUpdates: Boolean = false,
    val showSourceBadges: Boolean = false,
    val preferredAbi: String = "auto",
    val virusTotalApiKey: String = "",
    val languageLabel: String = "System Default",
    val developerMode: Boolean = false,
)

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Success<T>(val data: T, val isFromCache: Boolean = false) : LoadState<T>
    data class Error(val message: String, val cachedData: Any? = null) : LoadState<Nothing>
}
