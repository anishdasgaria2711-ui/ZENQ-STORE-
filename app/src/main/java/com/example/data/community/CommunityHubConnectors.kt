package com.example.data.community

import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceHealth
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.core.store.UnifiedListing
import com.example.data.local.SourceHealthDao
import com.example.data.local.SourceHealthEntity
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.OrbitSource
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Tracks independent runtime health snapshots for every Community Hub and App Marketplace connector.
 * A failure or rate limit in one source never marks other sources unhealthy.
 */
class SourceHealthTracker(
    private val dao: SourceHealthDao,
) {
    val healthSnapshots: Flow<Map<String, SourceHealth>> = dao.observeAll().map { rows ->
        rows.associate { row ->
            row.sourceId to SourceHealth(
                sourceId = row.sourceId,
                storeId = runCatching { StoreId.valueOf(row.storeId) }.getOrDefault(StoreId.COMMUNITY_HUB),
                status = runCatching { SourceStatus.valueOf(row.status) }.getOrDefault(SourceStatus.AVAILABLE),
                lastSuccessAt = row.lastSuccessAt,
                lastAttemptAt = row.lastAttemptAt,
                lastError = row.lastError,
                consecutiveFailures = row.consecutiveFailures,
                rateLimitResetAtMs = row.rateLimitResetAtMs,
            )
        }
    }

    suspend fun recordSuccess(descriptor: SourceDescriptor, status: SourceStatus = descriptor.defaultStatus) {
        val now = System.currentTimeMillis()
        dao.upsert(
            SourceHealthEntity(
                sourceId = descriptor.id,
                storeId = descriptor.storeId.name,
                status = status.name,
                lastSuccessAt = now,
                lastAttemptAt = now,
                lastError = null,
                consecutiveFailures = 0,
                rateLimitResetAtMs = 0L,
            )
        )
    }

    suspend fun recordFailure(
        descriptor: SourceDescriptor,
        status: SourceStatus,
        errorMessage: String?,
        rateLimitResetAtMs: Long = 0L,
    ) {
        val now = System.currentTimeMillis()
        val prev = dao.get(descriptor.id)
        dao.upsert(
            SourceHealthEntity(
                sourceId = descriptor.id,
                storeId = descriptor.storeId.name,
                status = status.name,
                lastSuccessAt = prev?.lastSuccessAt ?: 0L,
                lastAttemptAt = now,
                lastError = errorMessage?.take(240),
                consecutiveFailures = (prev?.consecutiveFailures ?: 0) + 1,
                rateLimitResetAtMs = rateLimitResetAtMs,
            )
        )
    }
}

object CommunityHubDescriptors {
    val ORION_DATA = SourceDescriptor(
        id = StoreSourceIds.ORION_DATA,
        storeId = StoreId.COMMUNITY_HUB,
        name = "Orion-Data",
        description = "Curated open-source Android catalogue with GitHub, GitLab, Codeberg & JSDelivr mirror failover.",
        baseUrl = "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/",
        capabilities = setOf(
            ConnectorCapability.CATALOGUE_SYNC,
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val GITHUB = SourceDescriptor(
        id = StoreSourceIds.GITHUB,
        storeId = StoreId.COMMUNITY_HUB,
        name = "GitHub",
        description = "Direct upstream repository releases and public Android repository search via api.github.com.",
        baseUrl = "https://api.github.com/",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
        ),
        isOfficialApi = true,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val GITLAB = SourceDescriptor(
        id = StoreSourceIds.GITLAB,
        storeId = StoreId.COMMUNITY_HUB,
        name = "GitLab",
        description = "Direct upstream GitLab project releases (supports gitlab.com and self-hosted domains).",
        baseUrl = "https://gitlab.com/api/v4/",
        capabilities = setOf(
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
            ConnectorCapability.CONFIGURABLE_REPO,
        ),
        isOfficialApi = true,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val CODEBERG = SourceDescriptor(
        id = StoreSourceIds.CODEBERG,
        storeId = StoreId.COMMUNITY_HUB,
        name = "Codeberg",
        description = "Direct upstream Codeberg/Forgejo repository search and releases.",
        baseUrl = "https://codeberg.org/api/v1/",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
        ),
        isOfficialApi = true,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val ORBIT_CUSTOM = SourceDescriptor(
        id = StoreSourceIds.ORBIT_CUSTOM,
        storeId = StoreId.COMMUNITY_HUB,
        name = "Community Repos (Orbit)",
        description = "User-configured community repositories and Obtainium-compatible JSON feeds.",
        baseUrl = "",
        capabilities = setOf(
            ConnectorCapability.CATALOGUE_SYNC,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
            ConnectorCapability.CONFIGURABLE_REPO,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val REVANCED_MORPHE = SourceDescriptor(
        id = StoreSourceIds.REVANCED_MORPHE,
        storeId = StoreId.COMMUNITY_HUB,
        name = "ReVanced & Morphe",
        description = "Permitted ReVanced- and Morphe-related community release listings sourced from verified upstream entries.",
        baseUrl = "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/",
        capabilities = setOf(
            ConnectorCapability.CATALOGUE_SYNC,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val ALL: List<SourceDescriptor> = listOf(
        ORION_DATA,
        GITHUB,
        GITLAB,
        CODEBERG,
        ORBIT_CUSTOM,
        REVANCED_MORPHE,
    )
}

/**
 * Converts a Community Hub [StoreApp] into a provenance-preserving [UnifiedListing].
 */
fun StoreApp.toCommunityUnifiedListing(): UnifiedListing {
    val isRevancedOrMorphe = OrionCatalogProcessor.matchesCollection(this, StoreCollectionFilter.REVANCED) ||
        OrionCatalogProcessor.matchesCollection(this, StoreCollectionFilter.MORPHE)
    val sourceId = when {
        sourceOrigin.equals("awesome-shizuku", ignoreCase = true) -> StoreSourceIds.ORBIT_CUSTOM
        isRevancedOrMorphe -> StoreSourceIds.REVANCED_MORPHE
        primaryForge == ForgeType.GITHUB -> StoreSourceIds.GITHUB
        primaryForge == ForgeType.GITLAB -> StoreSourceIds.GITLAB
        primaryForge == ForgeType.CODEBERG -> StoreSourceIds.CODEBERG
        else -> StoreSourceIds.ORION_DATA
    }
    val sourceLabel = when (sourceId) {
        StoreSourceIds.REVANCED_MORPHE -> if (OrionCatalogProcessor.matchesCollection(this, StoreCollectionFilter.MORPHE)) {
            "Morphe • Orion-Data"
        } else {
            "ReVanced • Orion-Data"
        }
        StoreSourceIds.GITHUB -> "GitHub • $sourceOrigin"
        StoreSourceIds.GITLAB -> "GitLab • $sourceOrigin"
        StoreSourceIds.CODEBERG -> "Codeberg • $sourceOrigin"
        else -> sourceOrigin.ifBlank { "Orion-Data" }
    }
    val webUrl = repoUrl.ifBlank {
        when {
            githubRepo.isNotBlank() -> "https://github.com/$githubRepo"
            codebergRepo.isNotBlank() -> "https://codeberg.org/$codebergRepo"
            gitlabRepo.isNotBlank() -> "https://${gitlabDomain.ifBlank { "gitlab.com" }}/$gitlabRepo"
            else -> officialSite
        }
    }
    return UnifiedListing(
        stableId = "community:${sourceId}:${id}",
        storeId = StoreId.COMMUNITY_HUB,
        sourceId = sourceId,
        sourceName = sourceLabel,
        name = name,
        description = description,
        packageName = packageName,
        developer = developer.ifBlank { author },
        version = latestVersion,
        iconUrl = iconUrl,
        category = category,
        webUrl = webUrl,
        directDownloadUrl = downloadUrl,
        supportsDirectDownload = availableForges.any {
            it == ForgeType.GITHUB || it == ForgeType.GITLAB || it == ForgeType.CODEBERG || it == ForgeType.DIRECT
        },
        externalHandoffOnly = false,
        capabilityNote = if (isRevancedOrMorphe) "Community release metadata" else "",
        communityApp = this,
    )
}

/**
 * Local-first connector covering cached Orion-Data, ReVanced/Morphe, and awesome-shizuku entries.
 */
class OrionDataCommunityConnector(
    private val cachedAppsProvider: () -> List<StoreApp>,
    private val forgeResolver: ForgeReleaseResolver,
) : StoreConnector {
    override val descriptor: SourceDescriptor = CommunityHubDescriptors.ORION_DATA

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val apps = cachedAppsProvider()
        val results = OrionCatalogProcessor.searchWithRelevance(query = query, apps = apps)
        val listings = results.primary.take(limit).map { it.toCommunityUnifiedListing() }
        return ConnectorSearchResult(
            source = descriptor,
            listings = listings,
            status = SourceStatus.AVAILABLE,
            isFromCache = true,
        )
    }

    override suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        val app = listing.communityApp ?: return Result.failure(IllegalArgumentException("Missing backing StoreApp"))
        return forgeResolver.resolveLatestRelease(app = app, preferredAbi = preferredAbi)
    }
}

/**
 * Remote public GitHub repository discovery connector (rate-limit aware, never embeds tokens).
 * Searches strictly when the user explicitly searches remotely and isolates failures cleanly.
 */
class GitHubCommunitySearchConnector(
    private val networkClient: NetworkClient,
    private val forgeResolver: ForgeReleaseResolver,
    private val healthTracker: SourceHealthTracker? = null,
) : StoreConnector {
    override val descriptor: SourceDescriptor = CommunityHubDescriptors.GITHUB

    @Volatile
    private var rateLimitUntilMs: Long = 0L

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            return@withContext ConnectorSearchResult(descriptor, emptyList(), SourceStatus.AVAILABLE)
        }
        val now = System.currentTimeMillis()
        if (now < rateLimitUntilMs) {
            return@withContext ConnectorSearchResult(
                source = descriptor,
                listings = emptyList(),
                status = SourceStatus.RATE_LIMITED,
                errorMessage = "GitHub search rate limit active; showing cached results.",
            )
        }
        try {
            val encoded = URLEncoder.encode("$trimmed android in:name,description", "UTF-8")
            val safeLimit = limit.coerceIn(1, 10)
            val url = "https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=$safeLimit"
            val body = networkClient.getString(
                url = url,
                headers = mapOf("Accept" to "application/vnd.github+json"),
                forge = ForgeType.GITHUB,
                maxRetries = 0,
            )
            val root = JSONObject(body)
            val items = root.optJSONArray("items")
            val listings = mutableListOf<UnifiedListing>()
            if (items != null) {
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val fullName = obj.optString("full_name").trim()
                    val htmlUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("html_url")) ?: continue
                    if (fullName.isBlank() || !fullName.contains('/')) continue
                    val repoName = obj.optString("name").ifBlank { fullName.substringAfter('/') }
                    val owner = fullName.substringBefore('/')
                    val desc = obj.optString("description").trim()
                    val stars = obj.optInt("stargazers_count", 0).takeIf { it > 0 }
                    val app = StoreApp(
                        id = "gh_remote_${fullName.lowercase().replace('/', '_')}",
                        name = repoName,
                        description = desc.ifBlank { "Open-source repository on GitHub ($fullName)." },
                        iconUrl = "https://github.com/$owner.png?size=128",
                        repoUrl = htmlUrl,
                        githubRepo = fullName,
                        gitlabRepo = "",
                        gitlabDomain = "",
                        codebergRepo = "",
                        releaseKeyword = "apk",
                        packageName = "",
                        category = "Community",
                        author = owner,
                        downloadUrl = "",
                        screenshots = emptyList(),
                        platform = "Android",
                        sourceOrigin = "GitHub",
                        developer = owner,
                        stars = stars,
                    )
                    listings.add(
                        UnifiedListing(
                            stableId = "community:${StoreSourceIds.GITHUB}:$fullName".lowercase(),
                            storeId = StoreId.COMMUNITY_HUB,
                            sourceId = StoreSourceIds.GITHUB,
                            sourceName = "GitHub",
                            name = repoName,
                            description = app.description,
                            developer = owner,
                            iconUrl = app.iconUrl,
                            category = "Community",
                            webUrl = htmlUrl,
                            supportsDirectDownload = true,
                            externalHandoffOnly = false,
                            capabilityNote = "Live GitHub repository",
                            communityApp = app,
                        )
                    )
                }
            }
            healthTracker?.recordSuccess(descriptor)
            ConnectorSearchResult(descriptor, listings, SourceStatus.AVAILABLE)
        } catch (e: NetworkClient.RateLimitException) {
            val resetAt = e.retryAfterMs?.let { now + it }
                ?: e.resetAtMs
                ?: (now + 60_000L)
            rateLimitUntilMs = resetAt
            healthTracker?.recordFailure(descriptor, SourceStatus.RATE_LIMITED, e.message, resetAt)
            ConnectorSearchResult(descriptor, emptyList(), SourceStatus.RATE_LIMITED, e.message)
        } catch (e: Exception) {
            healthTracker?.recordFailure(descriptor, SourceStatus.DEGRADED, e.localizedMessage)
            ConnectorSearchResult(
                source = descriptor,
                listings = emptyList(),
                status = SourceStatus.DEGRADED,
                errorMessage = "GitHub search unavailable right now.",
            )
        }
    }

    override suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        val app = listing.communityApp ?: return Result.failure(IllegalArgumentException("Missing GitHub app record"))
        return forgeResolver.fetchGitHubRelease(app.githubRepo, app.releaseKeyword, preferredAbi)
    }
}

/**
 * Remote public Codeberg repository search connector.
 */
class CodebergCommunitySearchConnector(
    private val networkClient: NetworkClient,
    private val forgeResolver: ForgeReleaseResolver,
    private val healthTracker: SourceHealthTracker? = null,
) : StoreConnector {
    override val descriptor: SourceDescriptor = CommunityHubDescriptors.CODEBERG

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            return@withContext ConnectorSearchResult(descriptor, emptyList(), SourceStatus.AVAILABLE)
        }
        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val safeLimit = limit.coerceIn(1, 8)
            val url = "https://codeberg.org/api/v1/repos/search?q=$encoded&limit=$safeLimit"
            val body = networkClient.getString(url = url, forge = ForgeType.CODEBERG, maxRetries = 0)
            val data = JSONObject(body).optJSONArray("data")
            val listings = mutableListOf<UnifiedListing>()
            if (data != null) {
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val fullName = obj.optString("full_name").trim()
                    val htmlUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("html_url")) ?: continue
                    if (fullName.isBlank() || !fullName.contains('/')) continue
                    val repoName = obj.optString("name").ifBlank { fullName.substringAfter('/') }
                    val owner = fullName.substringBefore('/')
                    val desc = obj.optString("description").trim()
                    val stars = obj.optInt("stars_count", 0).takeIf { it > 0 }
                    val app = StoreApp(
                        id = "cb_remote_${fullName.lowercase().replace('/', '_')}",
                        name = repoName,
                        description = desc.ifBlank { "Open-source repository on Codeberg ($fullName)." },
                        iconUrl = obj.optJSONObject("owner")?.optString("avatar_url").orEmpty(),
                        repoUrl = htmlUrl,
                        githubRepo = "",
                        gitlabRepo = "",
                        gitlabDomain = "",
                        codebergRepo = fullName,
                        releaseKeyword = "apk",
                        packageName = "",
                        category = "Community",
                        author = owner,
                        downloadUrl = "",
                        screenshots = emptyList(),
                        platform = "Android",
                        sourceOrigin = "Codeberg",
                        developer = owner,
                        stars = stars,
                    )
                    listings.add(
                        UnifiedListing(
                            stableId = "community:${StoreSourceIds.CODEBERG}:$fullName".lowercase(),
                            storeId = StoreId.COMMUNITY_HUB,
                            sourceId = StoreSourceIds.CODEBERG,
                            sourceName = "Codeberg",
                            name = repoName,
                            description = app.description,
                            developer = owner,
                            iconUrl = app.iconUrl,
                            category = "Community",
                            webUrl = htmlUrl,
                            supportsDirectDownload = true,
                            externalHandoffOnly = false,
                            capabilityNote = "Live Codeberg repository",
                            communityApp = app,
                        )
                    )
                }
            }
            healthTracker?.recordSuccess(descriptor)
            ConnectorSearchResult(descriptor, listings, SourceStatus.AVAILABLE)
        } catch (e: Exception) {
            healthTracker?.recordFailure(descriptor, SourceStatus.DEGRADED, e.localizedMessage)
            ConnectorSearchResult(
                source = descriptor,
                listings = emptyList(),
                status = SourceStatus.DEGRADED,
                errorMessage = "Codeberg search unavailable right now.",
            )
        }
    }

    override suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        val app = listing.communityApp ?: return Result.failure(IllegalArgumentException("Missing Codeberg app record"))
        return forgeResolver.fetchCodebergRelease(app.codebergRepo, app.releaseKeyword, preferredAbi)
    }
}

/**
 * Local connector exposing user-configured Orbit community repositories inside Community Hub search.
 */
class OrbitCustomCommunityConnector(
    private val orbitSourcesProvider: () -> List<OrbitSource>,
    private val forgeResolver: ForgeReleaseResolver,
) : StoreConnector {
    override val descriptor: SourceDescriptor = CommunityHubDescriptors.ORBIT_CUSTOM

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val q = query.trim().lowercase()
        val matches = orbitSourcesProvider()
            .filter {
                q.isBlank() ||
                    it.name.lowercase().contains(q) ||
                    it.packageName.lowercase().contains(q) ||
                    it.repoSlug.lowercase().contains(q)
            }
            .take(limit)
            .map { src ->
                UnifiedListing(
                    stableId = "community:${StoreSourceIds.ORBIT_CUSTOM}:${src.id}",
                    storeId = StoreId.COMMUNITY_HUB,
                    sourceId = StoreSourceIds.ORBIT_CUSTOM,
                    sourceName = "Orbit (${src.forgeType.label})",
                    name = src.name,
                    description = src.releaseNotes.ifBlank { "Configured community repository: ${src.url}" },
                    packageName = src.packageName,
                    developer = src.repoSlug.substringBefore('/', ""),
                    version = src.latestVersion,
                    category = "Community Repo",
                    webUrl = src.url,
                    directDownloadUrl = src.latestAssetUrl,
                    supportsDirectDownload = src.latestAssetUrl.isNotBlank() || src.forgeType in setOf(
                        ForgeType.GITHUB, ForgeType.GITLAB, ForgeType.CODEBERG, ForgeType.DIRECT,
                    ),
                    externalHandoffOnly = src.forgeType == ForgeType.WEBSITE,
                    capabilityNote = "User-configured repository",
                )
            }
        return ConnectorSearchResult(descriptor, matches, SourceStatus.AVAILABLE, isFromCache = true)
    }

    override suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        val src = orbitSourcesProvider().firstOrNull { listing.stableId.endsWith(":${it.id}") }
            ?: return Result.failure(IllegalArgumentException("Orbit source not found"))
        return forgeResolver.resolveForOrbit(src, preferredAbi)
    }
}
