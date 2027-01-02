package com.example.data.catalogue

import com.example.core.store.SafeUrlValidator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Validates, sanitizes, and scores catalogue entries before UI rendering.
 * Rejects placeholder/corrupt names ("Unknown", "Unknown App", "Untitled", "N/A"),
 * repository artifact filenames (.sha256, .asc, .json, .jar, .txt, .xml, .pom),
 * invalid package names, and direct-download listings missing a usable URL or resolver.
 */
object CatalogueNormalizer {

    private val PLACEHOLDER_NAMES = setOf(
        "unknown",
        "unknown app",
        "untitled",
        "n/a",
        "na",
        "none",
        "null",
        "app",
        "test",
        "apk",
    )

    private val ARTIFACT_SUFFIXES = listOf(
        ".sha256", ".sha512", ".sha1", ".md5", ".asc", ".sig", ".minisig",
        ".json", ".xml", ".pom", ".jar", ".aar", ".txt", ".yml", ".yaml",
        ".tar", ".gz", ".xz", ".exe", ".msi", ".dmg", ".appimage", ".deb", ".rpm",
    )

    private val DIRECT_RESOLVABLE_SOURCES = setOf(
        AppClassificationPolicy.SOURCE_FDROID,
        AppClassificationPolicy.SOURCE_IZZYONDROID,
        AppClassificationPolicy.SOURCE_GUARDIAN_PROJECT,
        AppClassificationPolicy.SOURCE_MICROG,
        AppClassificationPolicy.SOURCE_DIVESTOS,
    )

    fun isPlaceholderOrArtifactName(rawName: String): Boolean {
        val clean = rawName.trim()
        if (clean.length < 2) return true
        val lower = clean.lowercase(Locale.US)
        if (lower in PLACEHOLDER_NAMES) return true
        if (ARTIFACT_SUFFIXES.any { lower.endsWith(it) }) return true
        if (lower.startsWith("index-v") || lower.startsWith("repo.")) return true
        return false
    }

    fun validateAndNormalize(app: CatalogueApp): CatalogueApp? {
        if (isPlaceholderOrArtifactName(app.name)) return null

        val rawPkg = app.packageName.trim()
        val safePkg = if (rawPkg.isBlank()) "" else SafeUrlValidator.sanitizePackageName(rawPkg) ?: return null

        val safeWeb = SafeUrlValidator.sanitizeExternalUrl(app.webUrl).orEmpty()
        val safeDirect = SafeUrlValidator.sanitizeExternalUrl(app.directDownloadUrl).orEmpty()
        val safeIcon = SafeUrlValidator.sanitizeExternalUrl(app.iconUrl).orEmpty()
        val safeOrig = SafeUrlValidator.sanitizeExternalUrl(app.originalProjectUrl).orEmpty()
        val safeScreenshots = app.screenshots.mapNotNull { SafeUrlValidator.sanitizeExternalUrl(it) }.distinct()

        // Must have at least a valid web page or direct APK/resolver
        val hasPackageResolver = safePkg.isNotBlank() && app.sourceId in DIRECT_RESOLVABLE_SOURCES
        val hasBackingResolver = app.backingStoreApp != null && app.backingStoreApp.availableForges.isNotEmpty()
        if (app.supportsDirectDownload && !app.externalHandoffOnly) {
            if (safeDirect.isBlank() && !hasPackageResolver && !hasBackingResolver) {
                return null
            }
        } else if (safeWeb.isBlank()) {
            return null
        }

        val cleanSha = app.expectedSha256.trim().lowercase(Locale.US)
            .takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }.orEmpty()
        val cleanSigner = app.expectedSignerSha256.trim().lowercase(Locale.US)
            .takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }.orEmpty()

        val updatedLabel = app.lastUpdatedLabel.ifBlank {
            if (app.lastUpdatedMs > 0L) formatDateLabel(app.lastUpdatedMs) else ""
        }

        return app.copy(
            packageName = safePkg,
            name = app.name.trim(),
            summary = app.summary.trim().take(240),
            description = app.description.trim(),
            category = normalizeCategory(app.category),
            iconUrl = safeIcon,
            webUrl = safeWeb,
            directDownloadUrl = safeDirect,
            expectedSha256 = cleanSha,
            expectedSignerSha256 = cleanSigner,
            lastUpdatedLabel = updatedLabel,
            screenshots = safeScreenshots,
            originalProjectUrl = safeOrig,
        )
    }

    fun normalizeList(apps: List<CatalogueApp>): List<CatalogueApp> {
        val valid = apps.mapNotNull(::validateAndNormalize)
        return AppClassificationPolicy.deduplicate(valid)
    }

    fun metadataQualityScore(app: CatalogueApp): Int {
        var score = 0
        if (app.summary.length >= 16) score += 20
        if (app.description.length >= 40) score += 10
        if (app.iconUrl.isNotBlank()) score += 20
        if (app.versionName.isNotBlank()) score += 15
        if (app.expectedSha256.isNotBlank()) score += 15
        if (app.lastUpdatedMs > 0L) score += 10
        if (app.developer.isNotBlank()) score += 5
        if (app.canDownloadDirectly) score += 15
        if (app.screenshots.isNotEmpty()) score += 10
        if (app.sizeBytes > 0L) score += 5
        return score
    }

    fun isPlaceholderVersion(rawVersion: String): Boolean {
        val clean = rawVersion.trim().lowercase(Locale.US)
        if (clean.isBlank()) return true
        return clean in setOf("latest", "vlatest", "unknown", "n/a", "na", "none", "null", "tbd", "-")
    }

    /**
     * Parses single or multi-value category strings (comma, pipe, semicolon, or " & " separated)
     * into unique canonical category labels. Returns empty list if indeterminate.
     */
    fun normalizeCategories(raw: String, fallbackTags: List<String> = emptyList()): List<String> {
        val tokens = raw.split(Regex("[,;|/]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val normalized = linkedSetOf<String>()
        for (token in tokens) {
            val mapped = mapCategoryToken(token)
            if (mapped != null) normalized.add(mapped)
        }
        if (normalized.size < 3 && fallbackTags.isNotEmpty()) {
            for (tag in fallbackTags) {
                val mapped = mapCategoryToken(tag)
                if (mapped != null && mapped != "Other") {
                    normalized.add(mapped)
                    if (normalized.size >= 3) break
                }
            }
        }
        return normalized.toList()
    }

    fun normalizeCategory(raw: String, fallbackTags: List<String> = emptyList()): String {
        val multi = normalizeCategories(raw, fallbackTags)
        if (multi.isNotEmpty()) return multi.first()
        val clean = raw.trim()
        if (clean.isBlank()) return "Other"
        return "Other"
    }

    private fun mapCategoryToken(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        val lower = clean.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9&\\s\\-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            lower in setOf("internet", "browser", "browsers", "browsers & net", "connectivity", "web", "web browser") -> "Browsers"
            lower in setOf("privacy", "vpn", "adblock", "adblocker", "ad-blocker", "tracker blocker", "firewall", "dns") -> "Privacy"
            lower in setOf("security", "security & privacy", "password", "passwords", "encryption", "authenticator", "2fa", "totp", "passkey", "antivirus") -> "Security"
            lower in setOf("social", "fediverse", "mastodon", "lemmy", "reddit", "twitter", "bluesky", "social media") -> "Social"
            lower in setOf("communication", "messaging", "messenger", "chat", "email", "mail", "phone & sms", "sms", "contacts", "voip", "dialer") -> "Communication"
            lower in setOf("music", "audio", "podcast", "podcasts", "radio", "music player", "streaming music") -> "Music"
            lower in setOf("anime", "manga", "comics", "manhwa", "light novel", "manga & anime", "anime & manga", "manga and anime", "anime and manga") -> "Anime"
            lower in setOf("reading", "news", "books", "ebook", "ebooks", "rss", "reader", "rss reader", "feed reader") -> "Reading"
            lower in setOf("entertainment", "streaming", "tv", "android tv", "movies", "iptv") -> "Entertainment"
            lower in setOf("multimedia", "media", "video", "media & audio", "media & entertainment", "video player") -> "Media"
            lower in setOf("finance", "money", "budget", "banking", "crypto", "wallet", "expenses", "expense tracker", "currency") -> "Finance"
            lower in setOf("office", "productivity", "notes", "note-taking", "time", "writing", "calendar", "tasks", "todo", "to-do", "markdown", "scanner", "pdf") -> "Productivity"
            lower in setOf("education", "educational", "science & education", "science", "reference", "dictionary", "learning", "flashcards", "language", "study") -> "Education"
            lower in setOf("graphics", "photography", "camera", "gallery", "photo", "photos", "photo editor", "image editor") -> "Photography"
            lower in setOf("theming", "customization", "launcher", "launchers", "wallpaper", "wallpapers", "icon pack", "icons", "personalization", "widgets", "keyboard") -> "Customization"
            lower in setOf("navigation", "maps", "travel", "gps", "transit", "navigation & life", "offline maps") -> "Navigation"
            lower in setOf("sports & health", "health", "fitness", "fitness tracker", "health & fitness", "step counter", "workout tracker", "wellness", "sleep", "workout", "meditation", "medical") -> "Health"
            lower in setOf("lifestyle", "food", "weather", "shopping", "recipes", "home", "smart home") -> "Lifestyle"
            lower in setOf("file", "files", "file manager", "file management", "storage", "backup", "file transfer", "sync", "archive") -> "File Management"
            lower in setOf("development", "developer", "coding", "git", "terminal", "ide", "api", "debugging", "devtools") -> "Development"
            lower in setOf("system", "tools", "tool", "utility", "utilities", "tools & utilities", "automation", "calculator", "clipboard", "shizuku", "root") -> "Tools & Utilities"
            lower in setOf("games", "game", "emulator", "emulators", "gaming", "retro", "puzzle") -> "Games"
            lower in setOf("patched", "revanced", "morphe", "mod", "modded", "rvx") -> "Patched"
            lower in setOf("latest releases") -> "Latest Releases"
            lower in setOf("other", "misc", "miscellaneous", "uncategorized") -> "Other"
            else -> null
        }
    }

    fun formatDateLabel(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        return runCatching {
            val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            fmt.format(Date(epochMs))
        }.getOrDefault("")
    }

    fun formatReadableDate(rawIsoOrDate: String): String {
        val clean = rawIsoOrDate.trim()
        if (clean.isBlank()) return ""
        val isoPrefix = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(clean)
        if (isoPrefix != null) {
            return runCatching {
                val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val date = parser.parse(isoPrefix.value) ?: return clean
                SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(date)
            }.getOrDefault(clean.take(10))
        }
        return clean
    }
}
