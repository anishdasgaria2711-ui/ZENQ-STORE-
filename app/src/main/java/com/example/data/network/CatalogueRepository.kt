package com.example.data.network

import com.example.branding.BrandConfig
import com.example.data.local.CachedAppDao
import com.example.data.local.CachedAppEntity
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.CuratedBundle
import com.example.domain.MagiskModule
import com.example.domain.ReleaseNoteEntry
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class CatalogueRepository(
    private val networkClient: NetworkClient,
    private val cachedAppDao: CachedAppDao,
) {
    val cachedApps: Flow<List<StoreApp>> = cachedAppDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    private val fetchMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Fetches the live Orion-Data `data` branch catalogue (with GitHub, GitLab, Codeberg,
     * JSDelivr, and `main` failover) and enriches listings with real GitHub star counts
     * from `data/stars.json`. Never overwrites a populated cache with an empty response.
     */
    suspend fun fetchMainCatalogue(existingCount: Int = 0): Result<List<StoreApp>> = withContext(Dispatchers.IO) {
        fetchMutex.lock()
        try {
            var lastError: Exception? = null
            var parsedApps: List<StoreApp> = emptyList()

            for (mirrorUrl in BrandConfig.CATALOG_APPS_MIRRORS) {
                try {
                    val raw = networkClient.getString(mirrorUrl, maxRetries = 1)
                    val parsed = parseAppsJson(raw)
                    if (parsed.isNotEmpty()) {
                        parsedApps = parsed
                        break
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }

            if (OrionCatalogProcessor.shouldKeepExistingCatalog(parsedApps.size, existingCount)) {
                return@withContext Result.failure(
                    lastError ?: IllegalStateException("Catalogue mirror returned empty payload; keeping cached apps.")
                )
            }
            if (parsedApps.isEmpty()) {
                return@withContext Result.failure(
                    lastError ?: IllegalStateException("All Orion-Data mirrors failed.")
                )
            }

            // Enrich with real GitHub stars from Orion-Data's data/stars.json
            val stars = fetchStarsMap()
            val enriched = if (stars.isNotEmpty()) {
                OrionCatalogProcessor.applyStars(parsedApps, stars)
            } else {
                parsedApps
            }

            val now = System.currentTimeMillis()
            cachedAppDao.replaceByOrigin("Orion-Data", enriched.map { it.toEntity(now) })
            Result.success(enriched)
        } finally {
            fetchMutex.unlock()
        }
    }

    suspend fun fetchStarsMap(): Map<String, Int> = withContext(Dispatchers.IO) {
        for (url in BrandConfig.rawMirrors(BrandConfig.CATALOG_STARS_URL)) {
            try {
                val raw = networkClient.getString(url, maxRetries = 1)
                val map = OrionCatalogProcessor.parseStars(raw)
                if (map.isNotEmpty()) return@withContext map
            } catch (_: Exception) {
                // try next mirror
            }
        }
        emptyMap()
    }

    suspend fun fetchStoreConfig(): Result<StoreConfigData> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        for (url in BrandConfig.CATALOG_CONFIG_URLS) {
            try {
                val raw = networkClient.getString(url, maxRetries = 1)
                return@withContext Result.success(parseStoreConfig(raw))
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException("Unable to load Orion config.json"))
    }

    suspend fun fetchShizukuCatalogue(): Result<List<StoreApp>> = withContext(Dispatchers.IO) {
        try {
            val md = networkClient.getString(BrandConfig.SHIZUKU_AWESOME_README_URL)
            val parsed = parseAwesomeShizuku(md)
            if (parsed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                cachedAppDao.replaceByOrigin("awesome-shizuku", parsed.map { it.toEntity(now) })
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchMagiskModules(): Result<List<MagiskModule>> = withContext(Dispatchers.IO) {
        try {
            val raw = networkClient.getString(BrandConfig.MAGISK_ALT_REPO_URL)
            val parsed = parseMagiskModules(raw)
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchReleaseNotes(): Result<List<ReleaseNoteEntry>> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        for (url in BrandConfig.rawMirrors(BrandConfig.CATALOG_RELEASE_NOTES_URL)) {
            try {
                val raw = networkClient.getString(url, maxRetries = 1)
                return@withContext Result.success(parseReleaseNotes(raw))
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException("Unable to load release notes."))
    }

    internal fun parseAppsJson(raw: String): List<StoreApp> {
        val trimmed = raw.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("apps") ?: obj.optJSONArray("data") ?: JSONArray()
            }
            else -> return emptyList()
        }

        val results = mutableListOf<StoreApp>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val rawId = obj.optString("id").trim().ifBlank {
                obj.optString("packageName").trim().ifBlank {
                    name.lowercase().replace(Regex("[^a-z0-9]+"), "-")
                }
            }
            if (name.isBlank() && rawId.isBlank()) continue
            val finalName = name.ifBlank { rawId }

            val shots = mutableListOf<String>()
            obj.optJSONArray("screenshots")?.let { arr ->
                for (j in 0 until arr.length()) {
                    val s = com.example.ui.icons.ZenqIconEngine.normalizeIconUrl(arr.optString(j))
                    if (s.isNotEmpty()) shots.add(s)
                }
            }
            val tags = readStringList(obj.optJSONArray("tags"))
            val patches = readStringList(obj.optJSONArray("patches"))

            val repoUrl = obj.optString("repoUrl").trim()
            val githubRepo = obj.optString("githubRepo").trim().ifBlank {
                if ("github.com/" in repoUrl.lowercase()) {
                    repoUrl.substringAfter("github.com/").split('/').take(2).joinToString("/")
                        .removeSuffix(".git").trimEnd('/')
                } else ""
            }
            val gitlabRepo = obj.optString("gitlabRepo").trim()
            val codebergRepo = obj.optString("codebergRepo").trim().ifBlank {
                if ("codeberg.org/" in repoUrl.lowercase()) {
                    repoUrl.substringAfter("codeberg.org/").split('/').take(2).joinToString("/")
                        .removeSuffix(".git").trimEnd('/')
                } else ""
            }
            val rawCategory = obj.optString("category").trim().ifBlank { "Utility" }
            val canonicalCat = OrionCatalogProcessor.canonicalCategory(rawCategory)
            val packageName = obj.optString("packageName").trim()
            val releaseKeyword = obj.optString("releaseKeyword").trim()
            val rawIcon = obj.optString("icon")
                .ifBlank { obj.optString("iconUrl") }
                .ifBlank { obj.optString("icon_url") }
                .ifBlank { obj.optString("logo") }
            val iconUrl = com.example.ui.icons.ZenqIconEngine.normalizeIconUrl(rawIcon)
            val rawDownloadUrl = obj.optString("downloadUrl").trim()
            val downloadUrl = if (rawDownloadUrl == "#") "" else rawDownloadUrl
            val developer = obj.optString("developer").trim()
            val author = obj.optString("author").trim()
                .ifBlank { developer }
                .ifBlank { githubRepo.substringBefore('/').ifBlank { "Community" } }

            val desc = obj.optString("description").trim()
            val isShizuku = obj.optBoolean("isShizuku", false) ||
                "shizuku" in finalName.lowercase() ||
                "shizuku" in desc.lowercase()

            val depHints = mutableListOf<String>()
            listOf("dependencies", "requires", "companions").forEach { key ->
                val depArr = obj.optJSONArray(key)
                if (depArr != null) {
                    depHints.addAll(readStringList(depArr))
                } else {
                    val single = obj.optString(key).trim()
                    if (single.isNotBlank()) depHints.add(single)
                }
            }
            val requiresMicroG = obj.optBoolean("requiresMicroG", false) ||
                obj.optBoolean("requiresGms", false) ||
                obj.optBoolean("requiresGmsCore", false) ||
                obj.optBoolean("needsMicroG", false) ||
                depHints.any { h -> "microg" in h.lowercase() || "gmscore" in h.lowercase() }

            val rawVer = obj.optString("latestVersion").trim()
                .ifBlank { obj.optString("version").trim() }
            val downloadCount = if (obj.has("downloadCount") && !obj.isNull("downloadCount")) {
                obj.optLong("downloadCount", -1L).takeIf { it >= 0L }
            } else null

            val aliases = OrionCatalogProcessor.buildAliases(
                id = rawId,
                name = finalName,
                packageName = packageName,
                releaseKeyword = releaseKeyword,
            )

            results.add(
                StoreApp(
                    id = rawId,
                    name = finalName,
                    description = desc,
                    iconUrl = iconUrl,
                    repoUrl = repoUrl,
                    githubRepo = githubRepo,
                    gitlabRepo = gitlabRepo,
                    gitlabDomain = obj.optString("gitlabDomain").trim().ifBlank { "gitlab.com" },
                    codebergRepo = codebergRepo,
                    releaseKeyword = releaseKeyword,
                    packageName = packageName,
                    category = canonicalCat,
                    author = author,
                    downloadUrl = downloadUrl,
                    screenshots = shots,
                    platform = obj.optString("platform").trim().ifBlank { "Android" },
                    isShizuku = isShizuku,
                    latestVersion = rawVer,
                    featured = obj.optBoolean("featured", false),
                    isNew = obj.optBoolean("isNew", false),
                    sourceOrigin = "Orion-Data",
                    requiresMicroG = requiresMicroG,
                    dependencyHints = depHints,
                    developer = developer,
                    license = obj.optString("license").trim(),
                    officialSite = OrionCatalogProcessor.sanitizeUrl(obj.optString("officialSite")),
                    telegram = obj.optString("telegram").trim(),
                    patches = patches,
                    stars = null,
                    downloadCount = downloadCount,
                    sizeLabel = obj.optString("size").trim(),
                    isNonFree = obj.optBoolean("isNonFree", false),
                    tags = tags,
                    aliases = aliases,
                )
            )
        }
        return results
    }

    internal fun parseStoreConfig(raw: String): StoreConfigData {
        val obj = JSONObject(raw)
        val spotlightIds = mutableListOf<String>()
        val bundles = mutableListOf<CuratedBundle>()
        obj.optJSONArray("storefrontModules")?.let { modules ->
            for (i in 0 until modules.length()) {
                val m = modules.optJSONObject(i) ?: continue
                when (m.optString("type")) {
                    "curved_apps" -> spotlightIds.addAll(readStringList(m.optJSONArray("appIds")))
                    "recommendation_bundles" -> {
                        m.optJSONArray("bundles")?.let { bArr ->
                            for (j in 0 until bArr.length()) {
                                val b = bArr.optJSONObject(j) ?: continue
                                val ids = readStringList(b.optJSONArray("appIds"))
                                if (ids.isNotEmpty()) {
                                    bundles.add(
                                        CuratedBundle(
                                            id = b.optString("id", "bundle_$j"),
                                            title = b.optString("title", "Curated Pack"),
                                            description = b.optString("description"),
                                            badge = b.optString("badge"),
                                            appIds = ids,
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return StoreConfigData(
            announcement = obj.optString("announcement").trim(),
            latestStoreVersion = obj.optString("latestStoreVersion").trim(),
            curatedSpotlightIds = spotlightIds.distinct(),
            recommendedBundles = bundles,
        )
    }

    private fun readStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun parseAwesomeShizuku(markdown: String): List<StoreApp> {
        val list = mutableListOf<StoreApp>()
        var currentCategory = "Shizuku Tools"
        val lineRegex = Regex("""^[-*]\s+\[([^\]]+)]\((https?://[^)]+)\)\s*[-–—:]?\s*(.*)$""")
        val headingRegex = Regex("""^#{2,3}\s+(.+)$""")
        val seenIds = mutableSetOf<String>()

        for (rawLine in markdown.lines()) {
            val line = rawLine.trim()
            headingRegex.matchEntire(line)?.let { match ->
                val title = match.groupValues[1].trim()
                if (title.length in 2..40 && !title.contains("Contents", ignoreCase = true) &&
                    !title.contains("Contributing", ignoreCase = true)
                ) {
                    currentCategory = title.replace(Regex("[^A-Za-z0-9 &/+\\-]"), "").trim()
                }
                return@let
            }
            val match = lineRegex.matchEntire(line) ?: continue
            val name = match.groupValues[1].trim()
            val url = match.groupValues[2].trim()
            val desc = match.groupValues[3]
                .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
                .trim()
            if (name.isBlank() || url.isBlank()) continue
            val isForge = "github.com/" in url || "gitlab" in url || "codeberg.org/" in url
            if (!isForge) continue

            val slug = "shz_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            if (!seenIds.add(slug)) continue

            val gh = if ("github.com/" in url) {
                url.substringAfter("github.com/").split('/').take(2).joinToString("/").removeSuffix(".git")
            } else ""
            val cb = if ("codeberg.org/" in url) {
                url.substringAfter("codeberg.org/").split('/').take(2).joinToString("/").removeSuffix(".git")
            } else ""
            val gl = if ("gitlab.com/" in url) {
                url.substringAfter("gitlab.com/").split('/').take(2).joinToString("/").removeSuffix(".git")
            } else ""

            list.add(
                StoreApp(
                    id = slug,
                    name = name,
                    description = desc.ifBlank { "Community Shizuku-enabled Android utility." },
                    iconUrl = if (gh.isNotBlank()) "https://github.com/${gh.substringBefore('/')}.png?size=128" else "",
                    repoUrl = url,
                    githubRepo = gh,
                    gitlabRepo = gl,
                    gitlabDomain = "gitlab.com",
                    codebergRepo = cb,
                    releaseKeyword = "apk",
                    packageName = "",
                    category = currentCategory.ifBlank { "Shizuku Tools" },
                    author = gh.substringBefore('/').ifBlank { cb.substringBefore('/') }.ifBlank { "Community" },
                    downloadUrl = "",
                    screenshots = emptyList(),
                    platform = "Android",
                    isShizuku = true,
                    sourceOrigin = "awesome-shizuku",
                )
            )
        }
        return list
    }

    private fun parseMagiskModules(raw: String): List<MagiskModule> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("modules") ?: return emptyList()
        val list = mutableListOf<MagiskModule>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (id.isBlank()) continue
            val displayName = obj.optString("name").trim().ifBlank { id }
            list.add(
                MagiskModule(
                    id = id,
                    name = displayName,
                    description = obj.optString("description").trim(),
                    author = obj.optString("author").trim().ifBlank { "Community" },
                    version = obj.optString("version").trim(),
                    versionCode = obj.optInt("versionCode", 0),
                    propUrl = obj.optString("prop_url").trim(),
                    zipUrl = obj.optString("zip_url").trim(),
                    repoUrl = obj.optString("repo_url").trim().ifBlank {
                        "https://github.com/Magisk-Modules-Alt-Repo/$id"
                    },
                    lastUpdate = obj.optLong("last_update", 0L),
                    stars = obj.optInt("stars", 0),
                )
            )
        }
        return list.sortedByDescending { it.stars }
    }

    private fun parseReleaseNotes(raw: String): List<ReleaseNoteEntry> {
        val arr = OrionCatalogProcessor.parseReleaseNotesJson(raw) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val changesArr = obj.optJSONArray("changes")
            val notesText = if (changesArr != null && changesArr.length() > 0) {
                (0 until changesArr.length()).mapNotNull { idx ->
                    changesArr.optString(idx).trim().takeIf { it.isNotEmpty() }
                }.joinToString("\n• ", prefix = "• ")
            } else {
                obj.optString("notes").ifBlank { obj.optString("body") }
            }
            ReleaseNoteEntry(
                version = obj.optString("version"),
                date = obj.optString("date"),
                title = obj.optString("title"),
                notes = notesText,
            )
        }
    }

    private fun StoreApp.toEntity(now: Long) = CachedAppEntity(
        id = id,
        name = name,
        description = description,
        iconUrl = iconUrl,
        repoUrl = repoUrl,
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        gitlabDomain = gitlabDomain,
        codebergRepo = codebergRepo,
        releaseKeyword = releaseKeyword,
        packageName = packageName,
        category = category,
        author = author,
        downloadUrl = downloadUrl,
        screenshotsJoined = screenshots.joinToString("\n"),
        platform = platform,
        isShizuku = isShizuku,
        latestVersion = latestVersion,
        featured = featured,
        isNew = isNew,
        sourceOrigin = sourceOrigin,
        requiresMicroG = requiresMicroG,
        dependencyHintsJoined = dependencyHints.joinToString("\n"),
        developer = developer,
        license = license,
        officialSite = officialSite,
        telegram = telegram,
        patchesJoined = patches.joinToString("\n"),
        stars = stars,
        downloadCount = downloadCount,
        sizeLabel = sizeLabel,
        isNonFree = isNonFree,
        tagsJoined = tags.joinToString("\n"),
        aliasesJoined = aliases.joinToString("\n"),
        cachedAt = now,
    )

    private fun CachedAppEntity.toDomain() = StoreApp(
        id = id,
        name = name,
        description = description,
        iconUrl = iconUrl,
        repoUrl = repoUrl,
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        gitlabDomain = gitlabDomain,
        codebergRepo = codebergRepo,
        releaseKeyword = releaseKeyword,
        packageName = packageName,
        category = category,
        author = author,
        downloadUrl = downloadUrl,
        screenshots = screenshotsJoined.split('\n').filter { it.isNotBlank() },
        platform = platform,
        isShizuku = isShizuku,
        latestVersion = latestVersion,
        featured = featured,
        isNew = isNew,
        sourceOrigin = sourceOrigin,
        requiresMicroG = requiresMicroG,
        dependencyHints = dependencyHintsJoined.split('\n').filter { it.isNotBlank() },
        developer = developer,
        license = license,
        officialSite = officialSite,
        telegram = telegram,
        patches = patchesJoined.split('\n').filter { it.isNotBlank() },
        stars = stars,
        downloadCount = downloadCount,
        sizeLabel = sizeLabel,
        isNonFree = isNonFree,
        tags = tagsJoined.split('\n').filter { it.isNotBlank() },
        aliases = aliasesJoined.split('\n').filter { it.isNotBlank() },
    )
}
