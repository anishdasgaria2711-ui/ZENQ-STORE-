package com.example.data.catalogue

import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.data.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

class FDroidGenuineAdapter(
    private val networkClient: NetworkClient,
    private val searchBaseUrl: String = DEFAULT_SEARCH_URL,
    private val packageApiBaseUrl: String = DEFAULT_PACKAGE_API_URL,
    private val repoBaseUrl: String = DEFAULT_REPO_BASE_URL,
) : StoreConnector {

    override val descriptor: SourceDescriptor = SourceDescriptor(
        id = AppClassificationPolicy.SOURCE_FDROID,
        storeId = StoreId.APP_MARKETPLACE,
        name = "F-Droid",
        description = "Official F-Droid open-source Android repository with live search and direct APK downloads.",
        baseUrl = "https://f-droid.org/",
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

    suspend fun fetchBrowseCatalogue(
        topics: List<String> = DEFAULT_BROWSE_TOPICS,
        limit: Int = 40,
    ): Result<List<CatalogueApp>> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<CatalogueApp>()
        var lastError: Exception? = null
        supervisorScope {
            val jobs = topics.map { topic ->
                async {
                    try {
                        val apps = fetchSearchApps(topic, categoryHint = topic.replaceFirstChar { it.titlecase(Locale.US) })
                        Result.success(apps)
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
            }
            for (res in jobs.awaitAll()) {
                res.onSuccess { collected.addAll(it) }
                    .onFailure { if (it is Exception) lastError = it }
            }
        }
        val deduped = AppClassificationPolicy.deduplicate(collected).take(limit)
        if (deduped.isEmpty() && lastError != null) {
            Result.failure(lastError)
        } else {
            Result.success(deduped)
        }
    }

    suspend fun searchCatalogue(query: String, limit: Int = 25): Result<List<CatalogueApp>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.length < 2) return@withContext Result.success(emptyList())
            runCatching {
                AppClassificationPolicy.deduplicate(fetchSearchApps(clean)).take(limit)
            }
        }

    suspend fun resolveLatestPackage(packageName: String): Result<ResolvedPackageVersion> =
        withContext(Dispatchers.IO) {
            val safePkg = SafeUrlValidator.sanitizePackageName(packageName)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid package name: $packageName"))
            runCatching {
                val url = "${packageApiBaseUrl.trimEnd('/')}/$safePkg"
                val raw = networkClient.getString(url, maxRetries = 1)
                parsePackageVersionJson(safePkg, raw, repoBaseUrl)
                    ?: throw IllegalStateException("No installable versions published on F-Droid for $safePkg.")
            }
        }

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim()
        if (clean.length < 2) {
            return ConnectorSearchResult(descriptor, emptyList(), SourceStatus.AVAILABLE)
        }
        return searchCatalogue(clean, limit).fold(
            onSuccess = { apps ->
                ConnectorSearchResult(
                    source = descriptor,
                    listings = apps.map { it.toUnifiedListing() },
                    status = SourceStatus.AVAILABLE,
                )
            },
            onFailure = { err ->
                val status = when (err) {
                    is NetworkClient.RateLimitException -> SourceStatus.RATE_LIMITED
                    else -> SourceStatus.DEGRADED
                }
                ConnectorSearchResult(
                    source = descriptor,
                    listings = emptyList(),
                    status = status,
                    errorMessage = err.localizedMessage ?: "F-Droid search unavailable.",
                )
            },
        )
    }

    private suspend fun fetchSearchApps(query: String, categoryHint: String = ""): List<CatalogueApp> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "${searchBaseUrl.trimEnd('?', '&')}?q=$encoded"
        val raw = networkClient.getString(url, maxRetries = 1)
        return parseSearchResponse(raw, categoryHint)
    }

    companion object {
        const val DEFAULT_SEARCH_URL = "https://search.f-droid.org/api/search_apps"
        const val DEFAULT_PACKAGE_API_URL = "https://f-droid.org/api/v1/packages"
        const val DEFAULT_REPO_BASE_URL = "https://f-droid.org/repo"

        val DEFAULT_BROWSE_TOPICS = listOf("browser", "privacy", "music", "notes", "messaging")

        fun parseSearchResponse(rawJson: String, categoryHint: String = ""): List<CatalogueApp> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("apps") ?: return emptyList()
            val out = mutableListOf<CatalogueApp>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val rawUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("url")).orEmpty()
                if (name.isBlank() || rawUrl.isBlank()) continue
                val pkg = extractPackageNameFromUrl(rawUrl)
                val summary = obj.optString("summary").trim()
                val iconUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("icon")).orEmpty()
                out.add(
                    CatalogueApp(
                        stableId = "genuine:${AppClassificationPolicy.SOURCE_FDROID}:${pkg.ifBlank { name.lowercase(Locale.US) }}",
                        packageName = pkg,
                        name = name,
                        summary = summary,
                        description = summary,
                        iconUrl = iconUrl,
                        category = categoryHint.ifBlank { "Open Source" },
                        sourceId = AppClassificationPolicy.SOURCE_FDROID,
                        sourceName = "F-Droid",
                        classification = AppClassification.GENUINE,
                        compatibilityNote = "Official F-Droid signed build",
                        license = "FOSS (via F-Droid)",
                        webUrl = rawUrl,
                        fileFormat = "APK",
                        supportsDirectDownload = pkg.isNotBlank(),
                        externalHandoffOnly = pkg.isBlank(),
                        capabilityNote = if (pkg.isNotBlank()) "Direct APK via F-Droid" else "View on F-Droid",
                    )
                )
            }
            return out
        }

        fun parsePackageVersionJson(
            packageName: String,
            rawJson: String,
            repoBaseUrl: String = DEFAULT_REPO_BASE_URL,
        ): ResolvedPackageVersion? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val suggestedCode = root.optLong("suggestedVersionCode", -1L)
            val packages = root.optJSONArray("packages") ?: return null
            if (packages.length() == 0) return null

            var chosenName = ""
            var chosenCode = -1L
            for (i in 0 until packages.length()) {
                val p = packages.optJSONObject(i) ?: continue
                val vc = p.optLong("versionCode", -1L)
                val vn = p.optString("versionName").trim()
                if (vc <= 0L) continue
                if (vc == suggestedCode) {
                    chosenCode = vc
                    chosenName = vn
                    break
                }
                if (vc > chosenCode) {
                    chosenCode = vc
                    chosenName = vn
                }
            }
            if (chosenCode <= 0L) return null
            val cleanBase = repoBaseUrl.trimEnd('/')
            return ResolvedPackageVersion(
                packageName = packageName,
                versionName = chosenName.ifBlank { chosenCode.toString() },
                versionCode = chosenCode,
                directApkUrl = "$cleanBase/${packageName}_${chosenCode}.apk",
                fileFormat = "APK",
            )
        }

        private fun extractPackageNameFromUrl(url: String): String {
            val segment = url.trim().trimEnd('/').substringAfterLast('/').substringBefore('?')
            return SafeUrlValidator.sanitizePackageName(segment).orEmpty()
        }
    }
}
