package com.example.data.orion

import com.example.domain.ForgeType
import com.example.domain.ReleaseAsset
import com.example.domain.ReleaseInfo
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StorePlatform
import com.example.domain.VersionUtils
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

/**
 * Core catalogue processor, release bucket decoder, star ranker, and search engine
 * adapted directly from RookieEnough/Orion-Store (`CatalogProcessor.kt` & `Logic.kt`).
 */
object OrionCatalogProcessor {

    private val NON_ALNUM = Regex("[^a-z0-9\\s]+")
    private val SPACES = Regex("\\s+")
    private val INSTALLER_EXT = Regex("""\.(?:apk|apks|xapk|apkm)$""", RegexOption.IGNORE_CASE)
    private val NON_INSTALLER_EXT = Regex("""\.(?=[^.]*[a-z])[a-z0-9]{1,8}$""", RegexOption.IGNORE_CASE)
    private val VERSION_IN_ASSET = Regex("""[vV]?(\d+\.\d+(?:\.\d+)*(?:[-._][A-Za-z0-9]+)*)""")
    private val PACKAGE_QUERY_REGEX = Regex("""^[a-z0-9_]+(?:\.[a-z0-9_]+)+$""")

    data class SearchResults(
        val query: String,
        val primary: List<StoreApp>,
        val mentionedInDescription: List<StoreApp>,
    ) {
        val totalCount: Int get() = primary.size + mentionedInDescription.size
        val isEmpty: Boolean get() = primary.isEmpty() && mentionedInDescription.isEmpty()
    }

    data class BucketRelease(
        val tag: String,
        val title: String,
        val prerelease: Boolean,
        val publishedIso: String,
        val publishedEpochSec: Long,
        val assets: List<BucketAsset>,
        val downloadCount: Long,
        val notes: String?,
    )

    data class BucketAsset(
        val name: String,
        val url: String,
        val sizeBytes: Long,
        val downloadCount: Long,
    )

    fun normalizeToken(value: String): String =
        value.lowercase(Locale.US).replace(NON_ALNUM, " ").replace(SPACES, " ").trim()

    /** Maps duplicate/case-variant category labels onto canonical categories. */
    fun canonicalCategory(raw: String): String = when (normalizeToken(raw)) {
        "utilities", "utility", "tools", "tool", "tools utilities", "system", "automation" -> "Utility"
        "media", "streaming", "video", "multimedia", "media audio", "media entertainment" -> "Media"
        "entertainment", "movies", "iptv" -> "Entertainment"
        "productivity", "office", "notes", "calendar", "tasks", "todo" -> "Productivity"
        "music", "audio", "podcast", "podcasts", "radio" -> "Music"
        "customization", "theming", "launcher", "wallpaper", "personalization", "icon pack" -> "Customization"
        "privacy", "vpn", "adblock", "dns" -> "Privacy"
        "security", "security privacy", "password", "encryption", "authenticator", "2fa" -> "Security"
        "communication", "messaging", "messenger", "chat", "email", "mail", "sms" -> "Communication"
        "social", "fediverse", "reddit", "twitter", "bluesky" -> "Social"
        "developer", "development", "coding", "git", "terminal" -> "Development"
        "reading", "news", "books", "ebook", "rss", "reader" -> "Reading"
        "games", "game", "emulator", "gaming" -> "Games"
        "anime", "manga", "comics" -> "Anime"
        "health", "fitness", "wellness", "sports health" -> "Health"
        "educational", "education", "science education", "learning", "reference" -> "Education"
        "browsers", "browser", "browsers net", "internet", "web" -> "Browsers"
        "finance", "money", "budget", "banking", "crypto", "wallet" -> "Finance"
        "file", "files", "file manager", "file management", "storage", "backup" -> "File Management"
        "photography", "camera", "gallery", "photo", "graphics" -> "Photography"
        "navigation", "maps", "gps", "transit", "travel", "navigation life" -> "Navigation"
        "lifestyle", "weather", "food", "shopping", "recipes" -> "Lifestyle"
        "patched", "revanced", "morphe", "mod", "modded" -> "Patched"
        "tv", "android tv" -> "TV"
        "other", "misc", "miscellaneous" -> "Other"
        else -> raw.trim().ifEmpty { "Other" }
    }

    /** Preserves Orion's asset leaf decoding so checksum/signature files are never chosen as APKs. */
    fun assetLeaf(raw: String): String = raw.substringBefore('?').substringBefore('#').trimEnd('/')
        .let { if (it.lowercase(Locale.US).endsWith("/download")) it.dropLast(9) else it }
        .substringAfterLast('/')
        .let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }
        .trim()

    fun isInstallerAsset(raw: String?): Boolean {
        val leaf = assetLeaf(raw.orEmpty())
        if (leaf.isEmpty()) return false
        return INSTALLER_EXT.containsMatchIn(leaf) || !NON_INSTALLER_EXT.containsMatchIn(leaf)
    }

    fun isInstallerAsset(name: String?, url: String?): Boolean =
        isInstallerAsset(name?.takeIf { it.isNotBlank() } ?: url)

    fun extractVersionFromAssetName(name: String, fallback: String): String {
        val cleaned = name.substringBeforeLast('.')
        val match = VERSION_IN_ASSET.find(cleaned)
        return match?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun sanitizeUrl(url: String?): String =
        url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: ""

    fun githubKey(app: StoreApp): String? {
        val raw = app.githubRepo.trim().trim('/').ifBlank {
            val u = app.repoUrl.trim()
            if ("github.com/" in u.lowercase(Locale.US)) {
                u.substringAfter("github.com/").split('/').take(2).joinToString("/")
            } else ""
        }
        return raw.removeSuffix(".git").trim('/').lowercase(Locale.US).takeIf { it.contains('/') }
    }

    fun primaryRepoKey(app: StoreApp): String? {
        app.githubRepo.trim().trim('/').removeSuffix(".git").takeIf { it.contains('/') }?.let {
            return it.lowercase(Locale.US)
        }
        app.gitlabRepo.trim().trim('/').removeSuffix(".git").takeIf { it.contains('/') }?.let {
            return it.lowercase(Locale.US)
        }
        app.codebergRepo.trim().trim('/').removeSuffix(".git").takeIf { it.contains('/') }?.let {
            return it.lowercase(Locale.US)
        }
        return null
    }

    /** Guard from Orion: never overwrite an already populated catalogue with an empty response. */
    fun shouldKeepExistingCatalog(parsedCount: Int, existingCount: Int): Boolean =
        existingCount > 0 && parsedCount == 0

    /** Parses Orion-Data's `data/stars.json` (`owner/repo` lowercase -> star count). */
    fun parseStars(raw: String): Map<String, Int> {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Int>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optInt(k, -1)
            if (v >= 0) out[k.lowercase(Locale.US)] = v
        }
        return out
    }

    fun applyStars(apps: List<StoreApp>, stars: Map<String, Int>): List<StoreApp> {
        if (stars.isEmpty()) return apps
        return apps.map { app ->
            val key = githubKey(app)
            val count = key?.let { stars[it] }
            if (count != null) app.copy(stars = count) else app
        }
    }

    /**
     * Exact shard decoder adapted from Orion's `CatalogProcessor.releasesFromBucket`.
     * Handles both GitHub-style and GitLab generic package buckets (e.g. `grininja/community-builds`).
     */
    fun releasesFromBucket(repoSlug: String, rootJson: String): List<BucketRelease> {
        val map = runCatching { JSONObject(rootJson) }.getOrNull() ?: return emptyList()
        val bucket = map.optJSONObject(repoSlug)
            ?: map.optJSONObject(repoSlug.lowercase(Locale.US))
            ?: return emptyList()
        val repoPrefix = bucket.optString("p", "")
        val entries = bucket.optJSONArray("r") ?: return emptyList()

        val result = mutableListOf<BucketRelease>()
        for (i in 0 until entries.length()) {
            val o = entries.optJSONObject(i) ?: continue
            val tag = o.optString("t", "")
            val stored = o.optString("b", "")
            val base = when {
                stored.isEmpty() -> if (repoPrefix.isEmpty()) "" else "$repoPrefix$tag/"
                stored.startsWith("http") -> stored
                else -> repoPrefix + stored
            }
            val epochSec = o.optLong("d", 0L)
            val relIso = epochToIsoDate(epochSec)
            val assetsArr = o.optJSONArray("a") ?: continue
            val assets = mutableListOf<BucketAsset>()
            var totalDownloads = 0L
            for (j in 0 until assetsArr.length()) {
                val ao = assetsArr.optJSONObject(j) ?: continue
                val name = ao.optString("n", "")
                val url = ao.optString("u", "").ifEmpty { base + name }
                val count = ao.optLong("c", 0L)
                val size = ao.optLong("s", 0L)
                if (url.isNotBlank() && isInstallerAsset(name, url)) {
                    totalDownloads += count
                    assets.add(BucketAsset(name, url, size, count))
                }
            }
            if (assets.isNotEmpty()) {
                val pre = o.optString("p", "")
                result.add(
                    BucketRelease(
                        tag = tag,
                        title = o.optString("n", "").ifEmpty { tag },
                        prerelease = pre == "1" || pre.equals("true", ignoreCase = true),
                        publishedIso = relIso,
                        publishedEpochSec = epochSec,
                        assets = assets,
                        downloadCount = totalDownloads,
                        notes = o.optString("x", "").takeIf { it.isNotBlank() },
                    )
                )
            }
        }
        return result
    }

    /**
     * Converts sharded bucket releases for a specific [StoreApp] into a resolved [ReleaseInfo]
     * grouped by version (with older versions placed in [ReleaseInfo.alternateVersions]).
     * Properly handles multi-app buckets like `grininja/community-builds`, including
     * `yt-music-revanced` whose upstream `releaseKeyword` is `"music"`.
     */
    fun resolveReleaseFromBucket(
        app: StoreApp,
        repoSlug: String,
        bucketJson: String,
        preferredAbi: String,
    ): ReleaseInfo? {
        val releases = releasesFromBucket(repoSlug, bucketJson)
        if (releases.isEmpty()) return null
        val keyword = app.releaseKeyword.trim().lowercase(Locale.US)
        val kwTokens = keyword.split('-', '_', ' ').filter { it.isNotBlank() && it != "universal" }
        val isYtMusic = app.id.equals("yt-music-revanced", ignoreCase = true) ||
            app.packageName.contains("youtube.music", ignoreCase = true) ||
            (app.name.contains("yt", ignoreCase = true) && app.name.contains("music", ignoreCase = true))

        // Gather matching assets across releases
        val isRegularYoutube = !isYtMusic && (
            app.id.equals("youtube-revanced", ignoreCase = true) ||
                app.packageName.endsWith(".youtube", ignoreCase = true)
            )
        val exactAcrossBucket = mutableListOf<Pair<BucketRelease, BucketAsset>>()
        val relaxedAcrossBucket = mutableListOf<Pair<BucketRelease, BucketAsset>>()
        for (rel in releases) {
            when {
                isYtMusic && repoSlug.contains("community-builds", ignoreCase = true) -> {
                    rel.assets.filter { asset ->
                        val lower = asset.name.lowercase(Locale.US)
                        ("youtube-music" in lower || "yt-music" in lower || "ytmusic" in lower)
                    }.forEach { exactAcrossBucket.add(rel to it) }
                }
                keyword.isNotEmpty() && keyword != "apk" -> {
                    rel.assets.filter { asset ->
                        val lower = asset.name.lowercase(Locale.US)
                        lower.contains(keyword) && !(isRegularYoutube && "music" in lower)
                    }.forEach { exactAcrossBucket.add(rel to it) }
                    if (kwTokens.isNotEmpty()) {
                        rel.assets.filter { asset ->
                            val lower = asset.name.lowercase(Locale.US)
                            kwTokens.all { tok -> lower.contains(tok) } && !(isRegularYoutube && "music" in lower)
                        }.forEach { relaxedAcrossBucket.add(rel to it) }
                    }
                }
                else -> rel.assets.forEach { exactAcrossBucket.add(rel to it) }
            }
        }
        val matchingPairs = exactAcrossBucket.ifEmpty { relaxedAcrossBucket }
        if (matchingPairs.isEmpty()) return null

        val forge = when {
            app.githubRepo.equals(repoSlug, ignoreCase = true) -> ForgeType.GITHUB
            app.gitlabRepo.equals(repoSlug, ignoreCase = true) -> ForgeType.GITLAB
            app.codebergRepo.equals(repoSlug, ignoreCase = true) -> ForgeType.CODEBERG
            else -> app.primaryForge
        }

        // Group matching assets by resolved version string (tag version if valid multi-part numeric, else asset filename version)
        val grouped = LinkedHashMap<String, MutableList<Pair<BucketRelease, BucketAsset>>>()
        for (pair in matchingPairs) {
            val (rel, asset) = pair
            val tagV = VersionUtils.normalize(rel.tag)
                .takeIf { it.isNotBlank() && !it.equals("latest", ignoreCase = true) && !it.equals("vlatest", ignoreCase = true) && !it.equals("all", ignoreCase = true) && it.any(Char::isDigit) && it.contains('.') }
            val safeFallbackTag = rel.tag.trim().takeUnless {
                it.isBlank() || it.equals("latest", ignoreCase = true) || it.equals("vlatest", ignoreCase = true)
            }.orEmpty()
            val resolvedVersion = tagV ?: extractVersionFromAssetName(asset.name, safeFallbackTag).ifBlank { asset.name.substringBeforeLast('.') }
            grouped.getOrPut(resolvedVersion) { mutableListOf() }.add(pair)
        }

        val versionInfos = grouped.entries.map { (ver, pairs) ->
            val bestRel = pairs.map { it.first }
                .sortedWith(compareBy<BucketRelease> { it.prerelease }.thenByDescending { it.publishedEpochSec })
                .first()
            val seenUrls = mutableSetOf<String>()
            val assets = pairs.mapNotNull { (_, a) ->
                if (!seenUrls.add(a.url)) return@mapNotNull null
                val arch = VersionUtils.detectArchitecture(a.name)
                ReleaseAsset(
                    name = a.name,
                    downloadUrl = a.url,
                    sizeBytes = a.sizeBytes,
                    architecture = arch,
                    packageFormat = VersionUtils.detectPackageFormat(a.name),
                    isCompatible = isAbiCompatible(arch, preferredAbi),
                )
            }.sortedByDescending {
                VersionUtils.scoreAssetCompatibility(it.name, app.releaseKeyword, preferredAbi)
            }
            Triple(
                bestRel.prerelease to bestRel.publishedEpochSec,
                ver,
                ReleaseInfo(
                    tagName = bestRel.tag.ifBlank { ver },
                    version = ver,
                    title = bestRel.title.ifBlank { ver },
                    changelog = bestRel.notes.orEmpty().ifBlank {
                        "Resolved directly from the verified data plane ($repoSlug)."
                    },
                    publishedAt = bestRel.publishedIso,
                    forge = forge,
                    htmlUrl = app.repoUrl.ifBlank { assets.firstOrNull()?.downloadUrl.orEmpty() },
                    assets = assets,
                    isPrerelease = bestRel.prerelease,
                ),
            )
        }.sortedWith { a, b ->
            // Prefer non-prerelease, then semantic version desc, then publish epoch desc
            val preCmp = a.first.first.compareTo(b.first.first)
            if (preCmp != 0) preCmp
            else {
                val verCmp = VersionUtils.compareVersions(b.second, a.second)
                if (verCmp != 0) verCmp else b.first.second.compareTo(a.first.second)
            }
        }.map { it.third }

        val primary = versionInfos.firstOrNull() ?: return null
        return primary.copy(alternateVersions = versionInfos.drop(1).take(12))
    }

    private fun isAbiCompatible(arch: String, preferredAbi: String): Boolean {
        if (arch == "universal") return true
        val abis = if (preferredAbi != "auto" && preferredAbi.isNotBlank()) {
            listOf(preferredAbi)
        } else {
            VersionUtils.deviceAbis()
        }
        return arch in abis
    }

    /** Generates accurate search aliases from actual listing fields without inventing apps. */
    fun buildAliases(
        id: String,
        name: String,
        packageName: String,
        releaseKeyword: String,
    ): List<String> {
        val out = linkedSetOf<String>()
        val lowerName = name.lowercase(Locale.US)
        val lowerId = id.lowercase(Locale.US)
        val lowerPkg = packageName.lowercase(Locale.US)

        if ("yt music" in lowerName || "yt-music" in lowerId || "youtube.music" in lowerPkg) {
            out.add("youtube music")
            out.add("yt music")
            out.add("youtube")
        } else if (lowerName.startsWith("yt ")) {
            out.add(lowerName.replaceFirst("yt ", "youtube "))
            out.add("youtube")
        }
        if ("morphe" in lowerName && ("revanced" in lowerId || "revanced" in lowerPkg)) {
            out.add("revanced")
        }
        if ("google-photos" in lowerId || "apps.photos" in lowerPkg) {
            out.add("google photos")
        }
        if ("google-news" in lowerId) {
            out.add("google news")
        }
        if ("google-keyboard" in lowerId || "inputmethod.latin" in lowerPkg) {
            out.add("google keyboard")
            out.add("gboard")
        }
        if (releaseKeyword.isNotBlank() && releaseKeyword.lowercase(Locale.US) !in setOf("apk", "universal", "release", "music")) {
            out.add(releaseKeyword.replace('-', ' ').replace('_', ' ').trim())
        }
        return out.toList()
    }

    /** Smart curated collection filters built purely from real upstream catalogue records. */
    fun matchesCollection(app: StoreApp, collection: StoreCollectionFilter): Boolean {
        if (collection == StoreCollectionFilter.ALL) return true
        val name = app.name.lowercase(Locale.US)
        val id = app.id.lowercase(Locale.US)
        val pkg = app.packageName.lowercase(Locale.US)
        val author = app.author.lowercase(Locale.US)
        val dev = app.developer.lowercase(Locale.US)
        val tags = app.tags.map { it.lowercase(Locale.US) }
        val aliases = app.aliases.map { it.lowercase(Locale.US) }
        val kw = app.releaseKeyword.lowercase(Locale.US)

        return when (collection) {
            StoreCollectionFilter.ALL -> true
            StoreCollectionFilter.GOOGLE_APPS -> {
                "google" in name || "google" in id || pkg.startsWith("com.google.") ||
                    pkg.contains(".google.") || "gboard" in name || "pixel " in name ||
                    "youtube" in name || "yt music" in name || "youtube" in aliases.joinToString(" ") ||
                    "google photos" in aliases.joinToString(" ") || "google" in tags
            }
            StoreCollectionFilter.YOUTUBE -> {
                "youtube" in name || "youtube" in id || "youtube" in pkg ||
                    "youtube" in kw || aliases.any { "youtube" in it } ||
                    name.startsWith("yt ") || id.startsWith("yt-") ||
                    name.lowercase(Locale.US) in setOf("newpipe", "smarttube", "libretube", "libre tube", "tubular", "pipepipe", "noutube", "litube", "skytube")
            }
            StoreCollectionFilter.YOUTUBE_MUSIC -> {
                ("youtube" in name && "music" in name) ||
                    ("yt" in name && "music" in name) ||
                    ("youtube" in pkg && "music" in pkg) ||
                    aliases.any { "youtube music" in it || "yt music" in it } ||
                    id in setOf("yt-music-revanced", "youtube-music", "youtube-music-morphe", "simpmusic", "metrolist", "kreate", "innertune", "vivi-music", "rimusic", "harmony-music")
            }
            StoreCollectionFilter.MORPHE -> {
                "morphe" in name || "morphe" in id || pkg.startsWith("app.morphe.") ||
                    "morphe" in author || "morphe" in dev || "morphe" in tags
            }
            StoreCollectionFilter.REVANCED -> {
                "revanced" in name || "revanced" in id || "rvx" in name ||
                    pkg.startsWith("app.revanced.") || pkg.startsWith("app.rvx.") ||
                    "revanced" in author || "revanced" in dev || "revanced" in tags
            }
            StoreCollectionFilter.COMPANIONS -> {
                pkg in setOf(
                    "app.morphe.android.gms",
                    "app.revanced.android.gms",
                    "com.mgoogle.android.gms",
                    "moe.shizuku.privileged.api",
                    "com.rosan.dhizuku",
                ) || "microg" in name || "gmscore" in name || "helper for morphe" in name ||
                    "morphe download helper" in name || "pothelper" in name ||
                    id in setOf("microG-re", "microg-re", "shizuku", "dhizuku", "morphe-download-helper")
            }
        }
    }

    private fun containsWholeWord(text: String, word: String): Boolean {
        if (word.isEmpty() || text.isEmpty()) return false
        val pattern = Regex("(^|[^a-z0-9])${Regex.escape(word)}([^a-z0-9]|$)")
        return pattern.containsMatchIn(text)
    }

    private fun tokenMatches(text: String, token: String): Boolean {
        if (token.isEmpty()) return false
        // Short tokens like "yt" require whole-word match ("anytime" won't match "yt");
        // longer tokens require a word start ("gmail" won't match "janglegmail", while
        // "photo" still matches "photos" and "morphe" still matches "morpheapp").
        return if (token.length <= 3) {
            containsWholeWord(text, token)
        } else {
            Regex("(^|[^a-z0-9])${Regex.escape(token)}").containsMatchIn(text)
        }
    }

    /**
     * Weighted multi-field search engine modeled on Orion Store's `CatalogProcessor.search`
     * with strict word-boundary handling for short tokens & package segments:
     * - Searching "YouTube" puts YouTube Morphe #1, YT Music Morphe #2, and keeps remover
     *   utilities below actual YouTube clients.
     * - Searching "YT Music" puts YT Music Morphe #1 with zero "Anytime" false positives.
     * - Searching "Gmail" never false-matches "com.jairaj.janglegmail.motioneye".
     * - Separates description-only mentions so unrelated apps never crowd direct matches.
     */
    fun searchWithRelevance(
        query: String,
        apps: List<StoreApp>,
        platform: StorePlatform = StorePlatform.ALL,
        category: String = "All",
        forge: ForgeType? = null,
        collection: StoreCollectionFilter = StoreCollectionFilter.ALL,
        sort: SortOption = SortOption.RELEVANCE,
    ): SearchResults {
        val base = apps.filter { app ->
            matchesPlatform(app, platform) &&
                (category == "All" || canonicalCategory(app.category).equals(canonicalCategory(category), ignoreCase = true)) &&
                (forge == null || forge in app.availableForges) &&
                matchesCollection(app, collection)
        }

        val rawQuery = query.trim()
        if (rawQuery.isEmpty()) {
            return SearchResults(
                query = "",
                primary = sortApps(base, sort, isSearchActive = false),
                mentionedInDescription = emptyList(),
            )
        }

        val qLower = rawQuery.lowercase(Locale.US)
        val qNorm = normalizeToken(rawQuery)
        val tokens = qNorm.split(' ').filter { it.isNotBlank() }
        val isPackageQuery = !qLower.contains(' ') && qLower.contains('.') &&
            PACKAGE_QUERY_REGEX.matches(qLower)

        val primaryScored = mutableListOf<Pair<StoreApp, Int>>()
        val descScored = mutableListOf<Pair<StoreApp, Int>>()

        for (app in base) {
            val name = app.name.lowercase(Locale.US)
            val nameNorm = normalizeToken(app.name)
            val id = app.id.lowercase(Locale.US)
            val idNorm = normalizeToken(app.id)
            val pkg = app.packageName.lowercase(Locale.US)
            val pkgSegments = pkg.split('.').filter { it.isNotBlank() }
            val author = app.author.lowercase(Locale.US)
            val dev = app.developer.lowercase(Locale.US)
            val cat = canonicalCategory(app.category).lowercase(Locale.US)
            val kw = app.releaseKeyword.lowercase(Locale.US)
            val kwNorm = normalizeToken(app.releaseKeyword)
            val tags = app.tags.joinToString(" ").lowercase(Locale.US)
            val aliasListNorm = app.aliases.map { normalizeToken(it) }
            val aliases = aliasListNorm.joinToString(" ")
            val patches = app.patches.joinToString(" ").lowercase(Locale.US)
            val desc = app.description.lowercase(Locale.US)

            if (isPackageQuery) {
                val pkgScore = when {
                    pkg.isNotBlank() && pkg == qLower -> 220
                    pkg.isNotBlank() && pkg.startsWith("$qLower.") -> 110
                    pkg.isNotBlank() && pkg.contains(qLower) -> 80
                    id == qLower -> 150
                    else -> 0
                }
                if (pkgScore > 0) {
                    primaryScored.add(app to pkgScore)
                }
                continue
            }

            val isRemoverOrHelper = containsWholeWord(nameNorm, "remover") ||
                containsWholeWord(nameNorm, "cleaner")
            val primaryBlob = "$nameNorm $idNorm ${pkgSegments.joinToString(" ")} $author $dev $cat $kwNorm $tags $aliases $patches"
            val allTokensInPrimary = tokens.isNotEmpty() && tokens.all { tok -> tokenMatches(primaryBlob, tok) }

            var score = 0
            // Exact and prefix boosts
            when {
                name == qLower || nameNorm == qNorm -> score += 260
                name.startsWith(qLower) || (qNorm.isNotBlank() && nameNorm.startsWith(qNorm)) -> {
                    score += if (isRemoverOrHelper && !qNorm.contains("remover")) 65 else 115
                }
                name.contains(qLower) || (qNorm.isNotBlank() && containsWholeWord(nameNorm, qNorm)) -> {
                    score += if (isRemoverOrHelper && !qNorm.contains("remover")) 40 else 75
                }
            }

            // Package ID matching uses segment/boundary matching so "gmail" won't hit "janglegmail"
            when {
                pkg.isNotBlank() && pkg == qLower -> score += 200
                pkg.isNotBlank() && pkgSegments.any { it == qNorm } -> {
                    score += if (pkg.startsWith("com.google.") || pkg.startsWith("app.morphe.")) 70 else 45
                }
                pkg.isNotBlank() && qNorm.length >= 5 && pkg.contains(qLower) &&
                    containsWholeWord(pkg.replace('.', ' '), qNorm) -> score += 45
            }

            // Exact alias match means the listing literally IS that alternate name (e.g. "YT Music" == "YouTube Music")
            when {
                qNorm.isNotBlank() && aliasListNorm.any { it == qNorm } -> score += 155
                qNorm.isNotBlank() && aliasListNorm.any { it.startsWith("$qNorm ") || it.endsWith(" $qNorm") } -> score += 95
                aliases.isNotBlank() && tokenMatches(aliases, qNorm) -> score += 60
            }

            // Verified app ID / slug match (e.g. google-photos-revanced matches "Google Photos")
            when {
                qNorm.isNotBlank() && idNorm == qNorm -> score += 130
                qNorm.isNotBlank() && idNorm.contains(qNorm) -> score += 65
                id.contains(qLower) -> score += 35
            }
            if (tokenMatches(author, qNorm) || tokenMatches(dev, qNorm)) score += 25
            if (kw.isNotBlank() && (kw == qLower || kwNorm == qNorm || (qNorm.length >= 4 && tokenMatches(kwNorm, qNorm)))) score += 22
            if (tags.isNotBlank() && tokenMatches(tags, qNorm)) score += 20
            if (cat.isNotBlank() && tokenMatches(cat, qNorm)) score += 14
            if (patches.isNotBlank() && tokenMatches(patches, qNorm)) score += 12

            // Token-level match inside primary fields for multi-word queries like "youtube music" or "google photos"
            if (score == 0 && allTokensInPrimary) {
                score += 24 + tokens.count { tok -> tokenMatches(nameNorm, tok) || tokenMatches(aliases, tok) || tokenMatches(idNorm, tok) } * 16
            }

            // Boost core Morphe/ReVanced clients on exact ecosystem brand queries
            if (score > 0 && qNorm == "youtube" && (app.id == "youtube-revanced" || app.id == "yt-music-revanced")) {
                score += 45
            }

            if (score > 0) {
                primaryScored.add(app to score)
            } else {
                val allInDesc = tokens.isNotEmpty() && tokens.all { tok -> tokenMatches(desc, tok) }
                if ((qNorm.length >= 4 && tokenMatches(desc, qNorm)) || (tokens.size > 1 && allInDesc)) {
                    val descScore = if (tokenMatches(desc, qNorm)) 4 else 2
                    descScored.add(app to descScore)
                }
            }
        }

        val sortedPrimary = if (sort == SortOption.RELEVANCE || sort == SortOption.NEWEST) {
            primaryScored.sortedWith(
                compareByDescending<Pair<StoreApp, Int>> { it.second }
                    .thenByDescending { it.first.stars ?: -1 }
                    .thenByDescending { it.first.downloadCount ?: -1L }
                    .thenBy { it.first.name.lowercase(Locale.US) }
            ).map { it.first }
        } else {
            sortApps(primaryScored.map { it.first }, sort, isSearchActive = true)
        }

        val sortedDesc = descScored.sortedWith(
            compareByDescending<Pair<StoreApp, Int>> { it.second }
                .thenByDescending { it.first.stars ?: -1 }
                .thenByDescending { it.first.downloadCount ?: -1L }
                .thenBy { it.first.name.lowercase(Locale.US) }
        ).map { it.first }

        return SearchResults(
            query = rawQuery,
            primary = sortedPrimary,
            mentionedInDescription = sortedDesc,
        )
    }

    fun matchesPlatform(app: StoreApp, platform: StorePlatform): Boolean {
        val p = app.platform.trim().lowercase(Locale.US)
        return when (platform) {
            StorePlatform.ALL -> true
            StorePlatform.ANDROID -> p != "pc" && p != "windows" && p != "desktop" && p != "tv"
            StorePlatform.ANDROID_TV -> p == "tv" || "android tv" in p
            StorePlatform.WINDOWS -> p == "pc" || p == "windows" || p == "desktop"
        }
    }

    fun sortApps(apps: List<StoreApp>, sort: SortOption, isSearchActive: Boolean): List<StoreApp> = when (sort) {
        SortOption.RELEVANCE -> apps
        SortOption.NAME_ASC -> apps.sortedBy { it.name.lowercase(Locale.US) }
        SortOption.NAME_DESC -> apps.sortedByDescending { it.name.lowercase(Locale.US) }
        SortOption.MOST_STARRED -> apps.sortedWith(
            compareByDescending<StoreApp> { it.stars ?: -1 }
                .thenByDescending { it.downloadCount ?: -1L }
                .thenBy { it.name.lowercase(Locale.US) }
        )
        SortOption.MOST_DOWNLOADED -> apps.sortedWith(
            compareByDescending<StoreApp> { it.downloadCount ?: -1L }
                .thenByDescending { it.stars ?: -1 }
                .thenBy { it.name.lowercase(Locale.US) }
        )
        SortOption.NEWEST -> if (isSearchActive) apps else apps.reversed()
        SortOption.CATEGORY -> apps.sortedWith(
            compareBy({ canonicalCategory(it.category).lowercase(Locale.US) }, { it.name.lowercase(Locale.US) })
        )
        SortOption.SOURCE -> apps.sortedWith(
            compareBy({ it.primaryForge.label }, { it.name.lowercase(Locale.US) })
        )
        SortOption.INSTALLED_FIRST -> apps
    }

    /** Formats real star or download counts compactly (e.g. 1286658 -> "1.3M", 5646 -> "5.6k"). */
    fun formatCompactCount(count: Long): String = when {
        count >= 1_000_000L -> {
            val formatted = String.format(Locale.US, "%.1f", count / 1_000_000.0).removeSuffix(".0")
            "${formatted}M"
        }
        count >= 1_000L -> {
            val formatted = String.format(Locale.US, "%.1f", count / 1_000.0).removeSuffix(".0")
            "${formatted}k"
        }
        count > 0L -> count.toString()
        else -> ""
    }

    /** Orion Store's deterministic daily seed & Fisher-Yates shuffle. */
    fun dailySeed(): Int {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date()).toIntOrNull() ?: 20261230
    }

    fun <T> shuffle(list: List<T>, seed: Int): List<T> {
        var a = seed
        fun rng(): Double {
            a += 0x6D2B79F5
            var t = a
            t = (t xor (t ushr 15)) * (t or 1)
            t = t xor (t + (t xor (t ushr 7)) * (t or 61))
            return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
        }
        val r = list.toMutableList()
        for (i in r.size - 1 downTo 1) {
            val j = floor(rng() * (i + 1)).toInt()
            val tmp = r[i]
            r[i] = r[j]
            r[j] = tmp
        }
        return r
    }

    private fun epochToIsoDate(epochSec: Long): String {
        if (epochSec <= 0L) return ""
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochSec * 1000L))
    }

    /** Parses `release_notes.json` including Orion's `changes` string array format. */
    fun parseReleaseNotesJson(raw: String): JSONArray? = runCatching {
        val trimmed = raw.trim()
        when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("releases") ?: obj.optJSONArray("notes")
            }
            else -> null
        }
    }.getOrNull()
}
