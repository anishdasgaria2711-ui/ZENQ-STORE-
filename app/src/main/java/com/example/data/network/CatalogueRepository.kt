package com.example.data.network

import com.example.branding.BrandConfig
import com.example.data.local.CachedAppDao
import com.example.data.local.CachedAppEntity
import com.example.domain.MagiskModule
import com.example.domain.ReleaseNoteEntry
import com.example.domain.StoreApp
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

    suspend fun fetchMainCatalogue(): Result<List<StoreApp>> = withContext(Dispatchers.IO) {
        try {
            val raw = networkClient.getString(BrandConfig.CATALOG_APPS_URL)
            val parsed = parseAppsJson(raw)
            if (parsed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                cachedAppDao.deleteByOrigin("Orion-Data")
                cachedAppDao.upsertAll(parsed.map { it.toEntity(now) })
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchShizukuCatalogue(): Result<List<StoreApp>> = withContext(Dispatchers.IO) {
        try {
            val md = networkClient.getString(BrandConfig.SHIZUKU_AWESOME_README_URL)
            val parsed = parseAwesomeShizuku(md)
            if (parsed.isNotEmpty()) {
                val now = System.currentTimeMillis()
                cachedAppDao.deleteByOrigin("awesome-shizuku")
                cachedAppDao.upsertAll(parsed.map { it.toEntity(now) })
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
        try {
            val raw = networkClient.getString(BrandConfig.CATALOG_RELEASE_NOTES_URL)
            Result.success(parseReleaseNotes(raw))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseAppsJson(raw: String): List<StoreApp> {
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
            if (name.isBlank()) continue
            val rawId = obj.optString("id").ifBlank {
                obj.optString("packageName").ifBlank { name.lowercase().replace(Regex("[^a-z0-9]+"), "-") }
            }
            val shots = mutableListOf<String>()
            val shotsArr = obj.optJSONArray("screenshots")
            if (shotsArr != null) {
                for (j in 0 until shotsArr.length()) {
                    val s = shotsArr.optString(j).trim()
                    if (s.startsWith("http")) shots.add(s)
                }
            }
            val repoUrl = obj.optString("repoUrl").trim()
            val githubRepo = obj.optString("githubRepo").trim().ifBlank {
                if ("github.com/" in repoUrl) repoUrl.substringAfter("github.com/").trimEnd('/').removeSuffix(".git") else ""
            }
            val gitlabRepo = obj.optString("gitlabRepo").trim()
            val codebergRepo = obj.optString("codebergRepo").trim().ifBlank {
                if ("codeberg.org/" in repoUrl) repoUrl.substringAfter("codeberg.org/").trimEnd('/').removeSuffix(".git") else ""
            }
            val category = obj.optString("category").trim().ifBlank { "Utility" }
            val isShizuku = obj.optBoolean("isShizuku", false) ||
                "shizuku" in name.lowercase() ||
                "shizuku" in obj.optString("description").lowercase()

            results.add(
                StoreApp(
                    id = rawId,
                    name = name,
                    description = obj.optString("description").trim(),
                    iconUrl = obj.optString("icon").trim(),
                    repoUrl = repoUrl,
                    githubRepo = githubRepo,
                    gitlabRepo = gitlabRepo,
                    gitlabDomain = obj.optString("gitlabDomain").trim().ifBlank { "gitlab.com" },
                    codebergRepo = codebergRepo,
                    releaseKeyword = obj.optString("releaseKeyword").trim(),
                    packageName = obj.optString("packageName").trim(),
                    category = category,
                    author = obj.optString("author").trim().ifBlank {
                        githubRepo.substringBefore('/').ifBlank { "Community" }
                    },
                    downloadUrl = obj.optString("downloadUrl").trim(),
                    screenshots = shots,
                    platform = obj.optString("platform").trim().ifBlank { "Android" },
                    isShizuku = isShizuku,
                    latestVersion = obj.optString("version").trim().ifBlank { obj.optString("latestVersion").trim() },
                    featured = obj.optBoolean("featured", i < 6),
                    isNew = obj.optBoolean("isNew", i in 6..15),
                    sourceOrigin = "Orion-Data",
                )
            )
        }
        return results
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
        val trimmed = raw.trim()
        val arr = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("releases") ?: obj.optJSONArray("notes") ?: return listOf(
                    ReleaseNoteEntry(
                        version = obj.optString("version", BrandConfig.VERSION_NAME),
                        date = obj.optString("date", ""),
                        title = obj.optString("title", "Latest Notes"),
                        notes = obj.optString("notes", ""),
                    )
                )
            }
            else -> return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            ReleaseNoteEntry(
                version = obj.optString("version"),
                date = obj.optString("date"),
                title = obj.optString("title"),
                notes = obj.optString("notes").ifBlank { obj.optString("body") },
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
    )
}
