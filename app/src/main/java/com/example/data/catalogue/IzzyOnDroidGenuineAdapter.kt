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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

class IzzyOnDroidGenuineAdapter(
    private val networkClient: NetworkClient,
    private val namesApiUrl: String = DEFAULT_NAMES_URL,
    private val packageApiBaseUrl: String = DEFAULT_PACKAGE_API_URL,
    private val repoBaseUrl: String = DEFAULT_REPO_BASE_URL,
) : StoreConnector {

    override val descriptor: SourceDescriptor = SourceDescriptor(
        id = AppClassificationPolicy.SOURCE_IZZYONDROID,
        storeId = StoreId.APP_MARKETPLACE,
        name = "IzzyOnDroid",
        description = "Official IzzyOnDroid repository hosting developer-signed open-source Android APKs.",
        baseUrl = "https://apt.izzysoft.de/fdroid/",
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

    private val indexMutex = Mutex()

    @Volatile
    private var cachedIndex: List<CatalogueApp> = emptyList()

    @Volatile
    private var cachedRichResolved: Map<String, ResolvedPackageVersion> = emptyMap()

    @Volatile
    private var cachedIndexAtMs: Long = 0L

    @Volatile
    private var indexEtag: String = ""

    @Volatile
    private var indexLastModified: String = ""

    suspend fun fetchIndex(force: Boolean = false): Result<List<CatalogueApp>> = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && cachedIndex.isNotEmpty() && now - cachedIndexAtMs < INDEX_TTL_MS) {
                return@withContext Result.success(cachedIndex)
            }
            val cleanRepo = repoBaseUrl.trimEnd('/')
            // 1. Prefer full F-Droid repo index-v2.json / index-v1.json for real descriptions, icons, versions, hashes & timestamps
            val richCandidates = listOf(
                "$cleanRepo/index-v2.json" to true,
                "$cleanRepo/index-v1.json" to false,
            )
            for ((url, isV2) in richCandidates) {
                try {
                    val res = networkClient.getConditional(
                        url = url,
                        accept = "application/json",
                        etag = indexEtag,
                        lastModified = indexLastModified,
                        bypassCache = force,
                        maxRetries = 0,
                    )
                    when (res) {
                        is NetworkClient.ConditionalGetResult.NotModified -> {
                            indexEtag = res.etag
                            indexLastModified = res.lastModified
                            cachedIndexAtMs = now
                            if (cachedIndex.isNotEmpty()) {
                                return@withContext Result.success(cachedIndex)
                            }
                        }
                        is NetworkClient.ConditionalGetResult.Body -> {
                            val parsed = if (isV2) {
                                FDroidCompatRepoAdapter.parseIndexV2(
                                    rawJson = res.body,
                                    sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                                    sourceName = "IzzyOnDroid",
                                    repoBaseUrl = cleanRepo,
                                    webBaseUrl = "https://apt.izzysoft.de/fdroid/index/apk",
                                )
                            } else {
                                FDroidCompatRepoAdapter.parseIndexV1(
                                    rawJson = res.body,
                                    sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                                    sourceName = "IzzyOnDroid",
                                    repoBaseUrl = cleanRepo,
                                    webBaseUrl = "https://apt.izzysoft.de/fdroid/index/apk",
                                )
                            }
                            if (parsed.apps.isNotEmpty()) {
                                indexEtag = res.etag
                                indexLastModified = res.lastModified
                                cachedIndex = parsed.apps
                                cachedRichResolved = parsed.resolvedByPkg
                                cachedIndexAtMs = now
                                return@withContext Result.success(parsed.apps)
                            }
                        }
                    }
                } catch (rl: NetworkClient.RateLimitException) {
                    return@withContext if (cachedIndex.isNotEmpty()) Result.success(cachedIndex) else Result.failure(rl)
                } catch (_: Exception) {
                    // Fall through to next rich endpoint or namesApiUrl
                }
            }

            // 2. Fallback to lightweight /api/v1/names index when full index is unavailable
            runCatching {
                val raw = networkClient.getString(namesApiUrl, maxRetries = 1)
                val parsed = parseNamesIndex(raw, repoBaseUrl)
                if (parsed.isNotEmpty()) {
                    cachedIndex = parsed
                    cachedIndexAtMs = now
                }
                parsed
            }
        }
    }

    suspend fun fetchPage(offset: Int = 0, limit: Int = 40, force: Boolean = false): Result<List<CatalogueApp>> =
        fetchIndex(force).map { all ->
            if (offset >= all.size) emptyList()
            else all.subList(offset.coerceAtLeast(0), (offset + limit).coerceAtMost(all.size))
        }

    suspend fun searchCatalogue(query: String, limit: Int = 25): Result<List<CatalogueApp>> {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.length < 2) return Result.success(emptyList())
        return fetchIndex(force = false).map { all ->
            all.filter { app ->
                app.name.lowercase(Locale.US).contains(clean) ||
                    app.packageName.lowercase(Locale.US).contains(clean) ||
                    app.summary.lowercase(Locale.US).contains(clean) ||
                    app.developer.lowercase(Locale.US).contains(clean)
            }.take(limit)
        }
    }

    suspend fun totalIndexedCount(): Int = cachedIndex.size

    suspend fun resolveLatestPackage(packageName: String): Result<ResolvedPackageVersion> =
        withContext(Dispatchers.IO) {
            val safePkg = SafeUrlValidator.sanitizePackageName(packageName)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid package name: $packageName"))
            cachedRichResolved[safePkg]?.let { return@withContext Result.success(it) }
            runCatching {
                val url = "${packageApiBaseUrl.trimEnd('/')}/$safePkg"
                val raw = networkClient.getString(url, maxRetries = 1)
                parsePackageVersionJson(safePkg, raw, repoBaseUrl)
                    ?: throw IllegalStateException("No installable versions published on IzzyOnDroid for $safePkg.")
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
                    isFromCache = cachedIndexAtMs > 0L,
                )
            },
            onFailure = { err ->
                ConnectorSearchResult(
                    source = descriptor,
                    listings = emptyList(),
                    status = if (err is NetworkClient.RateLimitException) SourceStatus.RATE_LIMITED else SourceStatus.DEGRADED,
                    errorMessage = err.localizedMessage ?: "IzzyOnDroid index unavailable.",
                )
            },
        )
    }

    companion object {
        const val DEFAULT_NAMES_URL = "https://apt.izzysoft.de/fdroid/api/v1/names"
        const val DEFAULT_PACKAGE_API_URL = "https://apt.izzysoft.de/fdroid/api/v1/packages"
        const val DEFAULT_REPO_BASE_URL = "https://apt.izzysoft.de/fdroid/repo"
        private const val INDEX_TTL_MS = 60L * 60L * 1000L

        fun parseNamesIndex(rawJson: String, repoBaseUrl: String = DEFAULT_REPO_BASE_URL): List<CatalogueApp> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val cleanBase = repoBaseUrl.trimEnd('/')
            val out = ArrayList<CatalogueApp>(root.length())
            val keys = root.keys()
            while (keys.hasNext()) {
                val rawPkg = keys.next()
                val pkg = SafeUrlValidator.sanitizePackageName(rawPkg) ?: continue
                val displayName = root.optString(rawPkg).trim()
                if (displayName.isBlank() || CatalogueNormalizer.isPlaceholderOrArtifactName(displayName)) continue
                out.add(
                    CatalogueApp(
                        stableId = "genuine:${AppClassificationPolicy.SOURCE_IZZYONDROID}:$pkg",
                        packageName = pkg,
                        name = displayName,
                        summary = "Signed open-source Android app ($pkg) on IzzyOnDroid.",
                        description = "Original developer-signed APK hosted by the IzzyOnDroid F-Droid repository ($pkg).",
                        iconUrl = "$cleanBase/$pkg/en-US/icon.png",
                        category = "Open Source",
                        sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
                        sourceName = "IzzyOnDroid",
                        classification = AppClassification.GENUINE,
                        compatibilityNote = "Original developer-signed APK",
                        license = "Open Source (IzzyOnDroid)",
                        webUrl = "https://apt.izzysoft.de/fdroid/index/apk/$pkg",
                        fileFormat = "APK",
                        supportsDirectDownload = true,
                        externalHandoffOnly = false,
                        capabilityNote = "Direct APK via IzzyOnDroid",
                    )
                )
            }
            return out.sortedWith(
                compareByDescending<CatalogueApp> { it.name.firstOrNull()?.isLetter() == true }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
        }

        fun parsePackageVersionJson(
            packageName: String,
            rawJson: String,
            repoBaseUrl: String = DEFAULT_REPO_BASE_URL,
        ): ResolvedPackageVersion? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val suggestedCode = root.optString("suggestedVersionCode").toLongOrNull()
                ?: root.optLong("suggestedVersionCode", -1L)
            val packages = root.optJSONArray("packages") ?: return null
            if (packages.length() == 0) return null

            var chosenObj: JSONObject? = null
            var chosenCode = -1L
            for (i in 0 until packages.length()) {
                val p = packages.optJSONObject(i) ?: continue
                val vc = p.optString("versionCode").toLongOrNull() ?: p.optLong("versionCode", -1L)
                if (vc <= 0L) continue
                if (vc == suggestedCode) {
                    chosenCode = vc
                    chosenObj = p
                    break
                }
                if (vc > chosenCode) {
                    chosenCode = vc
                    chosenObj = p
                }
            }
            if (chosenCode <= 0L || chosenObj == null) return null
            val chosenName = chosenObj.optString("versionName").trim()
            val apkName = chosenObj.optString("apkName").trim()
            val cleanBase = repoBaseUrl.trimEnd('/')
            val directUrl = if (apkName.isNotBlank()) {
                "$cleanBase/${apkName.trimStart('/')}"
            } else {
                "$cleanBase/${packageName}_${chosenCode}.apk"
            }
            val hashType = chosenObj.optString("hashType").trim()
            val hash = chosenObj.optString("hash").trim()
                .takeIf { hashType.isBlank() || hashType.equals("sha256", ignoreCase = true) }.orEmpty()
            val size = chosenObj.optLong("size", 0L)
            val minSdk = chosenObj.optInt("minSdkVersion", 0)
            val signer = chosenObj.optString("signer").trim()
            val abisArr = chosenObj.optJSONArray("nativecode")
            val abis = buildList {
                if (abisArr != null) {
                    for (i in 0 until abisArr.length()) {
                        val a = abisArr.optString(i).trim()
                        if (a.isNotBlank()) add(a)
                    }
                }
            }
            return ResolvedPackageVersion(
                packageName = packageName,
                versionName = chosenName.ifBlank { chosenCode.toString() },
                versionCode = chosenCode,
                directApkUrl = directUrl,
                fileFormat = "APK",
                sha256 = hash,
                sizeBytes = size,
                signerSha256 = signer,
                minSdkVersion = minSdk,
                nativeAbis = abis,
            )
        }
    }
}
