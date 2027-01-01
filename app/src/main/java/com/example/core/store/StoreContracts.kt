package com.example.core.store

import androidx.compose.runtime.Immutable
import com.example.domain.ForgeType
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp

/**
 * Top-level storefront ownership boundary.
 * Community Hub and App Marketplace remain strictly separated in catalogue ownership,
 * source identities, release metadata, and update managers.
 */
enum class StoreId(val displayName: String, val shortLabel: String) {
    COMMUNITY_HUB("Community Hub", "Community"),
    APP_MARKETPLACE("App Marketplace", "Marketplace"),
}

/**
 * Honest capability advertisement for every source connector.
 * Connectors must never report capabilities they do not genuinely support.
 */
enum class ConnectorCapability(val label: String) {
    CATALOGUE_SYNC("Catalogue Sync"),
    REMOTE_SEARCH("Remote Search"),
    RELEASE_METADATA("Release Metadata"),
    DIRECT_DOWNLOAD("Direct Download"),
    EXTERNAL_PAGE_HANDOFF("External Page"),
    UPDATE_CHECK("Update Check"),
    CONFIGURABLE_REPO("Configurable Repo"),
}

/**
 * Runtime availability state for an independent source connector.
 */
enum class SourceStatus(val label: String) {
    AVAILABLE("Available"),
    WEB_HANDOFF("Web Handoff Only"),
    DEGRADED("Degraded"),
    RATE_LIMITED("Rate Limited"),
    OFFLINE("Offline"),
    REQUIRES_CONFIG("Needs Config"),
    UNSUPPORTED("Unsupported"),
}

/**
 * Static descriptor for a registered storefront data source.
 */
@Immutable
data class SourceDescriptor(
    val id: String,
    val storeId: StoreId,
    val name: String,
    val description: String,
    val baseUrl: String,
    val capabilities: Set<ConnectorCapability>,
    val isOfficialApi: Boolean = false,
    val defaultStatus: SourceStatus = SourceStatus.AVAILABLE,
    val requiresAttribution: Boolean = true,
) {
    val supportsDirectDownload: Boolean
        get() = ConnectorCapability.DIRECT_DOWNLOAD in capabilities

    val supportsExternalHandoff: Boolean
        get() = ConnectorCapability.EXTERNAL_PAGE_HANDOFF in capabilities

    val supportsUpdateCheck: Boolean
        get() = ConnectorCapability.UPDATE_CHECK in capabilities
}

/**
 * Observed runtime health snapshot for one independent source connector.
 */
@Immutable
data class SourceHealth(
    val sourceId: String,
    val storeId: StoreId,
    val status: SourceStatus,
    val lastSuccessAt: Long = 0L,
    val lastAttemptAt: Long = 0L,
    val lastError: String? = null,
    val consecutiveFailures: Int = 0,
    val rateLimitResetAtMs: Long = 0L,
)

/**
 * Normalized search/browsing result that preserves exact storefront and original source identity.
 * Used across both Community Hub and App Marketplace without flattening ownership.
 */
@Immutable
data class UnifiedListing(
    val stableId: String,
    val storeId: StoreId,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val description: String,
    val packageName: String = "",
    val developer: String = "",
    val version: String = "",
    val iconUrl: String = "",
    val category: String = "",
    val webUrl: String = "",
    val directDownloadUrl: String = "",
    val supportsDirectDownload: Boolean = false,
    val externalHandoffOnly: Boolean = false,
    val capabilityNote: String = "",
    val communityApp: StoreApp? = null,
) {
    val displayOrigin: String
        get() = "${storeId.shortLabel} • $sourceName"
}

/**
 * Result envelope returned by any independent source connector search call.
 */
data class ConnectorSearchResult(
    val source: SourceDescriptor,
    val listings: List<UnifiedListing>,
    val status: SourceStatus,
    val errorMessage: String? = null,
    val isFromCache: Boolean = false,
)

/**
 * Filter applied in Unified Search.
 */
enum class UnifiedSearchScope(val label: String) {
    ALL("All"),
    GENUINE("Genuine Apps"),
    MODDED("Modded Apps"),
    COMMUNITY_HUB("Community Hub"),
    APP_MARKETPLACE("App Marketplace"),
}

/**
 * Grouped unified search result preserving independent storefront boundaries and per-source status.
 */
@Immutable
data class UnifiedSearchSnapshot(
    val query: String,
    val scope: UnifiedSearchScope,
    val communityResults: List<UnifiedListing> = emptyList(),
    val communityDescResults: List<UnifiedListing> = emptyList(),
    val marketplaceResults: List<UnifiedListing> = emptyList(),
    val sourceStatuses: List<ConnectorSearchResult> = emptyList(),
    val isRemoteLoading: Boolean = false,
) {
    val totalDirectCount: Int
        get() = when (scope) {
            UnifiedSearchScope.ALL -> communityResults.size + marketplaceResults.size
            UnifiedSearchScope.GENUINE, UnifiedSearchScope.APP_MARKETPLACE -> marketplaceResults.size
            UnifiedSearchScope.MODDED, UnifiedSearchScope.COMMUNITY_HUB -> communityResults.size
        }

    val isEmpty: Boolean
        get() = communityResults.isEmpty() && communityDescResults.isEmpty() && marketplaceResults.isEmpty()
}

/**
 * Unified contract implemented by every independent Community Hub or App Marketplace connector.
 */
interface StoreConnector {
    val descriptor: SourceDescriptor

    suspend fun search(query: String, limit: Int = 20): ConnectorSearchResult

    suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String = "auto"): Result<ReleaseInfo> =
        Result.failure(UnsupportedOperationException("${descriptor.name} does not expose a direct release API."))
}

/**
 * Immutable registry separating Community Hub sources from App Marketplace sources.
 */
object StoreSourceIds {
    // Store A: Community Hub
    const val ORION_DATA = "community_orion_data"
    const val GITHUB = "community_github"
    const val GITLAB = "community_gitlab"
    const val CODEBERG = "community_codeberg"
    const val ORBIT_CUSTOM = "community_orbit_custom"
    const val REVANCED_MORPHE = "community_revanced_morphe"

    // Store B: App Marketplace (Genuine & External Portals)
    const val FDROID = "genuine_fdroid"
    const val IZZYONDROID = "genuine_izzyondroid"
    const val GUARDIAN_PROJECT = "genuine_guardian_project"
    const val MICROG = "genuine_microg"
    const val DIVESTOS = "genuine_divestos"
    const val OFFICIAL_DEV_RELEASES = "genuine_official_dev_releases"
    const val APKMIRROR_RSS = "genuine_apkmirror_rss"
    const val APKMIRROR = "marketplace_apkmirror"
    const val APKPURE = "marketplace_apkpure"
    const val UPTODOWN = "marketplace_uptodown"
    const val OFFICIAL_DEVELOPER = "marketplace_official_dev"

    // Independent Self-Update Source (Store C - not mixed with A or B)
    const val ZENQ_SELF_UPDATE = "self_update_github_releases"

    fun communitySourceIdForForge(forge: ForgeType): String = when (forge) {
        ForgeType.GITHUB -> GITHUB
        ForgeType.GITLAB -> GITLAB
        ForgeType.CODEBERG -> CODEBERG
        ForgeType.DIRECT, ForgeType.WEBSITE -> ORBIT_CUSTOM
        ForgeType.UNKNOWN -> ORION_DATA
    }
}

/**
 * Helper validating URLs before passing to HTTP clients or external browser intents.
 */
object SafeUrlValidator {
    fun isHttpsOrHttp(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    fun sanitizeExternalUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!isHttpsOrHttp(trimmed)) return null
        if (trimmed.contains('\n') || trimmed.contains('\r') || trimmed.contains(' ')) return null
        return trimmed
    }

    fun sanitizePackageName(raw: String): String? {
        val clean = raw.trim().lowercase()
        val pkgRegex = Regex("""^[a-z][a-z0-9_]*(\.[a-z0-9_]+)+$""")
        return clean.takeIf { pkgRegex.matches(it) }
    }
}
