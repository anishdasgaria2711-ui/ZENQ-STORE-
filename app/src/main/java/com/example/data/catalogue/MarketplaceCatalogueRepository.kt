package com.example.data.catalogue

import android.content.Context
import com.example.core.store.SourceStatus
import com.example.data.network.NetworkClient
import com.example.domain.StoreApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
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

    private var izzyLoadedOffset = 0
    private var lastCommunitySnapshot: List<StoreApp> = emptyList()

    suspend fun loadGenuineApps(force: Boolean = false): MarketplaceCatalogueState = withContext(Dispatchers.IO) {
        val cached = readGenuineCache()
        val now = clockMs()
        val currentQuery = _genuineState.value.query

        if (!force && cached != null && cached.apps.isNotEmpty() && now - cached.savedAtMs < cacheTtlMs && currentQuery.isBlank()) {
            val state = MarketplaceCatalogueState(
                classification = AppClassification.GENUINE,
                isLoading = false,
                apps = cached.apps,
                sources = cached.sources + unavailableThirdPartySources(),
                lastRefreshedMs = cached.savedAtMs,
                canLoadMore = izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
            )
            _genuineState.value = state
            return@withContext state
        }

        _genuineState.value = _genuineState.value.copy(
            isLoading = true,
            errorMessage = null,
            isOffline = false,
            isRateLimited = false,
            apps = if (cached != null && currentQuery.isBlank()) cached.apps else _genuineState.value.apps,
        )

        val statuses = mutableListOf<SourceCatalogueStatus>()
        val collected = mutableListOf<CatalogueApp>()
        var anyRateLimited = false
        var allFailedOffline = true

        supervisorScope {
            val fdroidDeferred = async {
                fetchWithIsolation(
                    sourceId = AppClassificationPolicy.SOURCE_FDROID,
                    sourceName = "F-Droid",
                    supportsDirectDownload = true,
                    externalFallbackUrl = "https://f-droid.org/",
                    capabilitySummary = "Official FOSS API • Direct APK downloads",
                ) {
                    fdroidAdapter.fetchBrowseCatalogue(limit = 35)
                }
            }
            val izzyDeferred = async {
                fetchWithIsolation(
                    sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                    sourceName = "IzzyOnDroid",
                    supportsDirectDownload = true,
                    externalFallbackUrl = "https://apt.izzysoft.de/fdroid/",
                    capabilitySummary = "Developer-signed index • Direct APK downloads",
                ) {
                    izzyAdapter.fetchPage(offset = 0, limit = IZZY_PAGE_SIZE, force = force).also { res ->
                        if (res.isSuccess) izzyLoadedOffset = res.getOrDefault(emptyList()).size
                    }
                }
            }
            val apkMirrorDeferred = async {
                fetchWithIsolation(
                    sourceId = AppClassificationPolicy.SOURCE_APKMIRROR_RSS,
                    sourceName = "APKMirror RSS",
                    supportsDirectDownload = false,
                    externalFallbackUrl = "https://www.apkmirror.com/",
                    capabilitySummary = "Latest releases RSS metadata only • Browser download",
                    successStatus = SourceStatus.WEB_HANDOFF,
                ) {
                    apkMirrorRssAdapter.fetchRecentReleases(limit = 20)
                }
            }

            val outcomes = awaitAll(fdroidDeferred, izzyDeferred, apkMirrorDeferred)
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
        val deduped = AppClassificationPolicy.deduplicate(collected)
        val finishedAt = clockMs()

        val finalApps = if (deduped.isNotEmpty()) {
            writeGenuineCache(deduped, statuses, finishedAt)
            deduped
        } else {
            cached?.apps.orEmpty()
        }

        val errorMsg = when {
            finalApps.isEmpty() && anyRateLimited -> "Sources are rate limited. Please retry shortly."
            finalApps.isEmpty() && allFailedOffline -> "Offline or unable to reach Genuine Apps sources. Check your connection and retry."
            finalApps.isEmpty() -> "No apps returned from Genuine Apps sources."
            else -> null
        }

        val next = MarketplaceCatalogueState(
            classification = AppClassification.GENUINE,
            isLoading = false,
            isSearching = false,
            apps = finalApps,
            sources = allSources,
            query = "",
            selectedSourceId = _genuineState.value.selectedSourceId,
            selectedCategory = _genuineState.value.selectedCategory,
            errorMessage = errorMsg,
            isOffline = finalApps.isEmpty() && allFailedOffline,
            isRateLimited = finalApps.isEmpty() && anyRateLimited,
            lastRefreshedMs = if (deduped.isNotEmpty()) finishedAt else cached?.savedAtMs ?: 0L,
            canLoadMore = izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
        )
        _genuineState.value = next
        next
    }

    suspend fun loadMoreGenuineApps(): MarketplaceCatalogueState = withContext(Dispatchers.IO) {
        val current = _genuineState.value
        if (current.isLoading || current.query.isNotBlank()) return@withContext current
        val nextPage = izzyAdapter.fetchPage(offset = izzyLoadedOffset, limit = IZZY_PAGE_SIZE, force = false)
            .getOrDefault(emptyList())
        if (nextPage.isEmpty()) {
            val done = current.copy(canLoadMore = false)
            _genuineState.value = done
            return@withContext done
        }
        izzyLoadedOffset += nextPage.size
        val merged = AppClassificationPolicy.deduplicate(current.apps + nextPage)
        val updated = current.copy(
            apps = merged,
            canLoadMore = izzyLoadedOffset < izzyAdapter.totalIndexedCount(),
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
            val fdroidJob = async {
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
            val izzyJob = async {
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
            val apkMirrorLocalMatches = _genuineState.value.apps.filter {
                it.sourceId == AppClassificationPolicy.SOURCE_APKMIRROR_RSS &&
                    (it.name.contains(clean, ignoreCase = true) || it.developer.contains(clean, ignoreCase = true))
            }
            val (fApps, fStatus) = fdroidJob.await()
            val (iApps, iStatus) = izzyJob.await()
            collected.addAll(fApps)
            collected.addAll(iApps)
            collected.addAll(apkMirrorLocalMatches)
            statuses.add(fStatus)
            statuses.add(iStatus)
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

        val deduped = AppClassificationPolicy.deduplicate(collected)
        val next = _genuineState.value.copy(
            isSearching = false,
            isLoading = false,
            apps = deduped,
            sources = statuses + unavailableThirdPartySources(),
            query = clean,
            canLoadMore = false,
            errorMessage = if (deduped.isEmpty()) "No genuine apps found for \"$clean\"." else null,
        )
        _genuineState.value = next
        next
    }

    fun selectGenuineSource(sourceId: String?) {
        _genuineState.value = _genuineState.value.copy(selectedSourceId = sourceId)
    }

    fun selectGenuineCategory(category: String) {
        _genuineState.value = _genuineState.value.copy(selectedCategory = category)
    }

    suspend fun resolveGenuineDownload(app: CatalogueApp): Result<ResolvedPackageVersion> = when (app.sourceId) {
        AppClassificationPolicy.SOURCE_FDROID -> fdroidAdapter.resolveLatestPackage(app.packageName)
        AppClassificationPolicy.SOURCE_IZZYONDROID -> izzyAdapter.resolveLatestPackage(app.packageName)
        else -> Result.failure(
            UnsupportedOperationException("${app.sourceName} does not support direct APK downloads inside ZENQ STORE.")
        )
    }

    fun refreshModdedFromCommunity(communityApps: List<StoreApp>, query: String = _moddedState.value.query) {
        runCatching {
            lastCommunitySnapshot = communityApps
            val clean = query.trim().lowercase(Locale.US)
            val classified = communityApps.mapNotNull { AppClassificationPolicy.toModdedCatalogueApp(it) }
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
            val deduped = AppClassificationPolicy.deduplicate(filtered)
                .sortedWith(compareByDescending<CatalogueApp> { it.isFeatured }.thenByDescending { it.stars ?: 0 }.thenBy { it.name.lowercase(Locale.US) })

            val revancedCount = deduped.count { it.sourceName.contains("ReVanced", ignoreCase = true) }
            val morpheCount = deduped.count { it.sourceName.contains("Morphe", ignoreCase = true) }
            val otherCount = (deduped.size - revancedCount - morpheCount).coerceAtLeast(0)

            val statuses = listOf(
                SourceCatalogueStatus(
                    sourceId = AppClassificationPolicy.SOURCE_REVANCED_MORPHE,
                    sourceName = "ReVanced / Morphe (Orion-Data)",
                    classification = AppClassification.MODDED,
                    status = if (classified.isNotEmpty()) SourceStatus.AVAILABLE else SourceStatus.DEGRADED,
                    itemCount = deduped.size,
                    lastUpdatedMs = clockMs(),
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
                lastRefreshedMs = clockMs(),
                errorMessage = if (classified.isEmpty()) {
                    "Waiting for Orion-Data catalogue sync to populate verified modded builds."
                } else if (deduped.isEmpty() && clean.isNotEmpty()) {
                    "No modded apps matched \"$query\"."
                } else null,
            )
        }.onFailure { err ->
            android.util.Log.w("MarketplaceRepo", "Failed to classify modded community apps", err)
        }
    }

    fun selectModdedCategory(category: String) {
        _moddedState.value = _moddedState.value.copy(selectedCategory = category)
    }

    fun searchModdedApps(query: String) {
        refreshModdedFromCommunity(lastCommunitySnapshot, query = query)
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
                ?: return emptyList<CatalogueApp>() to SourceCatalogueStatus(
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
            res.fold(
                onSuccess = { list ->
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
                    emptyList<CatalogueApp>() to SourceCatalogueStatus(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        classification = AppClassification.GENUINE,
                        status = status,
                        errorMessage = err.localizedMessage ?: "$sourceName unavailable.",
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
            emptyList<CatalogueApp>() to SourceCatalogueStatus(
                sourceId = sourceId,
                sourceName = sourceName,
                classification = AppClassification.GENUINE,
                status = SourceStatus.DEGRADED,
                errorMessage = e.localizedMessage ?: "$sourceName failed.",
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
