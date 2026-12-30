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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ForgeReleaseResolver(private val networkClient: NetworkClient) {

    // In-memory cache of fetched Orion data-plane shard JSON payloads keyed by shard URL
    private val bucketCache = ConcurrentHashMap<String, String>()

    fun clearShardCache() {
        bucketCache.clear()
    }

    private suspend fun fetchShardRelease(
        app: StoreApp,
        repoSlug: String,
        preferredAbi: String,
    ): ReleaseInfo? {
        val clean = repoSlug.trim().trim('/').removeSuffix(".git")
        if (!clean.contains('/')) return null
        val primaryUrl = OrionDataPlane.shardUrl(BrandConfig.CATALOG_DATA_BASE, clean)
        val cached = bucketCache[primaryUrl]
        if (cached != null) {
            return OrionCatalogProcessor.resolveReleaseFromBucket(app, clean, cached, preferredAbi)
        }
        for (url in BrandConfig.rawMirrors(primaryUrl)) {
            try {
                val json = networkClient.getString(url, maxRetries = 0)
                if (json.isNotBlank() && json.trimStart().startsWith("{")) {
                    bucketCache[primaryUrl] = json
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

    suspend fun resolveLatestRelease(
        app: StoreApp,
        preferredForge: ForgeType? = null,
        preferredAbi: String = "auto",
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        // 1. Try Orion's tiered sharded data plane FIRST (instant, zero API rate limits,
        //    and supports multi-app generic package buckets like Grininja/community-builds).
        if (preferredForge == null) {
            OrionCatalogProcessor.primaryRepoKey(app)?.let { repoKey ->
                fetchShardRelease(app, repoKey, preferredAbi)?.let { return@withContext Result.success(it) }
            }
        } else {
            val preferredRepo = when (preferredForge) {
                ForgeType.GITHUB -> app.githubRepo
                ForgeType.GITLAB -> app.gitlabRepo
                ForgeType.CODEBERG -> app.codebergRepo
                else -> ""
            }
            if (preferredRepo.isNotBlank()) {
                fetchShardRelease(app, preferredRepo, preferredAbi)?.let { return@withContext Result.success(it) }
            }
        }

        // 2. Fallback to live upstream forge APIs
        val forgeOrder = buildList {
            if (preferredForge != null && preferredForge in app.availableForges) add(preferredForge)
            app.availableForges.forEach { if (it !in this) add(it) }
        }
        var lastError: Exception? = null
        for (forge in forgeOrder) {
            val res = when (forge) {
                ForgeType.GITHUB -> if (app.githubRepo.isNotBlank()) {
                    fetchGitHubRelease(app.githubRepo, app.releaseKeyword, preferredAbi)
                } else null
                ForgeType.GITLAB -> if (app.gitlabRepo.isNotBlank()) {
                    fetchGitLabRelease(app.gitlabDomain.ifBlank { "gitlab.com" }, app.gitlabRepo, app.releaseKeyword, preferredAbi)
                } else null
                ForgeType.CODEBERG -> if (app.codebergRepo.isNotBlank()) {
                    fetchCodebergRelease(app.codebergRepo, app.releaseKeyword, preferredAbi)
                } else null
                ForgeType.DIRECT -> if (app.downloadUrl.isNotBlank() && app.downloadUrl != "#") {
                    val fileName = app.downloadUrl.substringAfterLast('/').substringBefore('?').ifBlank { "${app.id}.apk" }
                    Result.success(
                        ReleaseInfo(
                            tagName = app.latestVersion.ifBlank { "direct" },
                            version = app.latestVersion.ifBlank { "Direct" },
                            title = "Direct Download",
                            changelog = "Direct APK download link configured for this listing.",
                            publishedAt = "",
                            forge = ForgeType.DIRECT,
                            htmlUrl = app.repoUrl.ifBlank { app.downloadUrl },
                            assets = listOf(
                                ReleaseAsset(
                                    name = fileName,
                                    downloadUrl = app.downloadUrl,
                                    sizeBytes = 0L,
                                    architecture = VersionUtils.detectArchitecture(fileName),
                                    packageFormat = VersionUtils.detectPackageFormat(fileName),
                                    isCompatible = true,
                                )
                            ),
                        )
                    )
                } else null
                else -> null
            }
            if (res != null) {
                if (res.isSuccess) return@withContext res
                lastError = res.exceptionOrNull() as? Exception
            }
        }

        if (app.downloadUrl.isNotBlank()) {
            val fileName = app.downloadUrl.substringAfterLast('/').substringBefore('?').ifBlank { "${app.id}.apk" }
            return@withContext Result.success(
                ReleaseInfo(
                    tagName = app.latestVersion.ifBlank { "direct" },
                    version = app.latestVersion.ifBlank { "Direct" },
                    title = "Configured Download URL",
                    changelog = "Resolved using the direct URL fallback.",
                    publishedAt = "",
                    forge = ForgeType.DIRECT,
                    htmlUrl = app.repoUrl.ifBlank { app.downloadUrl },
                    assets = listOf(
                        ReleaseAsset(
                            name = fileName,
                            downloadUrl = app.downloadUrl,
                            sizeBytes = 0L,
                            architecture = VersionUtils.detectArchitecture(fileName),
                            packageFormat = VersionUtils.detectPackageFormat(fileName),
                            isCompatible = true,
                        )
                    ),
                )
            )
        }
        Result.failure(lastError ?: IllegalStateException("No supported release forge found for ${app.name}."))
    }

    suspend fun resolveForOrbit(source: OrbitSource, preferredAbi: String = "auto"): Result<ReleaseInfo> {
        val detected = VersionUtils.detectSourceFromUrl(source.url)
        val slug = source.repoSlug.ifBlank { detected.repoSlug }
        return when (source.forgeType) {
            ForgeType.GITHUB -> fetchGitHubRelease(slug, "", preferredAbi)
            ForgeType.GITLAB -> fetchGitLabRelease(detected.domain.ifBlank { "gitlab.com" }, slug, "", preferredAbi)
            ForgeType.CODEBERG -> fetchCodebergRelease(slug, "", preferredAbi)
            ForgeType.DIRECT -> {
                val fileName = source.url.substringAfterLast('/').substringBefore('?').ifBlank { "${source.name}.apk" }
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
                                architecture = VersionUtils.detectArchitecture(fileName),
                                packageFormat = VersionUtils.detectPackageFormat(fileName),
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
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/')
        try {
            val jsonStr = try {
                networkClient.getString(
                    url = "https://api.github.com/repos/$clean/releases/latest",
                    headers = mapOf("Accept" to "application/vnd.github+json"),
                    forge = ForgeType.GITHUB,
                    maxRetries = 1,
                )
            } catch (_: Exception) {
                val listStr = networkClient.getString(
                    url = "https://api.github.com/repos/$clean/releases?per_page=3",
                    headers = mapOf("Accept" to "application/vnd.github+json"),
                    forge = ForgeType.GITHUB,
                    maxRetries = 1,
                )
                val arr = JSONArray(listStr)
                if (arr.length() == 0) return@withContext Result.failure(IllegalStateException("No releases published on GitHub for $clean"))
                arr.getJSONObject(0).toString()
            }
            val obj = JSONObject(jsonStr)
            Result.success(parseGitHubStyleRelease(obj, ForgeType.GITHUB, releaseKeyword, preferredAbi))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCodebergRelease(
        repoSlug: String,
        releaseKeyword: String,
        preferredAbi: String,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        val clean = repoSlug.trim().trim('/')
        try {
            val listStr = networkClient.getString(
                url = "https://codeberg.org/api/v1/repos/$clean/releases?limit=3",
                forge = ForgeType.CODEBERG,
                maxRetries = 1,
            )
            val arr = JSONArray(listStr)
            if (arr.length() == 0) return@withContext Result.failure(IllegalStateException("No releases published on Codeberg for $clean"))
            Result.success(parseGitHubStyleRelease(arr.getJSONObject(0), ForgeType.CODEBERG, releaseKeyword, preferredAbi))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchGitLabRelease(
        domain: String,
        repoSlug: String,
        releaseKeyword: String,
        preferredAbi: String,
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(repoSlug.trim().trim('/'), "UTF-8")
            val listStr = networkClient.getString(
                url = "https://$domain/api/v4/projects/$encoded/releases?per_page=3",
                forge = ForgeType.GITLAB,
                maxRetries = 1,
            )
            val arr = JSONArray(listStr)
            if (arr.length() == 0) return@withContext Result.failure(IllegalStateException("No releases published on GitLab for $repoSlug"))
            val obj = arr.getJSONObject(0)
            val tag = obj.optString("tag_name")
            val assetsObj = obj.optJSONObject("assets")
            val links = assetsObj?.optJSONArray("links") ?: JSONArray()
            val assets = mutableListOf<ReleaseAsset>()
            for (i in 0 until links.length()) {
                val link = links.optJSONObject(i) ?: continue
                val url = link.optString("direct_asset_url").ifBlank { link.optString("url") }
                val name = link.optString("name").ifBlank { url.substringAfterLast('/') }
                if (url.isNotBlank() && VersionUtils.isInstallableAsset(name + url)) {
                    assets.add(
                        ReleaseAsset(
                            name = name,
                            downloadUrl = url,
                            sizeBytes = 0L,
                            architecture = VersionUtils.detectArchitecture(name),
                            packageFormat = VersionUtils.detectPackageFormat(name),
                            isCompatible = isAbiCompatible(VersionUtils.detectArchitecture(name), preferredAbi),
                        )
                    )
                }
            }
            val sortedAssets = assets.sortedByDescending {
                VersionUtils.scoreAssetCompatibility(it.name, releaseKeyword, preferredAbi)
            }
            Result.success(
                ReleaseInfo(
                    tagName = tag,
                    version = VersionUtils.normalize(tag).ifBlank { tag },
                    title = obj.optString("name").ifBlank { tag },
                    changelog = obj.optString("description").trim(),
                    publishedAt = obj.optString("released_at").take(10),
                    forge = ForgeType.GITLAB,
                    htmlUrl = obj.optJSONObject("_links")?.optString("self").orEmpty()
                        .ifBlank { "https://$domain/$repoSlug/-/releases" },
                    assets = sortedAssets,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseGitHubStyleRelease(
        obj: JSONObject,
        forge: ForgeType,
        releaseKeyword: String,
        preferredAbi: String,
    ): ReleaseInfo {
        val tag = obj.optString("tag_name")
        val assetsArr = obj.optJSONArray("assets") ?: JSONArray()
        val assets = mutableListOf<ReleaseAsset>()
        for (i in 0 until assetsArr.length()) {
            val a = assetsArr.optJSONObject(i) ?: continue
            val name = a.optString("name")
            val dl = a.optString("browser_download_url")
            if (dl.isBlank() || !OrionCatalogProcessor.isInstallerAsset(name, dl)) continue
            val arch = VersionUtils.detectArchitecture(name)
            assets.add(
                ReleaseAsset(
                    name = name,
                    downloadUrl = dl,
                    sizeBytes = a.optLong("size", 0L),
                    contentType = a.optString("content_type"),
                    architecture = arch,
                    packageFormat = VersionUtils.detectPackageFormat(name),
                    isCompatible = isAbiCompatible(arch, preferredAbi),
                )
            )
        }
        val sortedAssets = assets.sortedByDescending {
            VersionUtils.scoreAssetCompatibility(it.name, releaseKeyword, preferredAbi)
        }
        return ReleaseInfo(
            tagName = tag,
            version = VersionUtils.normalize(tag).ifBlank { tag },
            title = obj.optString("name").ifBlank { tag },
            changelog = obj.optString("body").trim(),
            publishedAt = obj.optString("published_at").ifBlank { obj.optString("created_at") }.take(10),
            forge = forge,
            htmlUrl = obj.optString("html_url"),
            assets = sortedAssets,
            isPrerelease = obj.optBoolean("prerelease", false),
        )
    }

    private fun isAbiCompatible(arch: String, preferredAbi: String): Boolean {
        if (arch == "universal") return true
        val abis = if (preferredAbi != "auto" && preferredAbi.isNotBlank()) listOf(preferredAbi) else VersionUtils.deviceAbis()
        return arch in abis
    }

    companion object {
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
