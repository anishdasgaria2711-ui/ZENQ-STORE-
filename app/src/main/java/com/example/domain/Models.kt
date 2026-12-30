package com.example.domain

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Charcoal"),
    DUSK("Dusk"),
    OLED("OLED Black"),
    LIGHT("Light"),
}

enum class PalettePreset(val label: String) {
    INDIGO("Zenq Indigo"),
    NEBULA("Nebula Violet"),
    CYAN("Cyan Pulse"),
    EMERALD("Emerald FOSS"),
}

enum class InstallerMethod(val label: String, val subtitle: String) {
    STANDARD("PackageInstaller", "Native Android install confirmation prompt"),
    SHIZUKU("Shizuku (Guided)", "Requires Shizuku app running & authorized"),
    DHIZUKU("Dhizuku (Guided)", "Requires Dhizuku device-owner setup"),
    WIRELESS_ADB("Wireless ADB", "Guided pairing via Developer Options"),
}

enum class SortOption(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    CATEGORY("Category"),
    SOURCE("Source Forge"),
    INSTALLED_FIRST("Installed First"),
}

enum class ForgeType(val label: String) {
    GITHUB("GitHub"),
    GITLAB("GitLab"),
    CODEBERG("Codeberg"),
    DIRECT("Direct URL"),
    WEBSITE("Website"),
    UNKNOWN("Unknown"),
}

enum class AppTab(val label: String) {
    STORE("Store"),
    SEARCH("Search"),
    MY_APPS("My Apps"),
    ORBIT("Orbit"),
    XTRA("Xtra"),
}

sealed interface ZenqRoute {
    data object Main : ZenqRoute
    data class AppDetail(val appId: String, val sourceHint: String = "store") : ZenqRoute
    data object Sentinel : ZenqRoute
    data object ShizukuCatalog : ZenqRoute
    data object MagiskModules : ZenqRoute
    data object AdvancedTools : ZenqRoute
    data object AiAssistant : ZenqRoute
    data object Profile : ZenqRoute
    data object Settings : ZenqRoute
    data object DinoRun : ZenqRoute
    data object Bundles : ZenqRoute
    data object About : ZenqRoute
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
) {
    val availableForges: List<ForgeType>
        get() = buildList {
            if (githubRepo.isNotBlank()) add(ForgeType.GITHUB)
            if (gitlabRepo.isNotBlank()) add(ForgeType.GITLAB)
            if (codebergRepo.isNotBlank()) add(ForgeType.CODEBERG)
            if (isEmpty() && downloadUrl.isNotBlank()) add(ForgeType.DIRECT)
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
    val errorMessage: String? = null,
    val iconUrl: String = "",
    val timestamp: Long = System.currentTimeMillis(),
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
    data class Installing(val packageName: String, val message: String) : InstallState
    data class PendingUserAction(val packageName: String) : InstallState
    data class Success(val packageName: String, val appName: String) : InstallState
    data class Failed(val packageName: String, val reason: String) : InstallState
}

data class ReleaseNoteEntry(
    val version: String,
    val date: String,
    val title: String,
    val notes: String,
)

data class ZenqSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val palettePreset: PalettePreset = PalettePreset.INDIGO,
    val dynamicColor: Boolean = false,
    val reducedMotion: Boolean = false,
    val isGridView: Boolean = false,
    val installerMethod: InstallerMethod = InstallerMethod.STANDARD,
    val concurrentDownloads: Int = 2,
    val wifiOnlyDownloads: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val showSourceBadges: Boolean = true,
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
