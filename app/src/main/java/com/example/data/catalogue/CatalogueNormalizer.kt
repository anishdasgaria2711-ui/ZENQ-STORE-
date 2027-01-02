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

    fun normalizeCategory(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return "Tools & Utilities"
        val lower = clean.lowercase(Locale.US)
        return when {
            lower in setOf("internet", "browser", "browsers", "connectivity", "web") -> "Browsers"
            lower in setOf("privacy", "vpn", "adblock") -> "Privacy"
            lower in setOf("security", "security & privacy", "password", "encryption", "authenticator") -> "Security"
            lower in setOf("social", "fediverse", "reddit", "twitter") -> "Social"
            lower in setOf("communication", "messaging", "chat", "email", "phone & sms", "contacts") -> "Communication"
            lower in setOf("music", "audio", "podcast", "podcasts", "radio") -> "Music"
            lower in setOf("anime", "manga") -> "Anime"
            lower in setOf("reading", "news", "books", "ebook", "rss", "reader") -> "Reading"
            lower in setOf("entertainment", "streaming", "tv") -> "Entertainment"
            lower in setOf("multimedia", "media", "video", "media & entertainment") -> "Media"
            lower in setOf("finance", "money", "budget", "banking", "crypto") -> "Finance"
            lower in setOf("office", "productivity", "notes", "time", "writing", "calendar", "tasks") -> "Productivity"
            lower in setOf("education", "science & education", "science", "reference", "dictionary", "learning") -> "Education"
            lower in setOf("graphics", "photography", "camera", "gallery", "photo") -> "Photography"
            lower in setOf("theming", "customization", "launcher", "wallpaper", "icon pack", "personalization") -> "Customization"
            lower in setOf("navigation", "maps", "travel", "gps", "transit") -> "Navigation"
            lower in setOf("sports & health", "health", "fitness", "wellness") -> "Health"
            lower in setOf("lifestyle", "food", "weather", "shopping") -> "Lifestyle"
            lower in setOf("file", "files", "file manager", "file management", "storage", "backup") -> "File Management"
            lower in setOf("development", "developer", "coding", "git", "terminal") -> "Development"
            lower in setOf("system", "tools", "utility", "utilities", "tools & utilities", "automation") -> "Tools & Utilities"
            lower in setOf("games", "game", "emulator", "gaming") -> "Games"
            lower in setOf("patched", "revanced", "morphe") -> "Patched"
            lower in setOf("latest releases") -> "Latest Releases"
            lower in setOf("other", "misc", "miscellaneous") -> "Other"
            else -> clean.replaceFirstChar { it.titlecase(Locale.US) }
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
}
