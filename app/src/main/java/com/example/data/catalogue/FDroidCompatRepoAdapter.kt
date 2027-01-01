package com.example.data.catalogue

import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.data.network.NetworkClient
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.VersionUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Reusable F-Droid-compatible repository adapter supporting `index-v2.json` and `index-v1.json`
 * with ETag / If-Modified-Since conditional caching and full package metadata extraction
 * (checksums, signer fingerprints, ABIs, minSdk, sizes, icons, screenshots, and release notes).
 */
class FDroidCompatRepoAdapter(
    private val networkClient: NetworkClient,
    val sourceId: String,
    val sourceName: String,
    val repoBaseUrl: String,
    val webBaseUrl: String,
    private val descriptionText: String,
    private val preferV2Index: Boolean = true,
) : StoreConnector {

    override val descriptor: SourceDescriptor = SourceDescriptor(
        id = sourceId,
        storeId = StoreId.APP_MARKETPLACE,
        name = sourceName,
        description = descriptionText,
        baseUrl = webBaseUrl,
        capabilities = setOf(
            ConnectorCapability.CATALOGUE_SYNC,
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.RELEASE_METADATA,
            ConnectorCapability.DIRECT_DOWNLOAD,
            ConnectorCapability.UPDATE_CHECK,
            ConnectorCapability.CONFIGURABLE_REPO,
        ),
        isOfficialApi = true,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    private val syncMutex = Mutex()

    @Volatile
    private var cachedApps: List<CatalogueApp> = emptyList()

    @Volatile
    private var cachedResolvedByPkg: Map<String, ResolvedPackageVersion> = emptyMap()

    @Volatile
    private var cachedAtMs: Long = 0L

    @Volatile
    private var etag: String = ""

    @Volatile
    private var lastModified: String = ""

    suspend fun fetchCatalogue(
        force: Boolean = false,
        limit: Int = 60,
    ): Result<List<CatalogueApp>> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && cachedApps.isNotEmpty() && now - cachedAtMs < INDEX_TTL_MS) {
                return@withContext Result.success(cachedApps.take(limit))
            }
            val cleanRepo = repoBaseUrl.trimEnd('/')
            val candidates = if (preferV2Index) {
                listOf("$cleanRepo/index-v2.json" to true, "$cleanRepo/index-v1.json" to false)
            } else {
                listOf("$cleanRepo/index-v1.json" to false, "$cleanRepo/index-v2.json" to true)
            }

            var lastFailure: Exception? = null
            for ((indexUrl, isV2) in candidates) {
                try {
                    val res = networkClient.getConditional(
                        url = indexUrl,
                        accept = "application/json",
                        etag = etag,
                        lastModified = lastModified,
                        bypassCache = force,
                        maxRetries = 1,
                    )
                    when (res) {
                        is NetworkClient.ConditionalGetResult.NotModified -> {
                            etag = res.etag
                            lastModified = res.lastModified
                            cachedAtMs = now
                            if (cachedApps.isNotEmpty()) {
                                return@withContext Result.success(cachedApps.take(limit))
                            }
                        }
                        is NetworkClient.ConditionalGetResult.Body -> {
                            val parsed = if (isV2) {
                                parseIndexV2(res.body, sourceId, sourceName, cleanRepo, webBaseUrl)
                            } else {
                                parseIndexV1(res.body, sourceId, sourceName, cleanRepo, webBaseUrl)
                            }
                            if (parsed.apps.isNotEmpty()) {
                                etag = res.etag
                                lastModified = res.lastModified
                                cachedApps = parsed.apps
                                cachedResolvedByPkg = parsed.resolvedByPkg
                                cachedAtMs = now
                                return@withContext Result.success(parsed.apps.take(limit))
                            }
                        }
                    }
                } catch (e: NetworkClient.RateLimitException) {
                    lastFailure = e
                    break
                } catch (e: Exception) {
                    lastFailure = e
                }
            }
            if (cachedApps.isNotEmpty()) {
                Result.success(cachedApps.take(limit))
            } else {
                Result.failure(lastFailure ?: IllegalStateException("$sourceName index unavailable."))
            }
        }
    }

    suspend fun searchCatalogue(query: String, limit: Int = 25): Result<List<CatalogueApp>> {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.length < 2) return Result.success(emptyList())
        return fetchCatalogue(force = false, limit = 300).map { all ->
            all.filter { app ->
                app.name.lowercase(Locale.US).contains(clean) ||
                    app.packageName.lowercase(Locale.US).contains(clean) ||
                    app.summary.lowercase(Locale.US).contains(clean) ||
                    app.developer.lowercase(Locale.US).contains(clean) ||
                    app.category.lowercase(Locale.US).contains(clean)
            }.take(limit)
        }
    }

    suspend fun resolveLatestPackage(packageName: String): Result<ResolvedPackageVersion> {
        val safePkg = SafeUrlValidator.sanitizePackageName(packageName)
            ?: return Result.failure(IllegalArgumentException("Invalid package name: $packageName"))
        cachedResolvedByPkg[safePkg]?.let { return Result.success(it) }
        val loaded = fetchCatalogue(force = false, limit = 500)
        if (loaded.isFailure) {
            return Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("$sourceName unavailable"))
        }
        val resolved = cachedResolvedByPkg[safePkg]
            ?: return Result.failure(IllegalStateException("Package $safePkg not found in $sourceName index."))
        return Result.success(resolved)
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
                    errorMessage = err.localizedMessage ?: "$sourceName search unavailable.",
                )
            },
        )
    }

    override suspend fun resolveLatestRelease(listing: com.example.core.store.UnifiedListing, preferredAbi: String): Result<ReleaseInfo> {
        return resolveLatestPackage(listing.packageName).map { pkg ->
            val format = VersionUtils.detectPackageFormat(pkg.directApkUrl)
            ReleaseInfo(
                tagName = "v${pkg.versionName}",
                version = pkg.versionName,
                title = "${listing.name} v${pkg.versionName}",
                changelog = pkg.whatsNew.ifBlank { "Official signed build from $sourceName." },
                publishedAt = CatalogueNormalizer.formatDateLabel(pkg.lastUpdatedMs),
                forge = com.example.domain.ForgeType.DIRECT,
                htmlUrl = listing.webUrl.ifBlank { webBaseUrl },
                assets = listOf(
                    ReleaseAsset(
                        name = pkg.directApkUrl.substringAfterLast('/'),
                        downloadUrl = pkg.directApkUrl,
                        sizeBytes = pkg.sizeBytes,
                        architecture = pkg.nativeAbis.firstOrNull() ?: "universal",
                        packageFormat = format,
                        isCompatible = true,
                        expectedSha256 = pkg.sha256,
                    )
                ),
            )
        }
    }

    data class ParsedRepoIndex(
        val apps: List<CatalogueApp>,
        val resolvedByPkg: Map<String, ResolvedPackageVersion>,
    )

    companion object {
        private const val INDEX_TTL_MS = 60L * 60L * 1000L

        fun guardianProject(networkClient: NetworkClient) = FDroidCompatRepoAdapter(
            networkClient = networkClient,
            sourceId = StoreSourceIds.GUARDIAN_PROJECT,
            sourceName = "Guardian Project",
            repoBaseUrl = "https://guardianproject.info/fdroid/repo",
            webBaseUrl = "https://guardianproject.info/fdroid/",
            descriptionText = "Official Guardian Project privacy & security Android repository (Orbot, ObscuraCam, ProofMode).",
        )

        fun microG(networkClient: NetworkClient) = FDroidCompatRepoAdapter(
            networkClient = networkClient,
            sourceId = StoreSourceIds.MICROG,
            sourceName = "microG Official",
            repoBaseUrl = "https://microg.org/fdroid/repo",
            webBaseUrl = "https://microg.org/fdroid/",
            descriptionText = "Official microG open-source Services Core & companion repository signed by the microG team.",
        )

        fun divestOs(networkClient: NetworkClient) = FDroidCompatRepoAdapter(
            networkClient = networkClient,
            sourceId = StoreSourceIds.DIVESTOS,
            sourceName = "DivestOS Official",
            repoBaseUrl = "https://divestos.org/fdroid/official",
            webBaseUrl = "https://divestos.org/fdroid/official/",
            descriptionText = "Official DivestOS hardened privacy & FOSS Android repository (Mulch, Hypatia, Extirpater).",
        )

        fun parseIndexV2(
            rawJson: String,
            sourceId: String,
            sourceName: String,
            repoBaseUrl: String,
            webBaseUrl: String,
        ): ParsedRepoIndex {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ParsedRepoIndex(emptyList(), emptyMap())
            val packagesObj = root.optJSONObject("packages") ?: return ParsedRepoIndex(emptyList(), emptyMap())
            val cleanRepo = repoBaseUrl.trimEnd('/')
            val cleanWeb = webBaseUrl.trimEnd('/')
            val apps = ArrayList<CatalogueApp>()
            val resolvedMap = LinkedHashMap<String, ResolvedPackageVersion>()

            val pkgKeys = packagesObj.keys()
            while (pkgKeys.hasNext()) {
                val rawPkg = pkgKeys.next()
                val safePkg = SafeUrlValidator.sanitizePackageName(rawPkg) ?: continue
                val pkgEntry = packagesObj.optJSONObject(rawPkg) ?: continue
                val meta = pkgEntry.optJSONObject("metadata") ?: continue
                val versionsObj = pkgEntry.optJSONObject("versions")

                val name = readLocalizedText(meta, "name").orEmpty().trim()
                if (CatalogueNormalizer.isPlaceholderOrArtifactName(name)) continue
                val summary = readLocalizedText(meta, "summary").orEmpty().trim()
                val description = readLocalizedText(meta, "description").orEmpty().trim()
                val developer = meta.optString("authorName").trim()
                val license = meta.optString("license").trim()
                val addedMs = meta.optLong("added", 0L)
                val lastUpdatedMetaMs = meta.optLong("lastUpdated", 0L)
                val webSite = SafeUrlValidator.sanitizeExternalUrl(meta.optString("webSite")).orEmpty()
                val sourceCode = SafeUrlValidator.sanitizeExternalUrl(meta.optString("sourceCode")).orEmpty()
                val categories = readJsonStringArray(meta.optJSONArray("categories"))
                val rawCategory = categories.firstOrNull().orEmpty()

                val iconRel = readLocalizedAssetName(meta, "icon")
                val iconUrl = when {
                    !iconRel.isNullOrBlank() && iconRel.startsWith("http") -> iconRel
                    !iconRel.isNullOrBlank() -> "$cleanRepo/${iconRel.trimStart('/')}"
                    else -> "$cleanRepo/$safePkg/en-US/icon.png"
                }
                val screenshots = readLocalizedScreenshots(meta, cleanRepo)

                // Pick newest compatible version from `versions`
                var bestVc = -1L
                var bestVn = ""
                var bestApkRel = ""
                var bestSha = ""
                var bestSize = 0L
                var bestMinSdk = 0
                var bestSigner = ""
                var bestAbis: List<String> = emptyList()
                var bestWhatsNew = ""
                var bestAdded = lastUpdatedMetaMs

                if (versionsObj != null) {
                    val verKeys = versionsObj.keys()
                    while (verKeys.hasNext()) {
                        val vk = verKeys.next()
                        val verObj = versionsObj.optJSONObject(vk) ?: continue
                        val manifest = verObj.optJSONObject("manifest") ?: continue
                        val fileObj = verObj.optJSONObject("file") ?: continue
                        val vc = manifest.optLong("versionCode", -1L)
                        val vn = manifest.optString("versionName").trim()
                        val apkName = fileObj.optString("name").trim()
                        if (vc <= 0L || apkName.isBlank()) continue
                        if (vc > bestVc) {
                            bestVc = vc
                            bestVn = vn
                            bestApkRel = apkName
                            bestSha = fileObj.optString("sha256").trim()
                            bestSize = fileObj.optLong("size", 0L)
                            bestAdded = maxOf(lastUpdatedMetaMs, verObj.optLong("added", 0L))
                            bestMinSdk = manifest.optJSONObject("usesSdk")?.optInt("minSdkVersion", 0) ?: 0
                            bestAbis = readJsonStringArray(manifest.optJSONArray("nativecode"))
                            bestSigner = manifest.optJSONObject("signer")
                                ?.optJSONArray("sha256")
                                ?.optString(0)
                                .orEmpty()
                                .trim()
                            bestWhatsNew = readLocalizedText(verObj, "whatsNew").orEmpty().trim()
                        }
                    }
                }

                val hasVersion = bestVc > 0L && bestApkRel.isNotBlank()
                val directApkUrl = if (hasVersion) "$cleanRepo/${bestApkRel.trimStart('/')}" else ""
                val resolved = if (hasVersion) {
                    ResolvedPackageVersion(
                        packageName = safePkg,
                        versionName = bestVn.ifBlank { bestVc.toString() },
                        versionCode = bestVc,
                        directApkUrl = directApkUrl,
                        fileFormat = "APK",
                        sha256 = bestSha,
                        sizeBytes = bestSize,
                        signerSha256 = bestSigner,
                        minSdkVersion = bestMinSdk,
                        nativeAbis = bestAbis,
                        whatsNew = bestWhatsNew,
                        lastUpdatedMs = bestAdded,
                    ).also { resolvedMap[safePkg] = it }
                } else null

                val appWebUrl = webSite.ifBlank { sourceCode }.ifBlank { "$cleanWeb/packages/$safePkg/" }
                val rawItem = CatalogueApp(
                    stableId = "genuine:$sourceId:$safePkg",
                    packageName = safePkg,
                    name = name,
                    summary = summary.ifBlank { description.take(140) },
                    description = description.ifBlank { summary },
                    versionName = resolved?.versionName.orEmpty(),
                    versionCode = resolved?.versionCode ?: 0L,
                    iconUrl = iconUrl,
                    developer = developer,
                    category = rawCategory,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    classification = AppClassification.GENUINE,
                    lastUpdatedLabel = CatalogueNormalizer.formatDateLabel(bestAdded),
                    compatibilityNote = if (bestMinSdk > 0) "Android SDK $bestMinSdk+ • Signed by $sourceName" else "Signed by $sourceName",
                    changelog = bestWhatsNew,
                    license = license,
                    webUrl = appWebUrl,
                    directDownloadUrl = directApkUrl,
                    fileFormat = if (hasVersion) "APK" else "",
                    expectedSha256 = bestSha,
                    supportsDirectDownload = hasVersion,
                    externalHandoffOnly = !hasVersion,
                    capabilityNote = if (hasVersion) "Direct APK via $sourceName" else "Metadata only",
                    lastUpdatedMs = bestAdded,
                    addedAtMs = addedMs,
                    sizeBytes = bestSize,
                    expectedSignerSha256 = bestSigner,
                    minSdkVersion = bestMinSdk,
                    supportedAbis = bestAbis,
                    screenshots = screenshots,
                    originalProjectUrl = sourceCode.ifBlank { webSite },
                )
                CatalogueNormalizer.validateAndNormalize(rawItem)?.let(apps::add)
            }

            val sorted = apps.sortedWith(
                compareByDescending<CatalogueApp> { CatalogueNormalizer.metadataQualityScore(it) }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            return ParsedRepoIndex(sorted, resolvedMap)
        }

        fun parseIndexV1(
            rawJson: String,
            sourceId: String,
            sourceName: String,
            repoBaseUrl: String,
            webBaseUrl: String,
        ): ParsedRepoIndex {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return ParsedRepoIndex(emptyList(), emptyMap())
            val appsArr = root.optJSONArray("apps") ?: return ParsedRepoIndex(emptyList(), emptyMap())
            val pkgsObj = root.optJSONObject("packages") ?: JSONObject()
            val cleanRepo = repoBaseUrl.trimEnd('/')
            val cleanWeb = webBaseUrl.trimEnd('/')

            val apps = ArrayList<CatalogueApp>(appsArr.length())
            val resolvedMap = LinkedHashMap<String, ResolvedPackageVersion>()

            for (i in 0 until appsArr.length()) {
                val appObj = appsArr.optJSONObject(i) ?: continue
                val safePkg = SafeUrlValidator.sanitizePackageName(appObj.optString("packageName")) ?: continue
                val name = appObj.optString("name").trim()
                    .ifBlank { readLocalizedV1Text(appObj, "name").orEmpty().trim() }
                if (CatalogueNormalizer.isPlaceholderOrArtifactName(name)) continue
                val summary = appObj.optString("summary").trim()
                    .ifBlank { readLocalizedV1Text(appObj, "summary").orEmpty().trim() }
                val description = appObj.optString("description").trim()
                    .ifBlank { readLocalizedV1Text(appObj, "description").orEmpty().trim() }
                val developer = appObj.optString("authorName").trim()
                val license = appObj.optString("license").trim()
                val addedMs = appObj.optLong("added", 0L)
                val lastUpdatedMs = appObj.optLong("lastUpdated", 0L)
                val suggestedVc = appObj.optLong("suggestedVersionCode", -1L)
                val webSite = SafeUrlValidator.sanitizeExternalUrl(appObj.optString("webSite")).orEmpty()
                val sourceCode = SafeUrlValidator.sanitizeExternalUrl(appObj.optString("sourceCode")).orEmpty()
                val categories = readJsonStringArray(appObj.optJSONArray("categories"))
                val iconRel = appObj.optString("icon").trim()
                val iconUrl = when {
                    iconRel.startsWith("http") -> iconRel
                    iconRel.isNotBlank() -> "$cleanRepo/icons/${iconRel.trimStart('/')}"
                    else -> "$cleanRepo/$safePkg/en-US/icon.png"
                }

                val pkgArr = pkgsObj.optJSONArray(safePkg)
                var chosenObj: JSONObject? = null
                var chosenVc = -1L
                if (pkgArr != null) {
                    for (j in 0 until pkgArr.length()) {
                        val p = pkgArr.optJSONObject(j) ?: continue
                        val vc = p.optLong("versionCode", -1L)
                        val apkName = p.optString("apkName").trim()
                        if (vc <= 0L || apkName.isBlank()) continue
                        if (vc == suggestedVc) {
                            chosenObj = p
                            chosenVc = vc
                            break
                        }
                        if (vc > chosenVc) {
                            chosenObj = p
                            chosenVc = vc
                        }
                    }
                }

                val apkName = chosenObj?.optString("apkName")?.trim().orEmpty()
                val directApkUrl = if (apkName.isNotBlank()) "$cleanRepo/${apkName.trimStart('/')}" else ""
                val vn = chosenObj?.optString("versionName")?.trim().orEmpty()
                val hashType = chosenObj?.optString("hashType")?.trim().orEmpty()
                val hash = chosenObj?.optString("hash")?.trim()
                    ?.takeIf { hashType.isBlank() || hashType.equals("sha256", ignoreCase = true) }.orEmpty()
                val size = chosenObj?.optLong("size", 0L) ?: 0L
                val minSdk = chosenObj?.optInt("minSdkVersion", 0) ?: 0
                val signer = chosenObj?.optString("signer")?.trim().orEmpty()
                val abis = readJsonStringArray(chosenObj?.optJSONArray("nativecode"))
                val pkgAdded = maxOf(lastUpdatedMs, chosenObj?.optLong("added", 0L) ?: 0L)

                val hasVersion = chosenVc > 0L && directApkUrl.isNotBlank()
                if (hasVersion) {
                    resolvedMap[safePkg] = ResolvedPackageVersion(
                        packageName = safePkg,
                        versionName = vn.ifBlank { chosenVc.toString() },
                        versionCode = chosenVc,
                        directApkUrl = directApkUrl,
                        fileFormat = "APK",
                        sha256 = hash,
                        sizeBytes = size,
                        signerSha256 = signer,
                        minSdkVersion = minSdk,
                        nativeAbis = abis,
                        lastUpdatedMs = pkgAdded,
                    )
                }

                val rawItem = CatalogueApp(
                    stableId = "genuine:$sourceId:$safePkg",
                    packageName = safePkg,
                    name = name,
                    summary = summary.ifBlank { description.take(140) },
                    description = description.ifBlank { summary },
                    versionName = vn.ifBlank { if (chosenVc > 0) chosenVc.toString() else "" },
                    versionCode = chosenVc.coerceAtLeast(0L),
                    iconUrl = iconUrl,
                    developer = developer,
                    category = categories.firstOrNull().orEmpty(),
                    sourceId = sourceId,
                    sourceName = sourceName,
                    classification = AppClassification.GENUINE,
                    lastUpdatedLabel = CatalogueNormalizer.formatDateLabel(pkgAdded),
                    compatibilityNote = if (minSdk > 0) "Android SDK $minSdk+ • Signed by $sourceName" else "Signed by $sourceName",
                    license = license,
                    webUrl = webSite.ifBlank { sourceCode }.ifBlank { "$cleanWeb/packages/$safePkg/" },
                    directDownloadUrl = directApkUrl,
                    fileFormat = if (hasVersion) "APK" else "",
                    expectedSha256 = hash,
                    supportsDirectDownload = hasVersion,
                    externalHandoffOnly = !hasVersion,
                    capabilityNote = if (hasVersion) "Direct APK via $sourceName" else "Metadata only",
                    lastUpdatedMs = pkgAdded,
                    addedAtMs = addedMs,
                    sizeBytes = size,
                    expectedSignerSha256 = signer,
                    minSdkVersion = minSdk,
                    supportedAbis = abis,
                    originalProjectUrl = sourceCode.ifBlank { webSite },
                )
                CatalogueNormalizer.validateAndNormalize(rawItem)?.let(apps::add)
            }

            val sorted = apps.sortedWith(
                compareByDescending<CatalogueApp> { CatalogueNormalizer.metadataQualityScore(it) }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            return ParsedRepoIndex(sorted, resolvedMap)
        }

        private fun readLocalizedText(parent: JSONObject, field: String): String? {
            val raw = parent.opt(field) ?: return null
            if (raw is String) return raw
            if (raw is JSONObject) {
                raw.optString("en-US").takeIf { it.isNotBlank() }?.let { return it }
                raw.optString("en").takeIf { it.isNotBlank() }?.let { return it }
                val keys = raw.keys()
                while (keys.hasNext()) {
                    val v = raw.optString(keys.next())
                    if (v.isNotBlank()) return v
                }
            }
            return null
        }

        private fun readLocalizedV1Text(appObj: JSONObject, field: String): String? {
            val localized = appObj.optJSONObject("localized") ?: return null
            val localeKeys = listOf("en-US", "en") + localized.keys().asSequence().toList()
            for (loc in localeKeys.distinct()) {
                val block = localized.optJSONObject(loc) ?: continue
                val value = block.optString(field).trim()
                if (value.isNotBlank()) return value
            }
            return null
        }

        private fun readLocalizedAssetName(parent: JSONObject, field: String): String? {
            val obj = parent.optJSONObject(field) ?: return parent.optString(field).takeIf { it.isNotBlank() }
            val localeOrder = listOf("en-US", "en") + obj.keys().asSequence().toList()
            for (loc in localeOrder.distinct()) {
                val entry = obj.optJSONObject(loc) ?: continue
                val name = entry.optString("name").trim()
                if (name.isNotBlank()) return name
            }
            return null
        }

        private fun readLocalizedScreenshots(meta: JSONObject, cleanRepo: String): List<String> {
            val scr = meta.optJSONObject("screenshots")?.optJSONObject("phone") ?: return emptyList()
            val localeOrder = listOf("en-US", "en") + scr.keys().asSequence().toList()
            for (loc in localeOrder.distinct()) {
                val arr = scr.optJSONArray(loc) ?: continue
                val urls = buildList {
                    for (i in 0 until arr.length()) {
                        val fileObj = arr.optJSONObject(i)
                        val rel = fileObj?.optString("name")?.trim().orEmpty().ifBlank { arr.optString(i).trim() }
                        if (rel.isNotBlank()) {
                            add(if (rel.startsWith("http")) rel else "$cleanRepo/${rel.trimStart('/')}")
                        }
                    }
                }
                if (urls.isNotEmpty()) return urls.take(6)
            }
            return emptyList()
        }

        private fun readJsonStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }
    }
}
