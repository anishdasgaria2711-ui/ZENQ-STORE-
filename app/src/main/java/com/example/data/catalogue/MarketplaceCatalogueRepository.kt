package com.example.data.catalogue

import android.content.Context
import com.example.core.store.SourceRegistry
import com.example.core.store.SourceStatus
import com.example.core.store.StoreSourceIds
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.domain.StoreApp
import com.example.domain.VersionUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.UnknownHostException
import java.util.Locale

class MarketplaceCatalogueRepository(
    private val context: Context,
    val fdroidAdapter: FDroidGenuineAdapter,
    val izzyAdapter: IzzyOnDroidGenuineAdapter,
    val apkMirrorRssAdapter: ApkMirrorRssAdapter,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val perSourceTimeoutMs: Long = 10_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sourceRegistry: SourceRegistry? = null,
    val compatRepoAdapters: List<FDroidCompatRepoAdapter> = emptyList(),
    val officialDevAdapter: OfficialDeveloperReleaseAdapter? = null,
    private val izzyPageSize: Int = IZZY_PAGE_SIZE,
) {
    private val cacheDir: File by lazy {
        File(context.cacheDir, "zenq_marketplace_cache").apply { mkdirs() }
    }
    private val genuineCacheFile: File by lazy {
        File(cacheDir, "genuine_cache_v1.json")
    }

    private val _genuineState = MutableStateFlow(
        MarketplaceCatalogueState(classification = AppClassification.GENUINE)
    )
    val genuineState: StateFlow<MarketplaceCatalogueState> = _genuineState.asStateFlow()

    private val _moddedState = MutableStateFlow(
        MarketplaceCatalogueState(classification = AppClassification.MODDED)
    )
    val moddedState: StateFlow<MarketplaceCatalogueState> = _moddedState.asStateFlow()

    private val genuineLoadMutex = Mutex()
    private var izzyLoadedOffset = 0
    private var lastCommunitySnapshot: List<StoreApp> = emptyList()

    private fun isSourceEnabled(sourceId: String): Boolean = sourceRegistry?.isEnabled(sourceId) ?: true

    suspend fun loadGenuineApps(force: Boolean = false): MarketplaceCatalogueState = withContext(Dispatchers.IO) {
        genuineLoadMutex.withLock {
        val cached = readGenuineCache()
        val now = clockMs()
        val prev = _genuineState.value
        val currentQuery = prev.query

        if (!force && cached != null && cached.apps.isNotEmpty() && now - cached.savedAtMs < cacheTtlMs && currentQuery.isBlank()) {
            val normalizedCached = CatalogueNormalizer.normalizeList(cached.apps)
                .filter { isSourceEnabled(it.sourceId) }
            val state = prev.copy(
                classification = AppClassification.GENUINE,
                isLoading = false,
                apps = normalizedCached,
                sources = cached.sources + unavailableThirdPartySources(),
                lastRefreshedMs = cached.savedAtMs,
                canLoadMore = isSourceEnabled(AppClassificationPolicy.SOURCE_IZZYONDROID) &&
                    izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
                sections = TrendingDiscoveryEngine.buildGenuineSections(normalizedCached),
            )
            _genuineState.value = state
            return@withContext state
        }

        val initialCachedApps = if (cached != null && currentQuery.isBlank()) {
            CatalogueNormalizer.normalizeList(cached.apps).filter { isSourceEnabled(it.sourceId) }
        } else prev.apps

        _genuineState.value = prev.copy(
            isLoading = true,
            errorMessage = null,
            isOffline = false,
            isRateLimited = false,
            apps = initialCachedApps,
        )

        val statuses = mutableListOf<SourceCatalogueStatus>()
        val collected = mutableListOf<CatalogueApp>()
        var anyRateLimited = false
        var allFailedOffline = true

        supervisorScope {
            val jobs = buildList {
                if (isSourceEnabled(AppClassificationPolicy.SOURCE_FDROID)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = AppClassificationPolicy.SOURCE_FDROID,
                                sourceName = "F-Droid",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://f-droid.org/",
                                capabilitySummary = "Official FOSS API • Direct APK downloads",
                            ) {
                                fdroidAdapter.fetchBrowseCatalogue(limit = 250)
                            }
                        }
                    )
                }
                if (isSourceEnabled(AppClassificationPolicy.SOURCE_IZZYONDROID)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                                sourceName = "IzzyOnDroid",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://apt.izzysoft.de/fdroid/",
                                capabilitySummary = "Developer-signed index • Direct APK downloads",
                            ) {
                                val targetLimit = maxOf(izzyPageSize, izzyLoadedOffset)
                                izzyAdapter.fetchPage(offset = 0, limit = targetLimit, force = force).also { res ->
                                    if (res.isSuccess) izzyLoadedOffset = res.getOrDefault(emptyList()).size
                                }
                            }
                        }
                    )
                }
                for (compat in compatRepoAdapters) {
                    if (isSourceEnabled(compat.sourceId)) {
                        add(
                            async {
                                fetchWithIsolation(
                                    sourceId = compat.sourceId,
                                    sourceName = compat.sourceName,
                                    supportsDirectDownload = true,
                                    externalFallbackUrl = compat.webBaseUrl,
                                    capabilitySummary = "${compat.sourceName} index • Verified SHA-256 & signer",
                                ) {
                                    compat.fetchCatalogue(force = force, limit = 150)
                                }
                            }
                        )
                    }
                }
                val official = officialDevAdapter
                if (official != null && isSourceEnabled(StoreSourceIds.OFFICIAL_DEV_RELEASES)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = StoreSourceIds.OFFICIAL_DEV_RELEASES,
                                sourceName = "Official Dev Releases",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://github.com/",
                                capabilitySummary = "Direct official developer GitHub / Codeberg releases",
                            ) {
                                official.fetchCatalogue(force = force)
                            }
                        }
                    )
                }
                if (isSourceEnabled(AppClassificationPolicy.SOURCE_APKMIRROR_RSS)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = AppClassificationPolicy.SOURCE_APKMIRROR_RSS,
                                sourceName = "APKMirror RSS",
                                supportsDirectDownload = false,
                                externalFallbackUrl = "https://www.apkmirror.com/",
                                capabilitySummary = "Latest releases RSS metadata only • Browser download",
                                successStatus = SourceStatus.WEB_HANDOFF,
                            ) {
                                apkMirrorRssAdapter.fetchRecentReleases(limit = 40)
                            }
                        }
                    )
                }
            }

            val outcomes = jobs.awaitAll()
            for ((apps, status) in outcomes) {
                collected.addAll(apps)
                statuses.add(status)
                if (status.status == SourceStatus.RATE_LIMITED) anyRateLimited = true
                if (status.status != SourceStatus.OFFLINE && status.errorMessage == null) {
                    allFailedOffline = false
                } else if (apps.isNotEmpty()) {
                    allFailedOffline = false
                }
            }
        }

        val allSources = statuses + unavailableThirdPartySources()
        val normalized = CatalogueNormalizer.normalizeList(collected)
        val finishedAt = clockMs()
        val succeededCount = statuses.count {
            it.status == SourceStatus.AVAILABLE || it.status == SourceStatus.WEB_HANDOFF
        }
        val failedNames = statuses.filter {
            it.status == SourceStatus.OFFLINE || it.status == SourceStatus.DEGRADED || it.status == SourceStatus.RATE_LIMITED
        }.map { it.sourceName }

        val finalApps = if (normalized.isNotEmpty()) {
            val preservedCached = cached?.apps?.filter { old ->
                val srcStatus = statuses.firstOrNull { it.sourceId == old.sourceId }
                srcStatus == null || (srcStatus.status != SourceStatus.AVAILABLE && srcStatus.status != SourceStatus.WEB_HANDOFF)
            }.orEmpty()
            val merged = CatalogueNormalizer.normalizeList(normalized + preservedCached)
            // Only advance savedAtMs when at least one source genuinely returned fresh data
            val effectiveTimestamp = if (succeededCount > 0) finishedAt else cached?.savedAtMs ?: 0L
            writeGenuineCache(merged, statuses, effectiveTimestamp)
            merged
        } else {
            cached?.apps?.let { CatalogueNormalizer.normalizeList(it).filter { a -> isSourceEnabled(a.sourceId) } }.orEmpty()
        }

        val errorMsg = when {
            finalApps.isEmpty() && anyRateLimited -> "Sources are rate limited. Please retry shortly."
            finalApps.isEmpty() && allFailedOffline -> "Offline or unable to reach Genuine Apps sources. Check your connection and retry."
            finalApps.isEmpty() -> "No apps returned from enabled Genuine Apps sources."
            succeededCount == 0 && failedNames.isNotEmpty() -> "Showing cached catalogue — unable to reach ${failedNames.joinToString(", ")}."
            failedNames.isNotEmpty() -> "Partial refresh — ${failedNames.joinToString(", ")} unavailable (cached data preserved)."
            else -> null
        }

        val next = _genuineState.value.copy(
            classification = AppClassification.GENUINE,
            isLoading = false,
            isSearching = false,
            apps = finalApps,
            sources = allSources,
            query = "",
            errorMessage = errorMsg,
            isOffline = (finalApps.isEmpty() && allFailedOffline) || (succeededCount == 0 && allFailedOffline),
            isRateLimited = finalApps.isEmpty() && anyRateLimited,
            lastRefreshedMs = if (succeededCount > 0 && normalized.isNotEmpty()) finishedAt else cached?.savedAtMs ?: 0L,
            canLoadMore = isSourceEnabled(AppClassificationPolicy.SOURCE_IZZYONDROID) &&
                izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
            sections = TrendingDiscoveryEngine.buildGenuineSections(finalApps),
        )
        _genuineState.value = next
        next
        }
    }

    suspend fun loadMoreGenuineApps(): MarketplaceCatalogueState = withContext(Dispatchers.IO) {
        val current = _genuineState.value
        if (current.isLoading || current.query.isNotBlank() || !isSourceEnabled(AppClassificationPolicy.SOURCE_IZZYONDROID)) {
            return@withContext current
        }
        val nextPage = izzyAdapter.fetchPage(offset = izzyLoadedOffset, limit = izzyPageSize, force = false)
            .getOrDefault(emptyList())
        if (nextPage.isEmpty()) {
            val done = current.copy(canLoadMore = false)
            _genuineState.value = done
            return@withContext done
        }
        izzyLoadedOffset += nextPage.size
        val merged = CatalogueNormalizer.normalizeList(current.apps + nextPage)
        writeGenuineCache(merged, current.sources, clockMs())
        val updated = current.copy(
            apps = merged,
            canLoadMore = izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
            sections = TrendingDiscoveryEngine.buildGenuineSections(merged),
        )
        _genuineState.value = updated
        updated
    }

    suspend fun searchGenuineApps(query: String): MarketplaceCatalogueState = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) {
            _genuineState.value = _genuineState.value.copy(query = clean, isSearching = false)
            return@withContext loadGenuineApps(force = false)
        }
        _genuineState.value = _genuineState.value.copy(query = clean, isSearching = true, errorMessage = null)

        val collected = mutableListOf<CatalogueApp>()
        val statuses = mutableListOf<SourceCatalogueStatus>()

        supervisorScope {
            val jobs = buildList {
                if (isSourceEnabled(AppClassificationPolicy.SOURCE_FDROID)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = AppClassificationPolicy.SOURCE_FDROID,
                                sourceName = "F-Droid",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://f-droid.org/",
                                capabilitySummary = "Official FOSS API • Direct APK downloads",
                            ) {
                                fdroidAdapter.searchCatalogue(clean, limit = 25)
                            }
                        }
                    )
                }
                if (isSourceEnabled(AppClassificationPolicy.SOURCE_IZZYONDROID)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                                sourceName = "IzzyOnDroid",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://apt.izzysoft.de/fdroid/",
                                capabilitySummary = "Developer-signed index • Direct APK downloads",
                            ) {
                                izzyAdapter.searchCatalogue(clean, limit = 25)
                            }
                        }
                    )
                }
                for (compat in compatRepoAdapters) {
                    if (isSourceEnabled(compat.sourceId)) {
                        add(
                            async {
                                fetchWithIsolation(
                                    sourceId = compat.sourceId,
                                    sourceName = compat.sourceName,
                                    supportsDirectDownload = true,
                                    externalFallbackUrl = compat.webBaseUrl,
                                    capabilitySummary = "${compat.sourceName} index • Verified APK downloads",
                                ) {
                                    compat.searchCatalogue(clean, limit = 20)
                                }
                            }
                        )
                    }
                }
                val official = officialDevAdapter
                if (official != null && isSourceEnabled(StoreSourceIds.OFFICIAL_DEV_RELEASES)) {
                    add(
                        async {
                            fetchWithIsolation(
                                sourceId = StoreSourceIds.OFFICIAL_DEV_RELEASES,
                                sourceName = "Official Dev Releases",
                                supportsDirectDownload = true,
                                externalFallbackUrl = "https://github.com/",
                                capabilitySummary = "Direct official developer GitHub / Codeberg releases",
                            ) {
                                official.searchCatalogue(clean, limit = 20)
                            }
                        }
                    )
                }
            }

            for ((apps, st) in jobs.awaitAll()) {
                collected.addAll(apps)
                statuses.add(st)
            }

            if (isSourceEnabled(AppClassificationPolicy.SOURCE_APKMIRROR_RSS)) {
                val apkMirrorLocalMatches = _genuineState.value.apps.filter {
                    it.sourceId == AppClassificationPolicy.SOURCE_APKMIRROR_RSS &&
                        (it.name.contains(clean, ignoreCase = true) || it.developer.contains(clean, ignoreCase = true))
                }
                collected.addAll(apkMirrorLocalMatches)
                statuses.add(
                    SourceCatalogueStatus(
                        sourceId = AppClassificationPolicy.SOURCE_APKMIRROR_RSS,
                        sourceName = "APKMirror RSS",
                        classification = AppClassification.GENUINE,
                        status = SourceStatus.WEB_HANDOFF,
                        itemCount = apkMirrorLocalMatches.size,
                        supportsDirectDownload = false,
                        externalFallbackUrl = "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=${java.net.URLEncoder.encode(clean, "UTF-8")}",
                        capabilitySummary = "Search RSS unavailable • filtered latest feed locally",
                    )
                )
            }
        }

        val normalized = CatalogueNormalizer.normalizeList(collected)
        val next = _genuineState.value.copy(
            isSearching = false,
            isLoading = false,
            apps = normalized,
            sources = statuses + unavailableThirdPartySources(),
            query = clean,
            canLoadMore = false,
            errorMessage = if (normalized.isEmpty()) "No genuine apps found for \"$clean\"." else null,
            sections = MarketplaceDiscoverySections(),
        )
        _genuineState.value = next
        next
    }

    suspend fun refreshSingleSource(sourceId: String): Result<Int> = withContext(Dispatchers.IO) {
        val compat = compatRepoAdapters.firstOrNull { it.sourceId == sourceId }
        val result: Pair<List<CatalogueApp>, SourceCatalogueStatus> = when {
            sourceId == AppClassificationPolicy.SOURCE_FDROID -> fetchWithIsolation(
                sourceId = sourceId,
                sourceName = "F-Droid",
                supportsDirectDownload = true,
                externalFallbackUrl = "https://f-droid.org/",
                capabilitySummary = "Official FOSS API • Direct APK downloads",
            ) { fdroidAdapter.fetchBrowseCatalogue(limit = 250) }
            sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID -> fetchWithIsolation(
                sourceId = sourceId,
                sourceName = "IzzyOnDroid",
                supportsDirectDownload = true,
                externalFallbackUrl = "https://apt.izzysoft.de/fdroid/",
                capabilitySummary = "Developer-signed index • Direct APK downloads",
            ) { izzyAdapter.fetchPage(offset = 0, limit = maxOf(izzyPageSize, izzyLoadedOffset), force = true) }
            compat != null -> fetchWithIsolation(
                sourceId = compat.sourceId,
                sourceName = compat.sourceName,
                supportsDirectDownload = true,
                externalFallbackUrl = compat.webBaseUrl,
                capabilitySummary = "${compat.sourceName} index • Verified APK downloads",
            ) { compat.fetchCatalogue(force = true, limit = 150) }
            sourceId == StoreSourceIds.OFFICIAL_DEV_RELEASES && officialDevAdapter != null -> fetchWithIsolation(
                sourceId = sourceId,
                sourceName = "Official Dev Releases",
                supportsDirectDownload = true,
                externalFallbackUrl = "https://github.com/",
                capabilitySummary = "Direct official developer GitHub / Codeberg releases",
            ) { officialDevAdapter.fetchCatalogue(force = true) }
            sourceId == AppClassificationPolicy.SOURCE_APKMIRROR_RSS -> fetchWithIsolation(
                sourceId = sourceId,
                sourceName = "APKMirror RSS",
                supportsDirectDownload = false,
                externalFallbackUrl = "https://www.apkmirror.com/",
                capabilitySummary = "Latest releases RSS metadata only • Browser download",
                successStatus = SourceStatus.WEB_HANDOFF,
            ) { apkMirrorRssAdapter.fetchRecentReleases(limit = 40) }
            sourceId == AppClassificationPolicy.SOURCE_REVANCED_MORPHE -> {
                refreshModdedFromCommunity(lastCommunitySnapshot)
                val count = _moddedState.value.apps.size
                return@withContext Result.success(count)
            }
            else -> return@withContext Result.failure(UnsupportedOperationException("Source $sourceId does not support standalone sync."))
        }
        val (apps, status) = result
        if (apps.isNotEmpty()) {
            val existing = _genuineState.value.apps.filterNot { it.sourceId == sourceId }
            val merged = CatalogueNormalizer.normalizeList(existing + apps)
            _genuineState.value = _genuineState.value.copy(
                apps = merged,
                sections = if (_genuineState.value.query.isBlank()) TrendingDiscoveryEngine.buildGenuineSections(merged) else MarketplaceDiscoverySections(),
            )
        }
        if (status.errorMessage != null && apps.isEmpty()) {
            Result.failure(IllegalStateException(status.errorMessage))
        } else {
            Result.success(apps.size)
        }
    }

    fun selectGenuineSource(sourceId: String?) {
        _genuineState.value = _genuineState.value.copy(selectedSourceId = sourceId)
    }

    fun selectGenuineCategory(category: String) {
        _genuineState.value = _genuineState.value.copy(selectedCategory = category)
    }

    fun selectGenuineSort(sortMode: CatalogueSortMode) {
        _genuineState.value = _genuineState.value.copy(sortMode = sortMode)
    }

    fun toggleGenuineDirectOnly() {
        val cur = _genuineState.value
        _genuineState.value = cur.copy(onlyDirectDownload = !cur.onlyDirectDownload)
    }

    fun toggleGenuineVerifiedOnly() {
        val cur = _genuineState.value
        _genuineState.value = cur.copy(onlyVerifiedProvenance = !cur.onlyVerifiedProvenance)
    }

    fun resetGenuineFilters() {
        val cur = _genuineState.value
        _genuineState.value = cur.copy(
            selectedSourceId = null,
            selectedCategory = "All",
            sortMode = CatalogueSortMode.DISCOVERY,
            onlyDirectDownload = false,
            onlyVerifiedProvenance = false,
        )
    }

    suspend fun resolveGenuineDownload(
        app: CatalogueApp,
        preferredAbi: String = "auto",
    ): Result<ResolvedPackageVersion> {
        compatRepoAdapters.firstOrNull { it.sourceId == app.sourceId }?.let { compat ->
            return compat.resolveLatestPackage(app.packageName)
        }
        return when (app.sourceId) {
            AppClassificationPolicy.SOURCE_FDROID -> fdroidAdapter.resolveLatestPackage(app.packageName)
            AppClassificationPolicy.SOURCE_IZZYONDROID -> izzyAdapter.resolveLatestPackage(app.packageName)
            StoreSourceIds.OFFICIAL_DEV_RELEASES -> {
                officialDevAdapter?.resolveLatestPackage(app.packageName, preferredAbi)
                    ?: Result.failure(UnsupportedOperationException("Official developer release resolver unavailable."))
            }
            else -> Result.failure(
                UnsupportedOperationException("${app.sourceName} does not support direct APK downloads inside ZENQ STORE.")
            )
        }
    }

    fun refreshModdedFromCommunity(communityApps: List<StoreApp>, query: String = _moddedState.value.query) {
        runCatching {
            lastCommunitySnapshot = communityApps
            val clean = query.trim().lowercase(Locale.US)
            val enabled = isSourceEnabled(AppClassificationPolicy.SOURCE_REVANCED_MORPHE)
            val classified = if (enabled) {
                communityApps.mapNotNull { AppClassificationPolicy.toModdedCatalogueApp(it) }
            } else emptyList()
            val filtered = if (clean.isEmpty()) {
                classified
            } else {
                classified.filter { app ->
                    app.name.lowercase(Locale.US).contains(clean) ||
                        app.packageName.lowercase(Locale.US).contains(clean) ||
                        app.summary.lowercase(Locale.US).contains(clean) ||
                        app.developer.lowercase(Locale.US).contains(clean) ||
                        app.patches.any { it.lowercase(Locale.US).contains(clean) }
                }
            }
            val deduped = CatalogueNormalizer.normalizeList(filtered)
                .sortedWith(compareByDescending<CatalogueApp> { it.isFeatured }.thenByDescending { it.stars ?: 0 }.thenBy { it.name.lowercase(Locale.US) })

            val revancedCount = deduped.count { it.sourceName.contains("ReVanced", ignoreCase = true) }
            val morpheCount = deduped.count { it.sourceName.contains("Morphe", ignoreCase = true) }
            val otherCount = (deduped.size - revancedCount - morpheCount).coerceAtLeast(0)
            val statusEnum = when {
                !enabled -> SourceStatus.REQUIRES_CONFIG
                classified.isNotEmpty() -> SourceStatus.AVAILABLE
                else -> SourceStatus.DEGRADED
            }
            val now = clockMs()
            sourceRegistry?.updateRuntimeStatus(
                sourceId = AppClassificationPolicy.SOURCE_REVANCED_MORPHE,
                status = statusEnum,
                itemCount = deduped.size,
                errorMessage = if (!enabled) "Disabled in Source Transparency" else null,
                timestampMs = now,
                isFromCache = true,
            )

            val statuses = listOf(
                SourceCatalogueStatus(
                    sourceId = AppClassificationPolicy.SOURCE_REVANCED_MORPHE,
                    sourceName = "ReVanced / Morphe (Orion-Data)",
                    classification = AppClassification.MODDED,
                    status = statusEnum,
                    itemCount = deduped.size,
                    lastUpdatedMs = now,
                    isFromCache = true,
                    supportsDirectDownload = true,
                    capabilitySummary = "Explicitly tagged community builds ($revancedCount ReVanced • $morpheCount Morphe${if (otherCount > 0) " • $otherCount patched" else ""})",
                ),
            )

            _moddedState.value = _moddedState.value.copy(
                isLoading = false,
                isSearching = false,
                apps = deduped,
                sources = statuses,
                query = query,
                lastRefreshedMs = now,
                sections = if (clean.isEmpty()) TrendingDiscoveryEngine.buildModdedSections(deduped) else MarketplaceDiscoverySections(),
                errorMessage = when {
                    !enabled -> "ReVanced / Morphe source is disabled in Source Transparency."
                    classified.isEmpty() -> "Waiting for Orion-Data catalogue sync to populate verified modded builds."
                    deduped.isEmpty() && clean.isNotEmpty() -> "No modded apps matched \"$query\"."
                    else -> null
                },
            )
        }.onFailure { err ->
            android.util.Log.w("MarketplaceRepo", "Failed to classify modded community apps", err)
        }
    }

    fun selectModdedCategory(category: String) {
        _moddedState.value = _moddedState.value.copy(selectedCategory = category)
    }

    fun selectModdedCollection(collection: ModCollectionFilter) {
        _moddedState.value = _moddedState.value.copy(selectedModCollection = collection)
    }

    fun selectModdedSort(sortMode: CatalogueSortMode) {
        _moddedState.value = _moddedState.value.copy(sortMode = sortMode)
    }

    fun toggleModdedDirectOnly() {
        val cur = _moddedState.value
        _moddedState.value = cur.copy(onlyDirectDownload = !cur.onlyDirectDownload)
    }

    fun resetModdedFilters() {
        val cur = _moddedState.value
        _moddedState.value = cur.copy(
            selectedCategory = "All",
            selectedModCollection = ModCollectionFilter.ALL,
            sortMode = CatalogueSortMode.DISCOVERY,
            onlyDirectDownload = false,
        )
    }

    fun searchModdedApps(query: String) {
        refreshModdedFromCommunity(lastCommunitySnapshot, query = query)
    }

    suspend fun monitorModdedReleases(
        forgeResolver: ForgeReleaseResolver,
        force: Boolean = false,
        maxConcurrent: Int = 4,
        maxAppsPerCycle: Int = 20,
    ): List<CatalogueApp> = withContext(Dispatchers.IO) {
        val currentMods = _moddedState.value.apps
        if (currentMods.isEmpty()) return@withContext emptyList()
        val targetIds = currentMods
            .filter { it.backingStoreApp?.availableForges?.isNotEmpty() == true }
            .sortedWith(compareByDescending<CatalogueApp> { it.stars ?: 0 }.thenByDescending { it.lastUpdatedMs })
            .take(maxAppsPerCycle)
            .mapTo(HashSet()) { it.stableId }
        val semaphore = Semaphore(maxConcurrent.coerceAtLeast(1))
        val updatedMods = supervisorScope {
            currentMods.map { modApp ->
                val backing = modApp.backingStoreApp
                if (modApp.stableId in targetIds && backing != null) {
                    async {
                        semaphore.withPermit {
                            try {
                                val relRes = withTimeoutOrNull(5_000L) {
                                    forgeResolver.resolveLatestRelease(
                                        app = backing,
                                        preferLiveUpstream = force,
                                        bypassCache = force,
                                    )
                                } ?: return@withPermit modApp
                                relRes.fold(
                                    onSuccess = { rel ->
                                        val topAsset = rel.assets.firstOrNull { VersionUtils.isInstallableAsset(it.name) && it.isCompatible }
                                            ?: rel.assets.firstOrNull()
                                        val relTs = runCatching {
                                            java.time.Instant.parse(rel.publishedAt).toEpochMilli()
                                        }.getOrDefault(modApp.lastUpdatedMs)
                                        val relVersion = rel.version.trim()
                                        val isPlaceholderVersion = relVersion.equals("latest", ignoreCase = true) ||
                                            relVersion.equals("vlatest", ignoreCase = true)
                                        val effectiveVersion = when {
                                            relVersion.isNotBlank() && !isPlaceholderVersion -> relVersion
                                            modApp.versionName.isNotBlank() -> modApp.versionName
                                            else -> relVersion
                                        }
                                        modApp.copy(
                                            versionName = effectiveVersion,
                                            directDownloadUrl = topAsset?.downloadUrl ?: modApp.directDownloadUrl,
                                            changelog = rel.changelog.ifBlank { modApp.changelog },
                                            lastUpdatedMs = if (relTs > 0L) relTs else modApp.lastUpdatedMs,
                                            lastUpdatedLabel = rel.publishedAt.ifBlank { modApp.lastUpdatedLabel },
                                            sizeBytes = topAsset?.sizeBytes ?: modApp.sizeBytes,
                                        )
                                    },
                                    onFailure = { modApp },
                                )
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                modApp
                            }
                        }
                    }
                } else {
                    async { modApp }
                }
            }.awaitAll()
        }
        val deduped = CatalogueNormalizer.normalizeList(updatedMods)
        val now = clockMs()
        _moddedState.value = _moddedState.value.copy(
            apps = deduped,
            lastRefreshedMs = now,
            sections = TrendingDiscoveryEngine.buildModdedSections(deduped),
        )
        deduped
    }

    private suspend fun fetchWithIsolation(
        sourceId: String,
        sourceName: String,
        supportsDirectDownload: Boolean,
        externalFallbackUrl: String,
        capabilitySummary: String,
        successStatus: SourceStatus = SourceStatus.AVAILABLE,
        block: suspend () -> Result<List<CatalogueApp>>,
    ): Pair<List<CatalogueApp>, SourceCatalogueStatus> {
        val now = clockMs()
        return try {
            val res = withTimeoutOrNull(perSourceTimeoutMs) { block() }
            if (res == null) {
                sourceRegistry?.updateRuntimeStatus(
                    sourceId = sourceId,
                    status = SourceStatus.OFFLINE,
                    errorMessage = "$sourceName timed out.",
                    timestampMs = now,
                )
                return emptyList<CatalogueApp>() to SourceCatalogueStatus(
                    sourceId = sourceId,
                    sourceName = sourceName,
                    classification = AppClassification.GENUINE,
                    status = SourceStatus.OFFLINE,
                    errorMessage = "$sourceName timed out.",
                    lastUpdatedMs = now,
                    supportsDirectDownload = supportsDirectDownload,
                    externalFallbackUrl = externalFallbackUrl,
                    capabilitySummary = capabilitySummary,
                )
            }
            res.fold(
                onSuccess = { list ->
                    sourceRegistry?.updateRuntimeStatus(
                        sourceId = sourceId,
                        status = successStatus,
                        itemCount = list.size,
                        errorMessage = null,
                        timestampMs = now,
                        isFromCache = false,
                    )
                    list to SourceCatalogueStatus(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        classification = AppClassification.GENUINE,
                        status = successStatus,
                        itemCount = list.size,
                        lastUpdatedMs = now,
                        supportsDirectDownload = supportsDirectDownload,
                        externalFallbackUrl = externalFallbackUrl,
                        capabilitySummary = capabilitySummary,
                    )
                },
                onFailure = { err ->
                    val status = when {
                        err is NetworkClient.RateLimitException -> SourceStatus.RATE_LIMITED
                        err is UnknownHostException -> SourceStatus.OFFLINE
                        else -> SourceStatus.DEGRADED
                    }
                    val errMsg = err.localizedMessage ?: "$sourceName unavailable."
                    sourceRegistry?.updateRuntimeStatus(
                        sourceId = sourceId,
                        status = status,
                        errorMessage = errMsg,
                        timestampMs = now,
                    )
                    emptyList<CatalogueApp>() to SourceCatalogueStatus(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        classification = AppClassification.GENUINE,
                        status = status,
                        errorMessage = errMsg,
                        lastUpdatedMs = now,
                        supportsDirectDownload = supportsDirectDownload,
                        externalFallbackUrl = externalFallbackUrl,
                        capabilitySummary = capabilitySummary,
                    )
                },
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "$sourceName failed."
            sourceRegistry?.updateRuntimeStatus(
                sourceId = sourceId,
                status = SourceStatus.DEGRADED,
                errorMessage = errMsg,
                timestampMs = now,
            )
            emptyList<CatalogueApp>() to SourceCatalogueStatus(
                sourceId = sourceId,
                sourceName = sourceName,
                classification = AppClassification.GENUINE,
                status = SourceStatus.DEGRADED,
                errorMessage = errMsg,
                lastUpdatedMs = now,
                supportsDirectDownload = supportsDirectDownload,
                externalFallbackUrl = externalFallbackUrl,
                capabilitySummary = capabilitySummary,
            )
        }
    }

    private fun unavailableThirdPartySources(): List<SourceCatalogueStatus> = listOf(
        SourceCatalogueStatus(
            sourceId = AppClassificationPolicy.SOURCE_APKPURE_UNAVAILABLE,
            sourceName = "APKPure",
            classification = AppClassification.GENUINE,
            status = SourceStatus.UNSUPPORTED,
            errorMessage = "Direct access blocked (HTTP 403 / Cloudflare). No official public API.",
            supportsDirectDownload = false,
            externalFallbackUrl = "https://apkpure.com/",
            capabilitySummary = "Unavailable for direct catalogue integration • Secondary web link only",
        ),
        SourceCatalogueStatus(
            sourceId = AppClassificationPolicy.SOURCE_UPTODOWN_UNAVAILABLE,
            sourceName = "Uptodown",
            classification = AppClassification.GENUINE,
            status = SourceStatus.UNSUPPORTED,
            errorMessage = "Search endpoint unavailable (HTTP 410). No official public API.",
            supportsDirectDownload = false,
            externalFallbackUrl = "https://en.uptodown.com/android",
            capabilitySummary = "Unavailable for direct catalogue integration • Secondary web link only",
        ),
    )

    private data class CachedGenuineBundle(
        val savedAtMs: Long,
        val apps: List<CatalogueApp>,
        val sources: List<SourceCatalogueStatus>,
    )

    private fun readGenuineCache(): CachedGenuineBundle? = runCatching {
        if (!genuineCacheFile.exists()) return null
        val root = JSONObject(genuineCacheFile.readText())
        val savedAt = root.optLong("savedAtMs", 0L)
        val appsArr = root.optJSONArray("apps") ?: return null
        val apps = buildList {
            for (i in 0 until appsArr.length()) {
                appsArr.optJSONObject(i)?.let { obj ->
                    CatalogueApp.fromJson(obj)?.let(this::add)
                }
            }
        }
        val srcArr = root.optJSONArray("sources") ?: JSONArray()
        val sources = buildList {
            for (i in 0 until srcArr.length()) {
                val s = srcArr.optJSONObject(i) ?: continue
                add(
                    SourceCatalogueStatus(
                        sourceId = s.optString("sourceId"),
                        sourceName = s.optString("sourceName"),
                        classification = AppClassification.GENUINE,
                        status = runCatching { SourceStatus.valueOf(s.optString("status")) }.getOrDefault(SourceStatus.AVAILABLE),
                        itemCount = s.optInt("itemCount", 0),
                        errorMessage = s.optString("errorMessage").takeIf { it.isNotBlank() },
                        lastUpdatedMs = s.optLong("lastUpdatedMs", savedAt),
                        isFromCache = true,
                        supportsDirectDownload = s.optBoolean("supportsDirectDownload", false),
                        externalFallbackUrl = s.optString("externalFallbackUrl"),
                        capabilitySummary = s.optString("capabilitySummary"),
                    )
                )
            }
        }
        CachedGenuineBundle(savedAt, apps, sources)
    }.getOrNull()

    private fun writeGenuineCache(
        apps: List<CatalogueApp>,
        sources: List<SourceCatalogueStatus>,
        savedAtMs: Long,
    ) {
        runCatching {
            val root = JSONObject().apply {
                put("savedAtMs", savedAtMs)
                put("apps", JSONArray().apply { apps.forEach { put(it.toJson()) } })
                put("sources", JSONArray().apply {
                    sources.forEach { s ->
                        put(JSONObject().apply {
                            put("sourceId", s.sourceId)
                            put("sourceName", s.sourceName)
                            put("status", s.status.name)
                            put("itemCount", s.itemCount)
                            put("errorMessage", s.errorMessage.orEmpty())
                            put("lastUpdatedMs", s.lastUpdatedMs)
                            put("supportsDirectDownload", s.supportsDirectDownload)
                            put("externalFallbackUrl", s.externalFallbackUrl)
                            put("capabilitySummary", s.capabilitySummary)
                        })
                    }
                })
            }
            val tmp = File(cacheDir, "genuine_cache_v1.json.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(genuineCacheFile)) {
                genuineCacheFile.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_CACHE_TTL_MS = 30L * 60L * 1000L
        const val IZZY_PAGE_SIZE = 40
    }
}
