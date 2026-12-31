package com.example.data.network

import com.example.branding.BrandConfig
import com.example.data.orion.OrionCatalogProcessor
import com.example.data.orion.OrionDataPlane
import com.example.domain.ForgeType
import com.example.domain.OrbitSource
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.StoreApp
import com.example.domain.VersionUtils
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ForgeReleaseResolver(private val networkClient: NetworkClient) {

    private data class ConditionalReleaseCache(
        val etag: String,
        val lastModified: String,
        val fetchedAt: Long,
        val releases: List<ReleaseInfo>,
    )

    // In-memory cache of fetched Orion data-plane shard JSON payloads keyed by shard URL (timestamp -> json)
    private val bucketCache = ConcurrentHashMap<String, Pair<Long, String>>()

    // Short-lived per-repo fresh upstream release cache to avoid duplicate network bursts within a check cycle
    private val freshReleaseCache = ConcurrentHashMap<String, Pair<Long, List<ReleaseInfo>>>()

    // Conditional ETag/Last-Modified cache for GitHub releases endpoints
    private val githubConditionalCache = ConcurrentHashMap<String, ConditionalReleaseCache>()

    // Single-flight deduplication for concurrent GitHub release requests
    private val inFlightGitHub = ConcurrentHashMap<String, Deferred<Result<ReleaseInfo>>>()

    fun clearShardCache() {
        bucketCache.clear()
        freshReleaseCache.clear()
        githubConditionalCache.clear()
    }

    private suspend fun fetchShardRelease(
        app: StoreApp,
        repoSlug: String,
        preferredAbi: String,
        forceFresh: Boolean = false,
    ): ReleaseInfo? {
        val clean = repoSlug.trim().trim('/').removeSuffix(".git")
        if (!clean.contains('/')) return null
        val primaryUrl = OrionDataPlane.shardUrl(BrandConfig.CATALOG_DATA_BASE, clean)
        val cachedEntry = bucketCache[primaryUrl]
        if (cachedEntry != null) {
            val ageMs = System.currentTimeMillis() - cachedEntry.first
            if (!forceFresh || ageMs < SHARD_BURST_COALESCE_MS) {
                return OrionCatalogProcessor.resolveReleaseFromBucket(app, clean, cachedEntry.second, preferredAbi)
            }
        }
        for (url in BrandConfig.rawMirrors(primaryUrl)) {
            try {
                val json = networkClient.getString(url, maxRetries = 0)
                if (json.isNotBlank() && json.trimStart().startsWith("{")) {
                    bucketCache[primaryUrl] = System.currentTimeMillis() to json
                    val resolved = OrionCatalogProcessor.resolveReleaseFromBucket(app, clean, json, preferredAbi)
                    if (resolved != null) return resolved
                    return null
                }
            } catch (_: Exception) {
                // try next mirror or fall through to live forge API
            }
        }
        return null
    }

    /**
     * Resolves the newest compatible release from the app's actual upstream source.
     *
     * When [preferLiveUpstream] is true (used by Download Latest, Update Checks, and manual
     * refreshes), queries the live upstream forge API concurrently with the Orion data plane
     * so there is no sequential round-trip penalty, picking whichever verified release is newer.
     */
    suspend fun resolveLatestRelease(
        app: StoreApp,
        preferredForge: ForgeType? = null,
        preferredAbi: String = "auto",
        preferLiveUpstream: Boolean = false,
        bypassCache: Boolean = false,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val shardRepoKey = if (preferredForge == null) {
            OrionCatalogProcessor.primaryRepoKey(app)
        } else {
            when (preferredForge) {
                ForgeType.GITHUB -> app.githubRepo
                ForgeType.GITLAB -> app.gitlabRepo
                ForgeType.CODEBERG -> app.codebergRepo
                else -> ""
            }.takeIf { it.isNotBlank() }
        }

        if (!preferLiveUpstream) {
            val shardCandidate = shardRepoKey?.let {
                fetchShardRelease(app, it, preferredAbi, forceFresh = bypassCache)
            }
            if (shardCandidate != null) {
                return@withContext Result.success(shardCandidate)
            }
        }

        val forgeOrder = buildList {
            if (preferredForge != null && preferredForge in app.availableForges) add(preferredForge)
            app.availableForges.forEach { if (it !in this) add(it) }
        }

        coroutineScope {
            val shardDeferred = async {
                shardRepoKey?.let {
                    fetchShardRelease(app, it, preferredAbi, forceFresh = bypassCache)
                }
            }

            var lastError: Exception? = null
            var liveCandidate: ReleaseInfo? = null

            for (forge in forgeOrder) {
                val res = when (forge) {
                    ForgeType.GITHUB -> if (app.githubRepo.isNotBlank()) {
                        fetchGitHubRelease(app.githubRepo, app.releaseKeyword, preferredAbi, bypassCache)
                    } else null
                    ForgeType.GITLAB -> if (app.gitlabRepo.isNotBlank()) {
                        fetchGitLabRelease(app.gitlabDomain.ifBlank { "gitlab.com" }, app.gitlabRepo, app.releaseKeyword, preferredAbi, bypassCache)
                    } else null
                    ForgeType.CODEBERG -> if (app.codebergRepo.isNotBlank()) {
                        fetchCodebergRelease(app.codebergRepo, app.releaseKeyword, preferredAbi, bypassCache)
                    } else null
                    ForgeType.DIRECT -> directFallbackRelease(app, preferredAbi)
                    else -> null
                }
                if (res != null) {
                    if (res.isSuccess) {
                        val rel = res.getOrNull()
                        if (rel != null && rel.assets.isNotEmpty()) {
                            liveCandidate = rel
                            break
                        }
                    } else {
                        lastError = res.exceptionOrNull() as? Exception
                    }
                }
            }

            val shardCandidate = shardDeferred.await()

            // Compare live forge vs Orion shard so multi-app community buckets (e.g. Grininja/community-builds)
            // and live repos always yield the strictly newest stable release.
            val chosen = pickNewerRelease(liveCandidate, shardCandidate)
            if (chosen != null) {
                return@coroutineScope Result.success(chosen)
            }

            directFallbackRelease(app, preferredAbi)?.let { return@coroutineScope it }

            Result.failure(lastError ?: IllegalStateException("No supported release forge found for ${app.name}."))
        }
    }

    private fun pickNewerRelease(live: ReleaseInfo?, shard: ReleaseInfo?): ReleaseInfo? {
        if (live == null) return shard
        if (shard == null) return live
        val cmp = VersionUtils.compareVersions(live.version, shard.version)
        return when {
            cmp > 0 -> {
                val mergedAlts = (listOf(shard) + live.alternateVersions + shard.alternateVersions)
                    .distinctBy { it.version }
                    .filterNot { it.version.equals(live.version, ignoreCase = true) }
                    .take(12)
                live.copy(alternateVersions = mergedAlts)
            }
            cmp < 0 -> {
                val mergedAlts = (listOf(live) + shard.alternateVersions + live.alternateVersions)
                    .distinctBy { it.version }
                    .filterNot { it.version.equals(shard.version, ignoreCase = true) }
                    .take(12)
                shard.copy(alternateVersions = mergedAlts)
            }
            else -> {
                // Same version: prefer live if it carries SHA-256 digests or changelog notes
                val mergedAssets = live.assets.ifEmpty { shard.assets }
                live.copy(
                    assets = mergedAssets,
                    changelog = live.changelog.ifBlank { shard.changelog },
                    alternateVersions = shard.alternateVersions.ifEmpty { live.alternateVersions },
                )
            }
        }
    }

    private fun directFallbackRelease(app: StoreApp, preferredAbi: String): Result<ReleaseInfo>? {
        val dl = app.downloadUrl.trim()
        if (dl.isBlank() || dl == "#" || !VersionUtils.isInstallableAsset(dl)) return null
        val fileName = dl.substringAfterLast('/').substringBefore('?').ifBlank { "${app.id}.apk" }
        val arch = VersionUtils.detectArchitecture(fileName)
        return Result.success(
            ReleaseInfo(
                tagName = app.latestVersion.ifBlank { "direct" },
                version = app.latestVersion.ifBlank { "Direct" },
                title = "Direct Download",
                changelog = "Direct APK download link configured for this listing.",
                publishedAt = "",
                forge = ForgeType.DIRECT,
                htmlUrl = app.repoUrl.ifBlank { dl },
                assets = listOf(
                    ReleaseAsset(
                        name = fileName,
                        downloadUrl = dl,
                        sizeBytes = 0L,
                        architecture = arch,
                        packageFormat = VersionUtils.detectPackageFormat(fileName),
                        isCompatible = isAbiCompatible(arch, preferredAbi),
                    )
                ),
            )
        )
    }

    suspend fun resolveForOrbit(source: OrbitSource, preferredAbi: String = "auto"): Result<ReleaseInfo> {
        val detected = VersionUtils.detectSourceFromUrl(source.url)
        val slug = source.repoSlug.ifBlank { detected.repoSlug }
        return when (source.forgeType) {
            ForgeType.GITHUB -> fetchGitHubRelease(slug, "", preferredAbi, bypassCache = true)
            ForgeType.GITLAB -> fetchGitLabRelease(detected.domain.ifBlank { "gitlab.com" }, slug, "", preferredAbi, bypassCache = true)
            ForgeType.CODEBERG -> fetchCodebergRelease(slug, "", preferredAbi, bypassCache = true)
            ForgeType.DIRECT -> {
                val fileName = source.url.substringAfterLast('/').substringBefore('?').ifBlank { "${source.name}.apk" }
                val arch = VersionUtils.detectArchitecture(fileName)
                Result.success(
                    ReleaseInfo(
                        tagName = "direct",
                        version = "Direct",
                        title = fileName,
                        changelog = "Direct APK asset URL tracked in Orbit.",
                        publishedAt = "",
                        forge = ForgeType.DIRECT,
                        htmlUrl = source.url,
                        assets = listOf(
                            ReleaseAsset(
                                name = fileName,
                                downloadUrl = source.url,
                                sizeBytes = 0L,
                                architecture = arch,
                                packageFormat = VersionUtils.detectPackageFormat(fileName),
                                isCompatible = isAbiCompatible(arch, preferredAbi),
                            )
                        ),
                    )
                )
            }
            else -> Result.failure(IllegalStateException("Open the website manually to inspect releases."))
        }
    }

    suspend fun fetchGitHubRelease(
        repoSlug: String,
        releaseKeyword: String,
        preferredAbi: String,
        bypassCache: Boolean = false,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/').removeSuffix(".git")
        val cacheKey = "gh:$clean:${releaseKeyword.lowercase(Locale.US)}:$preferredAbi"
        if (!bypassCache) {
            freshReleaseCache[cacheKey]?.let { (ts, list) ->
                if (System.currentTimeMillis() - ts < FRESH_CACHE_TTL_MS && list.isNotEmpty()) {
                    val primary = list.first()
                    return@withContext Result.success(primary.copy(alternateVersions = list.drop(1).take(10)))
                }
            }
        }

        // Single-flight: share an already in-flight GitHub request for the same repo/keyword/ABI.
        val existingDeferred = inFlightGitHub[cacheKey]
        if (existingDeferred != null && existingDeferred.isActive) {
            return@withContext existingDeferred.await()
        }

        coroutineScope {
            val createdDeferred = async {
                fetchGitHubReleaseNetwork(clean, cacheKey, releaseKeyword, preferredAbi, bypassCache)
            }
            val winner = inFlightGitHub.putIfAbsent(cacheKey, createdDeferred)
            val target = if (winner != null && winner.isActive) {
                createdDeferred.cancel()
                winner
            } else {
                inFlightGitHub[cacheKey] = createdDeferred
                createdDeferred
            }
            try {
                target.await()
            } finally {
                inFlightGitHub.remove(cacheKey, target)
            }
        }
    }

    private suspend fun fetchGitHubReleaseNetwork(
        clean: String,
        cacheKey: String,
        releaseKeyword: String,
        preferredAbi: String,
        bypassCache: Boolean,
    ): Result<ReleaseInfo> {
        return try {
            var listFetchError: Throwable? = null
            val perPage = if (releaseKeyword.isBlank()) 6 else 10
            val listUrl = "https://api.github.com/repos/$clean/releases?per_page=$perPage"
            val cachedCond = githubConditionalCache[cacheKey]

            val condResult = runCatching {
                networkClient.getConditional(
                    url = listUrl,
                    accept = "application/vnd.github+json",
                    etag = cachedCond?.etag.orEmpty(),
                    lastModified = cachedCond?.lastModified.orEmpty(),
                    bypassCache = bypassCache,
                    forge = ForgeType.GITHUB,
                    maxRetries = 1,
                )
            }.onFailure { err ->
                listFetchError = err
            }.getOrNull()

            if (condResult is NetworkClient.ConditionalGetResult.NotModified && cachedCond != null && cachedCond.releases.isNotEmpty()) {
                val refreshed = cachedCond.copy(
                    etag = condResult.etag,
                    lastModified = condResult.lastModified,
                    fetchedAt = System.currentTimeMillis(),
                )
                githubConditionalCache[cacheKey] = refreshed
                freshReleaseCache[cacheKey] = refreshed.fetchedAt to refreshed.releases
                val primary = refreshed.releases.first()
                return Result.success(primary.copy(alternateVersions = refreshed.releases.drop(1).take(10)))
            }

            if (listFetchError?.message?.contains("rate limit", ignoreCase = true) == true) {
                return Result.failure(listFetchError!!)
            }

            val bodyResult = condResult as? NetworkClient.ConditionalGetResult.Body
            val releasesJson = bodyResult?.body
            val parsedList = mutableListOf<ReleaseInfo>()
            if (!releasesJson.isNullOrBlank() && releasesJson.trimStart().startsWith("[")) {
                val arr = JSONArray(releasesJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    val info = parseGitHubStyleRelease(obj, ForgeType.GITHUB, releaseKeyword, preferredAbi)
                    if (info.assets.isNotEmpty()) {
                        parsedList.add(info)
                    }
                }
            }

            if (parsedList.isEmpty()) {
                val latestStr = networkClient.getString(
                    url = "https://api.github.com/repos/$clean/releases/latest",
                    headers = mapOf("Accept" to "application/vnd.github+json"),
                    forge = ForgeType.GITHUB,
                    maxRetries = 1,
                )
                val info = parseGitHubStyleRelease(JSONObject(latestStr), ForgeType.GITHUB, releaseKeyword, preferredAbi)
                if (info.assets.isNotEmpty()) parsedList.add(info)
            }

            if (parsedList.isEmpty()) {
                return Result.failure(IllegalStateException("No installable APK releases found on GitHub for $clean"))
            }

            val ordered = orderReleasesByStabilityAndVersion(parsedList)
            val now = System.currentTimeMillis()
            freshReleaseCache[cacheKey] = now to ordered
            if (bodyResult != null && (bodyResult.etag.isNotBlank() || bodyResult.lastModified.isNotBlank())) {
                githubConditionalCache[cacheKey] = ConditionalReleaseCache(
                    etag = bodyResult.etag,
                    lastModified = bodyResult.lastModified,
                    fetchedAt = now,
                    releases = ordered,
                )
            }
            val primary = ordered.first()
            Result.success(primary.copy(alternateVersions = ordered.drop(1).take(10)))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCodebergRelease(
        repoSlug: String,
        releaseKeyword: String,
        preferredAbi: String,
        bypassCache: Boolean = false,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/').removeSuffix(".git")
        val cacheKey = "cb:$clean:${releaseKeyword.lowercase(Locale.US)}:$preferredAbi"
        if (!bypassCache) {
            freshReleaseCache[cacheKey]?.let { (ts, list) ->
                if (System.currentTimeMillis() - ts < FRESH_CACHE_TTL_MS && list.isNotEmpty()) {
                    val primary = list.first()
                    return@withContext Result.success(primary.copy(alternateVersions = list.drop(1).take(10)))
                }
            }
        }
        try {
            val cbLimit = if (releaseKeyword.isBlank()) 6 else 10
            val listStr = networkClient.getString(
                url = "https://codeberg.org/api/v1/repos/$clean/releases?limit=$cbLimit",
                forge = ForgeType.CODEBERG,
                maxRetries = 1,
            )
            val arr = JSONArray(listStr)
            val parsedList = mutableListOf<ReleaseInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val info = parseGitHubStyleRelease(obj, ForgeType.CODEBERG, releaseKeyword, preferredAbi)
                if (info.assets.isNotEmpty()) parsedList.add(info)
            }
            if (parsedList.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No installable APK releases found on Codeberg for $clean"))
            }
            val ordered = orderReleasesByStabilityAndVersion(parsedList)
            freshReleaseCache[cacheKey] = System.currentTimeMillis() to ordered
            val primary = ordered.first()
            Result.success(primary.copy(alternateVersions = ordered.drop(1).take(10)))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchGitLabRelease(
        domain: String,
        repoSlug: String,
        releaseKeyword: String,
        preferredAbi: String,
        bypassCache: Boolean = false,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/').removeSuffix(".git")
        val cleanDomain = domain.ifBlank { "gitlab.com" }
        val cacheKey = "gl:$cleanDomain:$clean:${releaseKeyword.lowercase(Locale.US)}:$preferredAbi"
        if (!bypassCache) {
            freshReleaseCache[cacheKey]?.let { (ts, list) ->
                if (System.currentTimeMillis() - ts < FRESH_CACHE_TTL_MS && list.isNotEmpty()) {
                    val primary = list.first()
                    return@withContext Result.success(primary.copy(alternateVersions = list.drop(1).take(10)))
                }
            }
        }
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val glPerPage = if (releaseKeyword.isBlank()) 6 else 10
            val listStr = networkClient.getString(
                url = "https://$cleanDomain/api/v4/projects/$encoded/releases?per_page=$glPerPage",
                forge = ForgeType.GITLAB,
                maxRetries = 1,
            )
            val arr = JSONArray(listStr)
            val parsedList = mutableListOf<ReleaseInfo>()
            for (relIdx in 0 until arr.length()) {
                val obj = arr.optJSONObject(relIdx) ?: continue
                val tag = obj.optString("tag_name")
                val assetsObj = obj.optJSONObject("assets")
                val links = assetsObj?.optJSONArray("links") ?: JSONArray()
                val rawAssets = mutableListOf<ReleaseAsset>()
                for (i in 0 until links.length()) {
                    val link = links.optJSONObject(i) ?: continue
                    val url = link.optString("direct_asset_url").ifBlank { link.optString("url") }
                    val name = link.optString("name").ifBlank { url.substringAfterLast('/') }
                    if (url.isNotBlank() && VersionUtils.isInstallableAsset(name.ifBlank { url })) {
                        val arch = VersionUtils.detectArchitecture(name)
                        rawAssets.add(
                            ReleaseAsset(
                                name = name,
                                downloadUrl = url,
                                sizeBytes = 0L,
                                architecture = arch,
                                packageFormat = VersionUtils.detectPackageFormat(name),
                                isCompatible = isAbiCompatible(arch, preferredAbi),
                            )
                        )
                    }
                }
                val filteredAssets = filterAndSortKeywordAssets(rawAssets, releaseKeyword, preferredAbi)
                if (filteredAssets.isNotEmpty()) {
                    parsedList.add(
                        ReleaseInfo(
                            tagName = tag,
                            version = VersionUtils.normalize(tag).ifBlank { tag },
                            title = obj.optString("name").ifBlank { tag },
                            changelog = obj.optString("description").trim(),
                            publishedAt = obj.optString("released_at").take(10),
                            forge = ForgeType.GITLAB,
                            htmlUrl = obj.optJSONObject("_links")?.optString("self").orEmpty()
                                .ifBlank { "https://$cleanDomain/$clean/-/releases" },
                            assets = filteredAssets,
                            isPrerelease = obj.optBoolean("upcoming_release", false) ||
                                tag.contains("alpha", ignoreCase = true) ||
                                tag.contains("beta", ignoreCase = true) ||
                                tag.contains("-rc", ignoreCase = true),
                        )
                    )
                }
            }
            if (parsedList.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No installable APK releases found on GitLab for $clean"))
            }
            val ordered = orderReleasesByStabilityAndVersion(parsedList)
            freshReleaseCache[cacheKey] = System.currentTimeMillis() to ordered
            val primary = ordered.first()
            Result.success(primary.copy(alternateVersions = ordered.drop(1).take(10)))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseGitHubStyleRelease(
        obj: JSONObject,
        forge: ForgeType,
        releaseKeyword: String,
        preferredAbi: String,
    ): ReleaseInfo {
        val tag = obj.optString("tag_name")
        val body = obj.optString("body").trim()
        val bodyHashes = extractSha256MapFromBody(body)
        val assetsArr = obj.optJSONArray("assets") ?: JSONArray()
        val rawAssets = mutableListOf<ReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val a = assetsArr.optJSONObject(i) ?: continue
            val name = a.optString("name")
            val dl = a.optString("browser_download_url")
            if (dl.isBlank() || !VersionUtils.isInstallableAsset(name.ifBlank { dl })) continue
            val arch = VersionUtils.detectArchitecture(name)
            val digestRaw = a.optString("digest").trim()
            val expectedSha = when {
                digestRaw.startsWith("sha256:", ignoreCase = true) -> digestRaw.substringAfter(':').trim()
                else -> bodyHashes[name.lowercase(Locale.US)].orEmpty()
            }
            rawAssets.add(
                ReleaseAsset(
                    name = name,
                    downloadUrl = dl,
                    sizeBytes = a.optLong("size", 0L),
                    contentType = a.optString("content_type"),
                    architecture = arch,
                    packageFormat = VersionUtils.detectPackageFormat(name),
                    isCompatible = isAbiCompatible(arch, preferredAbi),
                    expectedSha256 = expectedSha,
                )
            )
        }
        val filteredAssets = filterAndSortKeywordAssets(rawAssets, releaseKeyword, preferredAbi)
        val rawTitle = obj.optString("name").ifBlank { tag }
        val tagNorm = VersionUtils.normalize(tag)
        val titleNorm = VersionUtils.normalize(rawTitle)
        val assetNorm = filteredAssets.firstOrNull()?.name?.let { VersionUtils.normalize(it) }.orEmpty()
        val normalizedVer = when {
            tagNorm.any(Char::isDigit) -> tagNorm
            titleNorm.any(Char::isDigit) -> titleNorm
            assetNorm.any(Char::isDigit) -> assetNorm
            else -> tagNorm.ifBlank { titleNorm }.ifBlank { tag }
        }
        val rawTimestamp = obj.optString("published_at").ifBlank { obj.optString("created_at") }
        return ReleaseInfo(
            tagName = tag,
            version = normalizedVer,
            title = rawTitle,
            changelog = body,
            publishedAt = rawTimestamp.take(10),
            forge = forge,
            htmlUrl = obj.optString("html_url"),
            assets = filteredAssets,
            isPrerelease = obj.optBoolean("prerelease", false),
        )
    }

    private fun filterAndSortKeywordAssets(
        assets: List<ReleaseAsset>,
        releaseKeyword: String,
        preferredAbi: String,
    ): List<ReleaseAsset> {
        val kw = releaseKeyword.trim().lowercase(Locale.US)
        val matching = if (kw.isNotEmpty() && kw != "apk" && kw != "universal") {
            val strict = assets.filter { it.name.lowercase(Locale.US).contains(kw) }
            if (strict.isNotEmpty()) strict else assets
        } else {
            assets
        }
        return matching.sortedByDescending {
            VersionUtils.scoreAssetCompatibility(it.name, releaseKeyword, preferredAbi)
        }
    }

    private fun orderReleasesByStabilityAndVersion(list: List<ReleaseInfo>): List<ReleaseInfo> {
        val stable = list.filter { !it.isPrerelease }
        val pool = stable.ifEmpty { list }
        return pool.sortedWith(
            Comparator { a, b ->
                val verCmp = VersionUtils.compareVersions(b.version, a.version)
                if (verCmp != 0) verCmp else b.publishedAt.compareTo(a.publishedAt)
            }
        )
    }

    private fun extractSha256MapFromBody(body: String): Map<String, String> {
        if (body.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        val shaRegex = Regex("""([a-fA-F0-9]{64})\s+\*?([^\s\r\n]+\.(?:apk|apks|xapk|apkm))""")
        shaRegex.findAll(body).forEach { m ->
            map[m.groupValues[2].substringAfterLast('/').lowercase(Locale.US)] = m.groupValues[1].lowercase(Locale.US)
        }
        return map
    }

    private fun isAbiCompatible(arch: String, preferredAbi: String): Boolean =
        VersionUtils.isArchitectureCompatible(arch, preferredAbi)

    fun selectBestCompatibleAsset(
        release: ReleaseInfo,
        app: StoreApp,
        preferredAbi: String,
        lockedVariant: String? = null,
    ): ReleaseAsset? = VersionUtils.selectBestAsset(
        assets = release.assets,
        releaseKeyword = app.releaseKeyword,
        preferredAbi = preferredAbi,
        lockedVariant = lockedVariant,
    )

    companion object {
        private const val FRESH_CACHE_TTL_MS = 3 * 60 * 1000L
        private const val SHARD_BURST_COALESCE_MS = 20_000L

        fun parseObtainiumJson(jsonText: String): List<OrbitSource> {
            val trimmed = jsonText.trim()
            val array = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("apps") ?: JSONArray()
                else -> return emptyList()
            }
            val results = mutableListOf<OrbitSource>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                val detected = VersionUtils.detectSourceFromUrl(url)
                results.add(
                    OrbitSource(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = obj.optString("name").ifBlank { detected.displayName },
                        url = url,
                        forgeType = detected.forgeType,
                        repoSlug = detected.repoSlug,
                        packageName = obj.optString("packageName").ifBlank { obj.optString("id") },
                        latestVersion = obj.optString("lastUpdateCheckVersion"),
                        lastCheckedAt = 0L,
                        latestAssetUrl = "",
                        releaseNotes = "",
                    )
                )
            }
            return results
        }

        fun exportObtainiumJson(sources: List<OrbitSource>): String {
            val apps = JSONArray()
            sources.forEach { src ->
                apps.put(
                    JSONObject().apply {
                        put("id", src.packageName.ifBlank { src.id })
                        put("url", src.url)
                        put("name", src.name)
                        put("author", src.repoSlug.substringBefore('/', ""))
                        put("lastUpdateCheckVersion", src.latestVersion)
                    }
                )
            }
            return JSONObject().put("apps", apps).toString(2).replace("\\/", "/")
        }
    }
}

typealias ReleaseResolver = ForgeReleaseResolver
