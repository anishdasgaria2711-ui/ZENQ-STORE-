package com.example.data.catalogue

import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.HomeDiscoverySections
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import com.example.domain.StorePlatform
import com.example.domain.VersionUtils
import java.util.Locale

/**
 * Organizes normalized Store and Modded catalogue items into structured discovery shelves
 * using genuine, verified metadata signals (timestamps, stars, downloadCount, explicit featured flags,
 * and metadata richness) — never fabricating counts, ratings, or popularity.
 */
object TrendingDiscoveryEngine {

    /**
     * Builds all 15 Store homepage sections prioritized by actual user interest and verified signals:
     * 1. Trending Now
     * 2. Most Downloaded (only when download statistics actually exist)
     * 3. Popular Apps
     * 4. New & Rising
     * 5. Recently Updated
     * 6. Newly Added Apps
     * 7. Recommended Applications
     * 8. Productivity
     * 9. Entertainment
     * 10. Communication
     * 11. Photography
     * 12. Tools & Utilities
     * 13. Security & Privacy
     * 14. Customization
     * 15. Open Source Discoveries
     *
     * Ensures diverse applications across adjacent shelves instead of repeating the same apps.
     */
    fun buildHomeSections(
        apps: List<StoreApp>,
        config: StoreConfigData = StoreConfigData(),
        platform: StorePlatform = StorePlatform.ANDROID,
        dailySeed: Int = OrionCatalogProcessor.dailySeed(),
        previousFeaturedIds: Set<String> = emptySet(),
    ): HomeDiscoverySections {
        if (apps.isEmpty()) return HomeDiscoverySections()

        // Keep Store discovery strictly free of explicitly modified/patched builds (they live in the Modded tab)
        val nonModdedApps = apps.filter { AppClassificationPolicy.classifyStoreApp(it) != AppClassification.MODDED }
        val platformApps = nonModdedApps.filter { OrionCatalogProcessor.matchesPlatform(it, platform) }
        if (platformApps.isEmpty()) return HomeDiscoverySections()
        val byId = platformApps.associateBy { it.id }
        val usedAppIds = HashSet<String>()

        // 1. Featured Discoveries / Hero Carousel (daily rotated, category-diverse, avoids previous day's exact picks)
        val trendingNow = selectFeaturedDiscoveries(
            platformApps = platformApps,
            byId = byId,
            curatedSpotlightIds = config.curatedSpotlightIds,
            dailySeed = dailySeed,
            previousFeaturedIds = previousFeaturedIds,
            maxItems = 8,
        )
        usedAppIds.addAll(trendingNow.take(4).map { it.id })

        // 2. Most Downloaded: ONLY include when verified download count exists and > 0! Never invent counts.
        val withRealDownloads = platformApps.filter { (it.downloadCount ?: 0L) > 0L }
            .sortedWith(
                compareByDescending<StoreApp> { it.downloadCount ?: 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
        val mostDownloaded = if (withRealDownloads.size >= 3) withRealDownloads.take(12) else emptyList()

        // 3. Popular Apps: strictly verified signals (prefer verified downloads, then GitHub stars — never fabricate)
        val popularCandidates = platformApps
            .filter { it.id !in usedAppIds && ((it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L) }
            .sortedWith(
                compareByDescending<StoreApp> { (it.downloadCount ?: 0L) > 0L }
                    .thenByDescending { it.downloadCount ?: 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(12)
        val popularApps = popularCandidates.ifEmpty {
            platformApps.filter { (it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L }
                .sortedWith(
                    compareByDescending<StoreApp> { it.downloadCount ?: 0L }
                        .thenByDescending { it.stars ?: 0 }
                )
                .take(12)
        }
        usedAppIds.addAll(popularApps.take(4).map { it.id })

        // 4. New & Rising: genuinely recent discovery (addedAtMs or isNew) not already dominating Hero/Popular
        val newAndRising = platformApps
            .filter { (it.isNew || it.addedAtMs > 0L) && it.id !in usedAppIds }
            .sortedWith(
                compareByDescending<StoreApp> { maxOf(it.addedAtMs, it.lastUpdatedMs) }
                    .thenByDescending { (it.stars ?: 0) }
                    .thenByDescending { (it.downloadCount ?: 0L) }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(12)
        usedAppIds.addAll(newAndRising.take(3).map { it.id })

        // 5. Recently Updated: strictly genuine upstream lastUpdatedMs descending (never confuse with addedAtMs)
        val recentlyUpdated = platformApps
            .filter { it.lastUpdatedMs > 0L }
            .sortedWith(
                compareByDescending<StoreApp> { it.lastUpdatedMs }
                    .thenBy { it.id in usedAppIds }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(12)

        // 6. Newly Added Apps: distinct from Recently Updated, ordered by ZENQ discovery timestamp (addedAtMs)
        val recentUpdatedIds = recentlyUpdated.take(4).mapTo(HashSet()) { it.id }
        val newlyAdded = platformApps
            .filter { it.addedAtMs > 0L || it.isNew }
            .sortedWith(
                compareBy<StoreApp> { it.id in recentUpdatedIds && it.addedAtMs == 0L }
                    .thenByDescending { it.addedAtMs }
                    .thenByDescending { it.isNew }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(12)

        // 7. Recommended Applications: complete metadata, active maintenance, balanced with fresh picks
        val recommendedApps = platformApps
            .filter { it.id !in usedAppIds && it.description.isNotBlank() && (it.downloadUrl.isNotBlank() || it.availableForges.isNotEmpty()) }
            .sortedWith(
                compareByDescending<StoreApp> { it.screenshots.isNotEmpty() }
                    .thenByDescending { it.lastUpdatedMs > 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(12)

        // Category Shelves helper: mixes popular established apps with newly released apps in that category
        fun appsInCategories(vararg keywords: String): List<StoreApp> {
            val keys = keywords.map { it.lowercase(Locale.US) }
            val matches = platformApps.filter { app ->
                val cats = buildSet {
                    add(OrionCatalogProcessor.canonicalCategory(app.category).lowercase(Locale.US))
                    add(CatalogueNormalizer.normalizeCategory(app.category, app.tags).lowercase(Locale.US))
                    add(app.category.lowercase(Locale.US))
                }
                keys.any { k -> cats.any { c -> c.contains(k) } }
            }
            if (matches.isEmpty()) return emptyList()
            val topEstablished = matches.sortedWith(
                compareByDescending<StoreApp> { (it.downloadCount ?: 0L) > 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            val freshest = matches.filter { it.lastUpdatedMs > 0L || it.addedAtMs > 0L || it.isNew }
                .sortedByDescending { maxOf(it.lastUpdatedMs, it.addedAtMs) }
            // Distribute up to 3 genuinely recent releases into the category shelf alongside top picks
            return (topEstablished.take(5) + freshest.take(3) + topEstablished.drop(5))
                .distinctBy { it.id }
                .take(10)
        }

        val productivity = appsInCategories("productivity", "office", "notes", "calendar", "finance", "tasks")
        val entertainment = appsInCategories("entertainment", "media", "music", "video", "games", "audio", "anime")
        val communication = appsInCategories("communication", "social", "messaging", "chat", "email")
        val photography = appsInCategories("photography", "gallery", "photo", "camera", "graphics")
        val toolsAndUtilities = appsInCategories("utility", "tools", "system", "file", "backup")
        val securityAndPrivacy = appsInCategories("privacy", "security", "vpn", "password", "encryption")
        val customization = appsInCategories("customization", "theming", "launcher", "wallpaper", "personalization")

        val openSourceDiscoveries = platformApps.filter { app ->
            val isOssSource = app.sourceOrigin.contains("F-Droid", ignoreCase = true) ||
                app.sourceOrigin.contains("IzzyOnDroid", ignoreCase = true) ||
                app.tags.any { it.contains("open-source", ignoreCase = true) || it.contains("genuine", ignoreCase = true) } ||
                app.codebergRepo.isNotBlank() || app.gitlabRepo.isNotBlank()
            isOssSource && !app.isNonFree
        }.sortedWith(
            compareByDescending<StoreApp> { it.lastUpdatedMs }
                .thenByDescending { it.stars ?: 0 }
                .thenBy { it.name.lowercase(Locale.US) }
        ).take(10)

        // Full normalized category counts — never inserts fake entries into empty categories
        val counts = platformApps.groupingBy { CatalogueNormalizer.normalizeCategory(it.category, it.tags) }.eachCount()
        val orderedCats = listOf(
            "Media", "Music", "Anime", "Games", "Finance", "File Management",
            "Reading", "Health", "Browsers", "Privacy", "Security", "Social",
            "Communication", "Entertainment", "Productivity", "Education",
            "Photography", "Customization", "Navigation", "Lifestyle",
            "Development", "Tools & Utilities", "Other",
        ).mapNotNull { cat ->
            val count = counts[cat] ?: 0
            if (count > 0) cat to count else null
        }
        val resolvedBundles = config.recommendedBundles.mapNotNull { b ->
            val bundleApps = b.appIds.mapNotNull { byId[it] }
            if (bundleApps.size >= 2) b to bundleApps else null
        }
        val mostStarred = platformApps.filter { (it.stars ?: 0) > 0 }
            .sortedByDescending { it.stars }
            .take(12)
        val topIds = mostStarred.take(12).map { it.id }.toSet()
        val hiddenGems = platformApps
            .filter { it.id !in topIds && it.id !in usedAppIds && (it.stars ?: 0) in 10..499 && it.description.length >= 16 }
            .sortedWith(
                compareByDescending<StoreApp> { it.lastUpdatedMs }
                    .thenByDescending { it.stars ?: 0 }
            )
            .take(10)
            .ifEmpty {
                mostStarred.asReversed().filter { it.id !in topIds }.take(10)
            }
        val groupedByCat = platformApps.groupBy { CatalogueNormalizer.normalizeCategory(it.category, it.tags) }
        val topByCategory = orderedCats.mapNotNull { (cat, _) ->
            val list = groupedByCat[cat].orEmpty()
            if (list.size < 3) null
            else cat to list.sortedWith(
                compareByDescending<StoreApp> { (it.downloadCount ?: 0L) > 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
            ).take(10)
        }.take(10)

        return HomeDiscoverySections(
            trendingNow = trendingNow,
            mostDownloaded = mostDownloaded,
            popularApps = popularApps,
            newAndRising = newAndRising,
            recentlyUpdated = recentlyUpdated,
            newlyAdded = newlyAdded,
            recommendedApps = recommendedApps,
            productivity = productivity,
            entertainment = entertainment,
            communication = communication,
            photography = photography,
            toolsAndUtilities = toolsAndUtilities,
            securityAndPrivacy = securityAndPrivacy,
            customization = customization,
            openSourceDiscoveries = openSourceDiscoveries,
            spotlight = trendingNow,
            categoryCounts = orderedCats,
            mostStarred = mostStarred,
            resolvedBundles = resolvedBundles,
            newArrivals = newlyAdded.ifEmpty { recentlyUpdated },
            hiddenGems = hiddenGems,
            topByCategory = topByCategory,
        )
    }

    private fun selectFeaturedDiscoveries(
        platformApps: List<StoreApp>,
        byId: Map<String, StoreApp>,
        curatedSpotlightIds: List<String>,
        dailySeed: Int,
        previousFeaturedIds: Set<String>,
        maxItems: Int,
    ): List<StoreApp> {
        val curated = curatedSpotlightIds.mapNotNull { byId[it] }
        val highQualityPool = platformApps.filter {
            it.name.isNotBlank() &&
                !CatalogueNormalizer.isPlaceholderOrArtifactName(it.name) &&
                it.description.length >= 16 &&
                (it.iconUrl.isNotBlank() || it.screenshots.isNotEmpty())
        }.ifEmpty { platformApps }

        val rankedPool = (curated +
            highQualityPool.filter { it.featured } +
            highQualityPool.sortedWith(
                compareByDescending<StoreApp> { it.lastUpdatedMs > 0L }
                    .thenByDescending { (it.stars ?: 0).toLong() + ((it.downloadCount ?: 0L).coerceAtMost(500_000L) / 100L) }
                    .thenByDescending { it.screenshots.isNotEmpty() }
            ).take(48)
        ).distinctBy { it.id }

        if (rankedPool.isEmpty()) return emptyList()

        val fresh = rankedPool.filterNot { it.id in previousFeaturedIds }
        val seenPreviously = rankedPool.filter { it.id in previousFeaturedIds }
        val orderedPool = OrionCatalogProcessor.shuffle(fresh, dailySeed) +
            OrionCatalogProcessor.shuffle(seenPreviously, dailySeed xor 0x5A3C9)

        val picked = mutableListOf<StoreApp>()
        val categoryCounts = mutableMapOf<String, Int>()
        // Pass 1: strict 1-per-category diversity
        for (app in orderedPool) {
            if (picked.size >= maxItems) break
            val cat = CatalogueNormalizer.normalizeCategory(app.category, app.tags)
            if ((categoryCounts[cat] ?: 0) == 0) {
                picked.add(app)
                categoryCounts[cat] = 1
            }
        }
        // Pass 2: fill remaining slots without exceeding 2 per category if possible
        if (picked.size < maxItems) {
            val pickedIds = picked.mapTo(HashSet()) { it.id }
            for (app in orderedPool) {
                if (picked.size >= maxItems) break
                if (app.id in pickedIds) continue
                val cat = CatalogueNormalizer.normalizeCategory(app.category, app.tags)
                if ((categoryCounts[cat] ?: 0) < 2) {
                    picked.add(app)
                    pickedIds.add(app.id)
                    categoryCounts[cat] = (categoryCounts[cat] ?: 0) + 1
                }
            }
        }
        // Pass 3: fill any remaining slots if the catalogue has very few categories
        if (picked.size < maxItems) {
            val pickedIds = picked.mapTo(HashSet()) { it.id }
            for (app in orderedPool) {
                if (picked.size >= maxItems) break
                if (app.id !in pickedIds) {
                    picked.add(app)
                    pickedIds.add(app.id)
                }
            }
        }
        return picked
    }

    fun buildModdedSections(apps: List<CatalogueApp>): MarketplaceDiscoverySections {
        if (apps.isEmpty()) return MarketplaceDiscoverySections()

        // 1. Latest Mods: strictly upstream release timestamp desc, ignore placeholder versions, then semver desc
        val latestMods = apps.sortedWith { a, b ->
            val aValidTs = a.lastUpdatedMs > 0L
            val bValidTs = b.lastUpdatedMs > 0L
            val hasTsCmp = bValidTs.compareTo(aValidTs)
            if (hasTsCmp != 0) hasTsCmp
            else {
                val tsCmp = b.lastUpdatedMs.compareTo(a.lastUpdatedMs)
                if (tsCmp != 0) tsCmp
                else {
                    val aPlaceholder = CatalogueNormalizer.isPlaceholderVersion(a.versionName)
                    val bPlaceholder = CatalogueNormalizer.isPlaceholderVersion(b.versionName)
                    val verValidCmp = aPlaceholder.compareTo(bPlaceholder)
                    if (verValidCmp != 0) verValidCmp
                    else {
                        val verCmp = VersionUtils.compareVersions(b.versionName, a.versionName)
                        if (verCmp != 0) verCmp
                        else {
                            val vcCmp = b.versionCode.compareTo(a.versionCode)
                            if (vcCmp != 0) vcCmp
                            else {
                                val addedCmp = b.addedAtMs.compareTo(a.addedAtMs)
                                if (addedCmp != 0) addedCmp
                                else a.name.lowercase(Locale.US).compareTo(b.name.lowercase(Locale.US))
                            }
                        }
                    }
                }
            }
        }.take(12)

        // 2. Recently Released: Explicit timestamp > 0 only, newest first
        val recentlyReleased = apps
            .filter { it.lastUpdatedMs > 0L }
            .sortedByDescending { it.lastUpdatedMs }
            .take(10)

        // 3. Recently Updated: Newest updates or flagged new
        val recentlyUpdated = apps
            .filter { it.lastUpdatedMs > 0L || it.backingStoreApp?.isNew == true }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { it.backingStoreApp?.isNew == true }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        // 4. New Patch Releases: Patches present and recent valid version
        val newPatchReleases = apps
            .filter { it.patches.isNotEmpty() }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { it.versionCode }
            )
            .take(10)

        // 5. ReVanced Builds
        val revancedPicks = apps
            .filter { it.sourceName.contains("ReVanced", ignoreCase = true) || it.patches.any { p -> "revanced" in p.lowercase(Locale.US) } }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { it.stars ?: 0 }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        // 6. Morphe Builds
        val morphePicks = apps
            .filter { it.sourceName.contains("Morphe", ignoreCase = true) || it.patches.any { p -> "morphe" in p.lowercase(Locale.US) } }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { it.stars ?: 0 }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        // 7. Patched Applications
        val patchedApps = apps
            .filter { it.patches.isNotEmpty() }
            .sortedByDescending { it.patches.size }
            .take(10)

        // 8. Community Releases
        val communityReleases = apps
            .filter { it.developer.isNotBlank() || it.originalProjectUrl.isNotBlank() }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
            )
            .take(10)

        // 9. Popular Mods: ONLY when trustworthy popularity evidence exists!
        val popularMods = apps
            .filter { (it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L }
            .sortedWith(
                compareByDescending<CatalogueApp> { (it.downloadCount ?: 0L) > 0L }
                    .thenByDescending { it.downloadCount ?: 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.patches.size }
            )
            .take(10)

        return MarketplaceDiscoverySections(
            latestMods = latestMods,
            recentlyReleased = recentlyReleased,
            recentlyUpdated = recentlyUpdated,
            newPatchReleases = newPatchReleases,
            revancedPicks = revancedPicks,
            morphePicks = morphePicks,
            patchedApps = patchedApps,
            communityReleases = communityReleases,
            popularMods = popularMods,
            featured = latestMods,
            popularOrTrending = if (popularMods.isNotEmpty()) popularMods else latestMods,
            newlyAdded = recentlyReleased,
            categoryPicks = emptyList(),
        )
    }

    /**
     * Builds structured Genuine repository discovery sections.
     */
    fun buildGenuineSections(apps: List<CatalogueApp>): MarketplaceDiscoverySections {
        if (apps.isEmpty()) return MarketplaceDiscoverySections()

        val featured = apps
            .filter { it.canDownloadDirectly && (it.isFeatured || CatalogueNormalizer.metadataQualityScore(it) >= 75) }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.isFeatured }
                    .thenByDescending { CatalogueNormalizer.metadataQualityScore(it) }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        val popularOrTrending = apps
            .filter { it.canDownloadDirectly && ((it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L) }
            .sortedWith(
                compareByDescending<CatalogueApp> { (it.downloadCount ?: 0L) > 0L }
                    .thenByDescending { it.downloadCount ?: 0L }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
            )
            .take(12)

        val recentlyUpdated = apps
            .filter { it.lastUpdatedMs > 0L }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { CatalogueNormalizer.metadataQualityScore(it) }
            )
            .take(10)

        val newlyAdded = apps
            .filter { it.addedAtMs > 0L }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.addedAtMs }
                    .thenByDescending { CatalogueNormalizer.metadataQualityScore(it) }
            )
            .take(10)

        val categoryPicks = apps
            .filter { it.canDownloadDirectly && it.category.isNotBlank() && it.category != "Latest Releases" }
            .groupBy { CatalogueNormalizer.normalizeCategory(it.category) }
            .entries
            .filter { it.value.size >= 3 }
            .sortedByDescending { it.value.size }
            .take(6)
            .map { (cat, list) ->
                cat to list.sortedWith(
                    compareByDescending<CatalogueApp> { CatalogueNormalizer.metadataQualityScore(it) }
                        .thenByDescending { it.lastUpdatedMs }
                ).take(8)
            }

        return MarketplaceDiscoverySections(
            latestMods = emptyList(),
            recentlyReleased = recentlyUpdated,
            recentlyUpdated = recentlyUpdated,
            newPatchReleases = emptyList(),
            revancedPicks = emptyList(),
            morphePicks = emptyList(),
            patchedApps = emptyList(),
            communityReleases = emptyList(),
            popularMods = popularOrTrending,
            featured = featured,
            popularOrTrending = popularOrTrending,
            newlyAdded = newlyAdded,
            categoryPicks = categoryPicks,
        )
    }

    /**
     * Computes a transparent, source-backed popularity or discovery label.
     * Clearly distinguishes verified downloads from GitHub stars — never fabricates metrics.
     */
    fun getPopularityLabel(app: StoreApp): String? {
        val downloads = app.downloadCount ?: 0L
        val stars = app.stars ?: 0
        return when {
            downloads > 0L -> "${OrionCatalogProcessor.formatCompactCount(downloads)} downloads"
            stars > 0 -> "${OrionCatalogProcessor.formatCompactCount(stars.toLong())} GitHub stars"
            app.sourceOrigin.contains("F-Droid", ignoreCase = true) && app.featured -> "Featured on F-Droid"
            app.sourceOrigin.contains("IzzyOnDroid", ignoreCase = true) && app.featured -> "Featured on IzzyOnDroid"
            app.featured -> "Featured"
            app.addedAtMs > 0L -> "Newly added"
            app.lastUpdatedMs > 0L -> "Recently updated"
            else -> null
        }
    }

    /**
     * Computes a transparent, source-backed popularity or discovery label for a [CatalogueApp].
     */
    fun getPopularityLabel(app: CatalogueApp): String? {
        val downloads = app.downloadCount ?: 0L
        val stars = app.stars ?: 0
        return when {
            downloads > 0L -> "${OrionCatalogProcessor.formatCompactCount(downloads)} downloads"
            stars > 0 -> "${OrionCatalogProcessor.formatCompactCount(stars.toLong())} GitHub stars"
            app.sourceName.contains("F-Droid", ignoreCase = true) && app.isFeatured -> "Featured on F-Droid"
            app.sourceName.contains("IzzyOnDroid", ignoreCase = true) && app.isFeatured -> "Featured on IzzyOnDroid"
            app.isFeatured -> "Featured"
            app.addedAtMs > 0L -> "Newly added"
            app.lastUpdatedMs > 0L -> "Recently updated"
            else -> null
        }
    }
}
