package com.example.data.catalogue

import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.core.store.UnifiedListing
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.domain.ForgeType
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Fetches official developer-published unmodified Android APK releases directly from
 * verified upstream GitHub / GitLab / Codeberg repositories using [ForgeReleaseResolver].
 * Never fabricates versions, hashes, or APK URLs: entries without live releases are skipped.
 */
class OfficialDeveloperReleaseAdapter(
    private val forgeResolver: ForgeReleaseResolver,
    private val projects: List<OfficialProjectSeed> = DEFAULT_PROJECTS,
) : StoreConnector {

    data class OfficialProjectSeed(
        val id: String,
        val name: String,
        val packageName: String,
        val summary: String,
        val developer: String,
        val category: String,
        val license: String,
        val githubRepo: String = "",
        val codebergRepo: String = "",
        val iconUrl: String = "",
        val webUrl: String = "",
    ) {
        fun toStoreApp(): StoreApp = StoreApp(
            id = id,
            name = name,
            description = summary,
            iconUrl = iconUrl,
            repoUrl = webUrl.ifBlank {
                if (githubRepo.isNotBlank()) "https://github.com/$githubRepo"
                else if (codebergRepo.isNotBlank()) "https://codeberg.org/$codebergRepo"
                else ""
            },
            githubRepo = githubRepo,
            gitlabRepo = "",
            gitlabDomain = "",
            codebergRepo = codebergRepo,
            releaseKeyword = "",
            packageName = packageName,
            category = category,
            author = developer,
            downloadUrl = "",
            screenshots = emptyList(),
            platform = "Android",
            developer = developer,
            license = license,
            officialSite = webUrl,
            sourceOrigin = "Official Developer",
        )
    }

    override val descriptor: SourceDescriptor = SourceDescriptor(
        id = StoreSourceIds.OFFICIAL_DEV_RELEASES,
        storeId = StoreId.APP_MARKETPLACE,
        name = "Official Developer Releases",
        description = "Unmodified APK releases fetched directly from verified developer GitHub and Codeberg repositories.",
        baseUrl = "https://github.com/",
        capabilities = setOf(
            ConnectorCapability.CATALOGUE_SYNC,
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
        ),
        isOfficialApi = true,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    private val cacheMutex = Mutex()

    @Volatile
    private var cachedApps: List<CatalogueApp> = emptyList()

    @Volatile
    private var cachedResolved: Map<String, ResolvedPackageVersion> = emptyMap()

    @Volatile
    private var cachedAtMs: Long = 0L

    suspend fun fetchCatalogue(
        force: Boolean = false,
        preferredAbi: String = "auto",
    ): Result<List<CatalogueApp>> = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && cachedApps.isNotEmpty() && now - cachedAtMs < CACHE_TTL_MS) {
                return@withContext Result.success(cachedApps)
            }
            var firstRateLimit: NetworkClient.RateLimitException? = null
            var lastError: Exception? = null
            val resolvedEntries = mutableListOf<Pair<CatalogueApp, ResolvedPackageVersion>>()

            supervisorScope {
                val jobs = projects.map { seed ->
                    async {
                        val storeApp = seed.toStoreApp()
                        val relRes = forgeResolver.resolveLatestRelease(
                            app = storeApp,
                            preferredAbi = preferredAbi,
                            preferLiveUpstream = force,
                            bypassCache = force,
                        )
                        relRes.fold(
                            onSuccess = { rel ->
                                val asset = forgeResolver.selectBestCompatibleAsset(rel, storeApp, preferredAbi)
                                    ?: rel.assets.firstOrNull()
                                if (asset != null && SafeUrlValidator.sanitizeExternalUrl(asset.downloadUrl) != null) {
                                    val pubMs = parseIso8601Ms(rel.publishedAt)
                                    val app = CatalogueApp(
                                        stableId = "genuine:${StoreSourceIds.OFFICIAL_DEV_RELEASES}:${seed.packageName}",
                                        packageName = seed.packageName,
                                        name = seed.name,
                                        summary = seed.summary,
                                        description = seed.summary,
                                        versionName = rel.version,
                                        versionCode = 0L,
                                        iconUrl = seed.iconUrl,
                                        developer = seed.developer,
                                        category = seed.category,
                                        sourceId = StoreSourceIds.OFFICIAL_DEV_RELEASES,
                                        sourceName = "Official Dev (${rel.forge.label})",
                                        classification = AppClassification.GENUINE,
                                        lastUpdatedLabel = CatalogueNormalizer.formatDateLabel(pubMs),
                                        compatibilityNote = "Direct official developer release • ${asset.architecture}",
                                        changelog = rel.changelog,
                                        license = seed.license,
                                        webUrl = rel.htmlUrl.ifBlank { storeApp.repoUrl },
                                        directDownloadUrl = asset.downloadUrl,
                                        fileFormat = asset.packageFormat,
                                        expectedSha256 = asset.expectedSha256,
                                        supportsDirectDownload = true,
                                        externalHandoffOnly = false,
                                        capabilityNote = "Direct APK from ${seed.developer}",
                                        isFeatured = true,
                                        lastUpdatedMs = pubMs,
                                        addedAtMs = pubMs,
                                        sizeBytes = asset.sizeBytes,
                                        originalProjectUrl = storeApp.repoUrl,
                                        backingStoreApp = storeApp,
                                    )
                                    val norm = CatalogueNormalizer.validateAndNormalize(app)
                                    val resolved = ResolvedPackageVersion(
                                        packageName = seed.packageName,
                                        versionName = rel.version,
                                        versionCode = 0L,
                                        directApkUrl = asset.downloadUrl,
                                        fileFormat = asset.packageFormat,
                                        sha256 = asset.expectedSha256,
                                        sizeBytes = asset.sizeBytes,
                                        whatsNew = rel.changelog,
                                        lastUpdatedMs = pubMs,
                                    )
                                    if (norm != null) Result.success(norm to resolved) else null
                                } else null
                            },
                            onFailure = { err ->
                                if (err is NetworkClient.RateLimitException && firstRateLimit == null) {
                                    firstRateLimit = err
                                }
                                if (err is Exception) lastError = err
                                null
                            },
                        )
                    }
                }
                jobs.awaitAll().forEach { res ->
                    res?.onSuccess { resolvedEntries.add(it) }
                }
            }

            if (resolvedEntries.isNotEmpty()) {
                val apps = resolvedEntries.map { it.first }
                cachedApps = apps
                cachedResolved = resolvedEntries.associate { it.first.packageName to it.second }
                cachedAtMs = now
                Result.success(apps)
            } else if (cachedApps.isNotEmpty()) {
                Result.success(cachedApps)
            } else {
                Result.failure(firstRateLimit ?: lastError ?: IllegalStateException("No official developer releases resolved."))
            }
        }
    }

    suspend fun searchCatalogue(query: String, limit: Int = 20): Result<List<CatalogueApp>> {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.length < 2) return Result.success(emptyList())
        return fetchCatalogue(force = false).map { list ->
            list.filter {
                it.name.lowercase(Locale.US).contains(clean) ||
                    it.packageName.lowercase(Locale.US).contains(clean) ||
                    it.developer.lowercase(Locale.US).contains(clean) ||
                    it.summary.lowercase(Locale.US).contains(clean)
            }.take(limit)
        }
    }

    suspend fun resolveLatestPackage(packageName: String, preferredAbi: String = "auto"): Result<ResolvedPackageVersion> {
        val safePkg = SafeUrlValidator.sanitizePackageName(packageName)
            ?: return Result.failure(IllegalArgumentException("Invalid package name: $packageName"))
        cachedResolved[safePkg]?.let { return Result.success(it) }
        val seed = projects.firstOrNull { it.packageName.equals(safePkg, ignoreCase = true) }
            ?: return Result.failure(IllegalStateException("Unknown official package $safePkg"))
        val storeApp = seed.toStoreApp()
        return forgeResolver.resolveLatestRelease(
            app = storeApp,
            preferredAbi = preferredAbi,
            preferLiveUpstream = true,
            bypassCache = true,
        ).mapCatching { rel ->
            val asset = forgeResolver.selectBestCompatibleAsset(rel, storeApp, preferredAbi)
                ?: rel.assets.firstOrNull()
                ?: throw IllegalStateException("No compatible APK found in official release for ${seed.name}.")
            ResolvedPackageVersion(
                packageName = safePkg,
                versionName = rel.version,
                versionCode = 0L,
                directApkUrl = asset.downloadUrl,
                fileFormat = asset.packageFormat,
                sha256 = asset.expectedSha256,
                sizeBytes = asset.sizeBytes,
                whatsNew = rel.changelog,
                lastUpdatedMs = parseIso8601Ms(rel.publishedAt),
            )
        }
    }

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim()
        if (clean.length < 2) return ConnectorSearchResult(descriptor, emptyList(), SourceStatus.AVAILABLE)
        return searchCatalogue(clean, limit).fold(
            onSuccess = { apps ->
                ConnectorSearchResult(
                    source = descriptor,
                    listings = apps.map { it.toUnifiedListing() },
                    status = SourceStatus.AVAILABLE,
                    isFromCache = cachedAtMs > 0L,
                )
            },
            onFailure = { err ->
                ConnectorSearchResult(
                    source = descriptor,
                    listings = emptyList(),
                    status = if (err is NetworkClient.RateLimitException) SourceStatus.RATE_LIMITED else SourceStatus.DEGRADED,
                    errorMessage = err.localizedMessage ?: "Official developer release check failed.",
                )
            },
        )
    }

    override suspend fun resolveLatestRelease(listing: UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        val seed = projects.firstOrNull { it.packageName.equals(listing.packageName, ignoreCase = true) }
            ?: return Result.failure(IllegalStateException("Project not registered in Official Developer Releases."))
        return forgeResolver.resolveLatestRelease(seed.toStoreApp(), preferredAbi = preferredAbi, preferLiveUpstream = true)
    }

    companion object {
        private const val CACHE_TTL_MS = 45L * 60L * 1000L

        val DEFAULT_PROJECTS: List<OfficialProjectSeed> = listOf(
            OfficialProjectSeed(
                id = "official_cromite",
                name = "Cromite",
                packageName = "org.cromite.cromite",
                summary = "Bromite fork with built-in adblocking and strong privacy protections.",
                developer = "uazo",
                category = "Browsers & Net",
                license = "GPL-3.0",
                githubRepo = "uazo/cromite",
                iconUrl = "https://raw.githubusercontent.com/uazo/cromite/master/assets/cromite_logo.png",
                webUrl = "https://github.com/uazo/cromite",
            ),
            OfficialProjectSeed(
                id = "official_localsend",
                name = "LocalSend",
                packageName = "org.localsend.localsend_app",
                summary = "Share files offline to nearby devices over your local Wi-Fi network.",
                developer = "LocalSend",
                category = "Tools & Utilities",
                license = "MIT",
                githubRepo = "localsend/localsend",
                iconUrl = "https://raw.githubusercontent.com/localsend/localsend/main/app/assets/img/logo-512.png",
                webUrl = "https://localsend.org/",
            ),
            OfficialProjectSeed(
                id = "official_obtainium",
                name = "Obtainium",
                packageName = "dev.imranr.obtainium",
                summary = "Get Android app updates straight from their official release pages.",
                developer = "ImranR98",
                category = "Tools & Utilities",
                license = "GPL-3.0",
                githubRepo = "ImranR98/Obtainium",
                iconUrl = "https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/icon_small.png",
                webUrl = "https://obtainium.imranr.dev/",
            ),
            OfficialProjectSeed(
                id = "official_newpipe",
                name = "NewPipe",
                packageName = "org.schabi.newpipe",
                summary = "Lightweight privacy-friendly video & audio player frontend for Android.",
                developer = "TeamNewPipe",
                category = "Media & Audio",
                license = "GPL-3.0",
                githubRepo = "TeamNewPipe/NewPipe",
                iconUrl = "https://raw.githubusercontent.com/TeamNewPipe/NewPipe/dev/assets/new_pipe_icon_5.png",
                webUrl = "https://newpipe.net/",
            ),
            OfficialProjectSeed(
                id = "official_keepassdx",
                name = "KeePassDX",
                packageName = "com.kunzisoft.keepass.free",
                summary = "Offline Material Design password & passkey manager compatible with KeePass vaults.",
                developer = "Kunzisoft",
                category = "Security & Privacy",
                license = "GPL-3.0",
                githubRepo = "Kunzisoft/KeePassDX",
                iconUrl = "https://raw.githubusercontent.com/Kunzisoft/KeePassDX/master/art/icon.png",
                webUrl = "https://www.keepassdx.com/",
            ),
            OfficialProjectSeed(
                id = "official_breezy_weather",
                name = "Breezy Weather",
                packageName = "org.breezyweather",
                summary = "Material Design open-source weather app supporting multiple free data providers.",
                developer = "Breezy Weather",
                category = "Navigation & Life",
                license = "LGPL-3.0",
                githubRepo = "breezy-weather/breezy-weather",
                iconUrl = "https://raw.githubusercontent.com/breezy-weather/breezy-weather/main/fastlane/metadata/android/en-US/images/icon.png",
                webUrl = "https://github.com/breezy-weather/breezy-weather",
            ),
            OfficialProjectSeed(
                id = "official_kvaesitso",
                name = "Kvaesitso",
                packageName = "de.mm20.launcher2",
                summary = "Search-focused, open-source Android launcher with calendar & widget integration.",
                developer = "MM2-0",
                category = "Customization",
                license = "GPL-3.0",
                githubRepo = "MM2-0/Kvaesitso",
                iconUrl = "https://raw.githubusercontent.com/MM2-0/Kvaesitso/main/fastlane/metadata/android/en-US/images/icon.png",
                webUrl = "https://kvaesitso.mm20.de/",
            ),
            OfficialProjectSeed(
                id = "official_thunderbird",
                name = "Thunderbird for Android",
                packageName = "net.thunderbird.android",
                summary = "Official open-source privacy-respecting email client from the Thunderbird team.",
                developer = "Mozilla / Thunderbird",
                category = "Communication",
                license = "Apache-2.0",
                githubRepo = "thunderbird/thunderbird-android",
                iconUrl = "https://raw.githubusercontent.com/thunderbird/thunderbird-android/main/app-thunderbird/src/release/res/mipmap-xxxhdpi/ic_launcher.png",
                webUrl = "https://www.thunderbird.net/mobile/",
            ),
            OfficialProjectSeed(
                id = "official_antennapod",
                name = "AntennaPod",
                packageName = "de.danoeh.antennapod",
                summary = "Easy-to-use, ad-free open-source podcast manager and player.",
                developer = "AntennaPod",
                category = "Media & Audio",
                license = "MIT",
                githubRepo = "AntennaPod/AntennaPod",
                iconUrl = "https://raw.githubusercontent.com/AntennaPod/AntennaPod/develop/app/src/main/play/listings/en-US/graphics/icon/1.png",
                webUrl = "https://antennapod.org/",
            ),
            OfficialProjectSeed(
                id = "official_organicmaps",
                name = "Organic Maps",
                packageName = "app.organicmaps",
                summary = "Fast, detailed offline GPS maps & navigation powered by OpenStreetMap.",
                developer = "Organic Maps",
                category = "Navigation & Life",
                license = "Apache-2.0",
                githubRepo = "organicmaps/organicmaps",
                iconUrl = "https://raw.githubusercontent.com/organicmaps/organicmaps/master/android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png",
                webUrl = "https://organicmaps.app/",
            ),
        )

        fun parseIso8601Ms(raw: String): Long {
            val clean = raw.trim()
            if (clean.isBlank()) return 0L
            return runCatching {
                val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
                fmt.timeZone = TimeZone.getTimeZone("UTC")
                fmt.parse(clean.take(19))?.time ?: 0L
            }.getOrDefault(0L)
        }
    }
}
