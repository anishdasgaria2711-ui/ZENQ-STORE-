package com.example.data.catalogue

import androidx.compose.runtime.Immutable
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceStatus
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.core.store.UnifiedListing
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class AppClassification(val label: String, val badgeLabel: String) {
    GENUINE("Genuine Apps", "GENUINE"),
    MODDED("Modded Apps", "MODDED"),
    UNKNOWN("Community Hub", "COMMUNITY"),
}

@Immutable
data class CatalogueApp(
    val stableId: String,
    val packageName: String,
    val name: String,
    val summary: String,
    val description: String = "",
    val versionName: String = "",
    val versionCode: Long = 0L,
    val iconUrl: String = "",
    val developer: String = "",
    val category: String = "",
    val sourceId: String,
    val sourceName: String,
    val classification: AppClassification,
    val lastUpdatedLabel: String = "",
    val compatibilityNote: String = "",
    val changelog: String = "",
    val license: String = "",
    val webUrl: String = "",
    val directDownloadUrl: String = "",
    val fileFormat: String = "",
    val expectedSha256: String = "",
    val supportsDirectDownload: Boolean = false,
    val externalHandoffOnly: Boolean = false,
    val capabilityNote: String = "",
    val isFeatured: Boolean = false,
    val stars: Int? = null,
    val patches: List<String> = emptyList(),
    val backingStoreApp: StoreApp? = null,
) {
    val canDownloadDirectly: Boolean
        get() = supportsDirectDownload && !externalHandoffOnly

    fun toUnifiedListing(): UnifiedListing = UnifiedListing(
        stableId = stableId,
        storeId = StoreId.APP_MARKETPLACE,
        sourceId = sourceId,
        sourceName = sourceName,
        name = name,
        description = summary.ifBlank { description },
        packageName = packageName,
        developer = developer,
        version = versionName,
        iconUrl = iconUrl,
        category = category,
        webUrl = webUrl,
        directDownloadUrl = directDownloadUrl,
        supportsDirectDownload = supportsDirectDownload,
        externalHandoffOnly = externalHandoffOnly,
        capabilityNote = capabilityNote.ifBlank {
            when {
                externalHandoffOnly -> "Metadata only • opens $sourceName"
                supportsDirectDownload -> "Direct APK via $sourceName"
                else -> ""
            }
        },
        communityApp = backingStoreApp,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("stableId", stableId)
        put("packageName", packageName)
        put("name", name)
        put("summary", summary)
        put("description", description)
        put("versionName", versionName)
        put("versionCode", versionCode)
        put("iconUrl", iconUrl)
        put("developer", developer)
        put("category", category)
        put("sourceId", sourceId)
        put("sourceName", sourceName)
        put("classification", classification.name)
        put("lastUpdatedLabel", lastUpdatedLabel)
        put("compatibilityNote", compatibilityNote)
        put("changelog", changelog)
        put("license", license)
        put("webUrl", webUrl)
        put("directDownloadUrl", directDownloadUrl)
        put("fileFormat", fileFormat)
        put("expectedSha256", expectedSha256)
        put("supportsDirectDownload", supportsDirectDownload)
        put("externalHandoffOnly", externalHandoffOnly)
        put("capabilityNote", capabilityNote)
        put("isFeatured", isFeatured)
        if (stars != null) put("stars", stars)
        put("patches", JSONArray(patches))
    }

    companion object {
        fun fromJson(obj: JSONObject): CatalogueApp? {
            val stableId = obj.optString("stableId").trim()
            val name = obj.optString("name").trim()
            val sourceId = obj.optString("sourceId").trim()
            val sourceName = obj.optString("sourceName").trim()
            if (stableId.isBlank() || name.isBlank() || sourceId.isBlank()) return null
            val patchesArr = obj.optJSONArray("patches")
            val patches = buildList {
                if (patchesArr != null) {
                    for (i in 0 until patchesArr.length()) {
                        val p = patchesArr.optString(i).trim()
                        if (p.isNotBlank()) add(p)
                    }
                }
            }
            val classification = runCatching {
                AppClassification.valueOf(obj.optString("classification"))
            }.getOrDefault(AppClassification.UNKNOWN)
            return CatalogueApp(
                stableId = stableId,
                packageName = obj.optString("packageName").trim(),
                name = name,
                summary = obj.optString("summary").trim(),
                description = obj.optString("description").trim(),
                versionName = obj.optString("versionName").trim(),
                versionCode = obj.optLong("versionCode", 0L),
                iconUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("iconUrl")).orEmpty(),
                developer = obj.optString("developer").trim(),
                category = obj.optString("category").trim(),
                sourceId = sourceId,
                sourceName = sourceName.ifBlank { sourceId },
                classification = classification,
                lastUpdatedLabel = obj.optString("lastUpdatedLabel").trim(),
                compatibilityNote = obj.optString("compatibilityNote").trim(),
                changelog = obj.optString("changelog").trim(),
                license = obj.optString("license").trim(),
                webUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("webUrl")).orEmpty(),
                directDownloadUrl = SafeUrlValidator.sanitizeExternalUrl(obj.optString("directDownloadUrl")).orEmpty(),
                fileFormat = obj.optString("fileFormat").trim(),
                expectedSha256 = obj.optString("expectedSha256").trim(),
                supportsDirectDownload = obj.optBoolean("supportsDirectDownload", false),
                externalHandoffOnly = obj.optBoolean("externalHandoffOnly", false),
                capabilityNote = obj.optString("capabilityNote").trim(),
                isFeatured = obj.optBoolean("isFeatured", false),
                stars = if (obj.has("stars")) obj.optInt("stars") else null,
                patches = patches,
            )
        }
    }
}

@Immutable
data class SourceCatalogueStatus(
    val sourceId: String,
    val sourceName: String,
    val classification: AppClassification,
    val status: SourceStatus,
    val itemCount: Int = 0,
    val errorMessage: String? = null,
    val lastUpdatedMs: Long = 0L,
    val isFromCache: Boolean = false,
    val supportsDirectDownload: Boolean = false,
    val externalFallbackUrl: String = "",
    val capabilitySummary: String = "",
)

@Immutable
data class MarketplaceCatalogueState(
    val classification: AppClassification,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val apps: List<CatalogueApp> = emptyList(),
    val sources: List<SourceCatalogueStatus> = emptyList(),
    val query: String = "",
    val selectedSourceId: String? = null,
    val selectedCategory: String = "All",
    val errorMessage: String? = null,
    val isOffline: Boolean = false,
    val isRateLimited: Boolean = false,
    val lastRefreshedMs: Long = 0L,
    val canLoadMore: Boolean = false,
) {
    val availableCategories: List<String>
        get() = listOf("All") + apps
            .mapNotNull { it.category.trim().takeIf { c -> c.isNotBlank() } }
            .distinctBy { it.lowercase(Locale.US) }
            .sorted()

    val filteredApps: List<CatalogueApp>
        get() = apps.filter { app ->
            val srcMatch = selectedSourceId == null || app.sourceId == selectedSourceId
            val catMatch = selectedCategory == "All" || app.category.equals(selectedCategory, ignoreCase = true)
            srcMatch && catMatch
        }
}

data class ResolvedPackageVersion(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val directApkUrl: String,
    val fileFormat: String = "APK",
    val sha256: String = "",
)

object AppClassificationPolicy {

    const val SOURCE_FDROID = "genuine_fdroid"
    const val SOURCE_IZZYONDROID = "genuine_izzyondroid"
    const val SOURCE_APKMIRROR_RSS = "genuine_apkmirror_rss"
    const val SOURCE_REVANCED_MORPHE = StoreSourceIds.REVANCED_MORPHE
    const val SOURCE_APKPURE_UNAVAILABLE = StoreSourceIds.APKPURE
    const val SOURCE_UPTODOWN_UNAVAILABLE = StoreSourceIds.UPTODOWN

    private val MODDED_EXPLICIT_TAGS = setOf(
        "revanced", "morphe", "mod", "modded", "patched", "microg-patched", "revanced-extended", "rvx",
    )

    fun classifyStoreApp(app: StoreApp): AppClassification {
        val hasPatches = app.patches.any { it.isNotBlank() }
        val hasModdedTag = app.tags.any { tag ->
            val norm = tag.trim().lowercase(Locale.US)
            norm in MODDED_EXPLICIT_TAGS
        }
        val inRevancedOrMorphe =
            OrionCatalogProcessor.matchesCollection(app, StoreCollectionFilter.REVANCED) ||
                OrionCatalogProcessor.matchesCollection(app, StoreCollectionFilter.MORPHE)

        if (hasPatches || hasModdedTag || inRevancedOrMorphe) {
            return AppClassification.MODDED
        }
        return AppClassification.UNKNOWN
    }

    fun toModdedCatalogueApp(app: StoreApp): CatalogueApp? {
        if (classifyStoreApp(app) != AppClassification.MODDED) return null
        val isMorphe = OrionCatalogProcessor.matchesCollection(app, StoreCollectionFilter.MORPHE) ||
            app.tags.any { it.equals("morphe", ignoreCase = true) }
        val isRevanced = OrionCatalogProcessor.matchesCollection(app, StoreCollectionFilter.REVANCED) ||
            app.tags.any { it.equals("revanced", ignoreCase = true) || it.equals("rvx", ignoreCase = true) }
        val sourceLabel = when {
            isMorphe -> "Morphe • ${app.sourceOrigin.ifBlank { "Orion-Data" }}"
            isRevanced -> "ReVanced • ${app.sourceOrigin.ifBlank { "Orion-Data" }}"
            else -> "Patched • ${app.sourceOrigin.ifBlank { "Orion-Data" }}"
        }
        val webUrl = app.repoUrl.ifBlank {
            when {
                app.githubRepo.isNotBlank() -> "https://github.com/${app.githubRepo}"
                app.codebergRepo.isNotBlank() -> "https://codeberg.org/${app.codebergRepo}"
                app.gitlabRepo.isNotBlank() -> "https://${app.gitlabDomain.ifBlank { "gitlab.com" }}/${app.gitlabRepo}"
                else -> app.officialSite
            }
        }
        val canDirectDownload = app.availableForges.any {
            it == com.example.domain.ForgeType.GITHUB ||
                it == com.example.domain.ForgeType.GITLAB ||
                it == com.example.domain.ForgeType.CODEBERG ||
                it == com.example.domain.ForgeType.DIRECT
        }
        val compatParts = buildList {
            if (app.platform.isNotBlank()) add(app.platform)
            if (app.requiresMicroG) add("Requires MicroG / GmsCore")
        }
        return CatalogueApp(
            stableId = "modded:${SOURCE_REVANCED_MORPHE}:${app.id}",
            packageName = app.packageName,
            name = app.name,
            summary = app.description,
            description = app.description,
            versionName = app.latestVersion,
            iconUrl = app.iconUrl,
            developer = app.developer.ifBlank { app.author },
            category = app.category.ifBlank { "Patched" },
            sourceId = SOURCE_REVANCED_MORPHE,
            sourceName = sourceLabel,
            classification = AppClassification.MODDED,
            compatibilityNote = compatParts.joinToString(" • "),
            license = app.license,
            webUrl = webUrl,
            directDownloadUrl = app.downloadUrl,
            fileFormat = if (canDirectDownload) "APK" else "",
            supportsDirectDownload = canDirectDownload,
            externalHandoffOnly = !canDirectDownload,
            capabilityNote = if (canDirectDownload) "Direct release APK via ${app.primaryForge.label}" else "External repository link",
            isFeatured = app.featured,
            stars = app.stars,
            patches = app.patches,
            backingStoreApp = app,
        )
    }

    fun deduplicate(items: List<CatalogueApp>): List<CatalogueApp> {
        val seen = LinkedHashSet<String>()
        val seenIds = HashSet<String>()
        val result = ArrayList<CatalogueApp>(items.size)
        for (item in items) {
            val pkg = item.packageName.trim().lowercase(Locale.US)
            val normId = item.stableId.lowercase(Locale.US)
            val key = when {
                pkg.isNotBlank() && item.sourceId != SOURCE_APKMIRROR_RSS ->
                    "${item.classification.name}|${item.sourceId}|pkg:$pkg"
                else -> "${item.classification.name}|${item.sourceId}|id:$normId"
            }
            if (seen.add(key) && seenIds.add(normId)) {
                result.add(item)
            }
        }
        return result
    }
}
