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
            .sortedByDescending { it.downloadCount }
        val mostDownloaded = if (withRealDownloads.size >= 3) withRealDownloads.take(10) else emptyList()

        // 3. Popular Apps (High stars, community recognition, verified metrics)
        val popularCandidates = platformApps
            .filter { it.id !in usedAppIds && ((it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L) }
            .sortedByDescending { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
            .take(10)
        val popularApps = popularCandidates.ifEmpty {
            platformApps.filter { (it.stars ?: 0) > 0 }.sortedByDescending { it.stars }.take(10)
        }
        usedAppIds.addAll(popularApps.take(4).map { it.id })

        // 4. New & Rising (Recent discovery with high activity or fresh releases)
        val newAndRising = platformApps
            .filter { (it.isNew || it.addedAtMs > 0L) && it.id !in usedAppIds }
            .sortedWith(
                compareByDescending<StoreApp> { (it.stars ?: 0).toLong() * 5L + (it.downloadCount ?: 0L) }
                    .thenByDescending { it.addedAtMs }
                    .thenByDescending { it.lastUpdatedMs }
            )
            .take(10)
        usedAppIds.addAll(newAndRising.take(3).map { it.id })

        // 5. Recently Updated (Sorted strictly by newest lastUpdatedMs)
        val recentlyUpdated = platformApps
            .filter { it.lastUpdatedMs > 0L }
            .sortedByDescending { it.lastUpdatedMs }
            .take(10)

        // 6. Newly Added Apps (Sorted by addedAtMs descending or isNew)
        val newlyAdded = platformApps
            .filter { it.addedAtMs > 0L || it.isNew }
            .sortedWith(
                compareByDescending<StoreApp> { it.addedAtMs }
                    .thenByDescending { it.isNew }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        // 7. Recommended Applications (Intelligent recommendation: well-maintained, complete metadata, avoiding repeats)
        val recommendedApps = platformApps
            .filter { it.id !in usedAppIds && it.description.isNotBlank() && it.downloadUrl.isNotBlank() }
            .sortedWith(
                compareByDescending<StoreApp> { it.screenshots.isNotEmpty() }
                    .thenByDescending { it.stars ?: 0 }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        // Category Shelves helper (case-insensitive mapping to standard categories)
        fun appsInCategories(vararg keywords: String): List<StoreApp> {
            val keys = keywords.map { it.lowercase(Locale.US) }
            return platformApps.filter { app ->
                val cat = OrionCatalogProcessor.canonicalCategory(app.category).lowercase(Locale.US)
                val rawCat = app.category.lowercase(Locale.US)
                keys.any { cat.contains(it) || rawCat.contains(it) }
            }.sortedWith(
                compareByDescending<StoreApp> { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenBy { it.name.lowercase(Locale.US) }
            ).take(10)
        }

        // 8. Productivity
        val productivity = appsInCategories("productivity", "office", "notes", "calendar", "finance", "tasks")

        // 9. Entertainment
        val entertainment = appsInCategories("entertainment", "media", "music", "video", "games", "audio", "anime")

        // 10. Communication
        val communication = appsInCategories("communication", "social", "messaging", "chat", "email")

        // 11. Photography
        val photography = appsInCategories("photography", "gallery", "photo", "camera", "graphics")

        // 12. Tools & Utilities
        val toolsAndUtilities = appsInCategories("utility", "tools", "system", "file", "backup")

        // 13. Security & Privacy
        val securityAndPrivacy = appsInCategories("privacy", "security", "vpn", "password", "encryption")

        // 14. Customization
        val customization = appsInCategories("customization", "theming", "launcher", "wallpaper", "personalization")

        // 15. Open Source Discoveries (Explicitly open-source repository sources or tags)
        val openSourceDiscoveries = platformApps.filter { app ->
            val isOssSource = app.sourceOrigin.contains("F-Droid", ignoreCase = true) ||
                app.sourceOrigin.contains("IzzyOnDroid", ignoreCase = true) ||
                app.tags.any { it.contains("open-source", ignoreCase = true) || it.contains("genuine", ignoreCase = true) } ||
                app.codebergRepo.isNotBlank() || app.gitlabRepo.isNotBlank()
            isOssSource && !app.isNonFree
        }.sortedWith(
            compareByDescending<StoreApp> { it.stars ?: 0 }
                .thenByDescending { it.lastUpdatedMs }
                .thenBy { it.name.lowercase(Locale.US) }
        ).take(10)

        // Backward compatibility mappings
        val counts = platformApps.groupingBy { OrionCatalogProcessor.canonicalCategory(it.category) }.eachCount()
        val orderedCats = listOf(
            "Media", "Music", "Utility", "Productivity", "Privacy",
            "Customization", "Browsers", "Social", "Reading", "Development",
            "Games", "Anime", "Education", "Health",
        ).mapNotNull { cat ->
            val count = counts[cat] ?: 0
            if (count > 0) cat to count else null
        }
        val resolvedBundles = config.recommendedBundles.mapNotNull { b ->
            val bundleApps = b.appIds.mapNotNull { byId[it] }
            if (bundleApps.size >= 2) b to bundleApps else null
        }
        val mostStarred = platformApps.filter { (it.stars ?: 0) > 0 }.sortedByDescending { it.stars }.take(10)
        val topIds = mostStarred.take(12).map { it.id }.toSet()
        val hiddenGems = mostStarred.asReversed().filter { it.id !in topIds }.take(10)
        val groupedByCat = platformApps.groupBy { OrionCatalogProcessor.canonicalCategory(it.category) }
        val topByCategory = orderedCats.mapNotNull { (cat, _) ->
            val list = groupedByCat[cat].orEmpty()
            if (list.size < 4) null
            else cat to list.sortedByDescending { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }.take(10)
        }.take(8)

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
            newArrivals = newlyAdded.ifEmpty { platformApps.take(10) },
            hiddenGems = hiddenGems,
            topByCategory = topByCategory,
        )
    }

    /**
     * Builds all 9 Modded marketplace sections prioritizing newest releases:
     * 1. Latest Mods (strictly sorted newest releases first!)
     * 2. Recently Released
     * 3. Recently Updated
     * 4. New Patch Releases
     * 5. ReVanced
     * 6. Morphe
     * 7. Patched Applications
     * 8. Community Releases
     * 9. Popular Mods (ONLY when actual popularity evidence exists)
     */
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
            it.description.length >= 16 && (it.iconUrl.isNotBlank() || it.screenshots.isNotEmpty())
        }.ifEmpty { platformApps }

        val rankedPool = (curated +
            highQualityPool.filter { it.featured } +
            highQualityPool.sortedWith(
                compareByDescending<StoreApp> { it.lastUpdatedMs > 0L }
                    .thenByDescending { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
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
            val cat = OrionCatalogProcessor.canonicalCategory(app.category)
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
                val cat = OrionCatalogProcessor.canonicalCategory(app.category)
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

        // 1. Latest Mods: strictly upstream release timestamp desc, then semantic version desc, then versionCode desc
        val latestMods = apps.sortedWith { a, b ->
            val tsCmp = b.lastUpdatedMs.compareTo(a.lastUpdatedMs)
            if (tsCmp != 0) tsCmp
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
        }.take(12)

        // 2. Recently Released: Explicit timestamp > 0, newest first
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

        // 4. New Patch Releases: Patches present and recent version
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
                compareByDescending<CatalogueApp> { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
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
            .filter { it.canDownloadDirectly && ((it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L || it.lastUpdatedMs > 0L) }
            .sortedWith(
                compareByDescending<CatalogueApp> { (it.stars ?: 0).toLong() * 5L + (it.downloadCount ?: 0L) }
                    .thenByDescending { it.lastUpdatedMs }
                    .thenByDescending { CatalogueNormalizer.metadataQualityScore(it) }
            )
            .take(10)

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
            .groupBy { it.category }
            .entries
            .filter { it.value.size >= 3 }
            .sortedByDescending { it.value.size }
            .take(5)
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
     * Never fabricates ratings or download numbers.
     */
    fun getPopularityLabel(app: StoreApp): String? {
        val downloads = app.downloadCount ?: 0L
        val stars = app.stars ?: 0
        return when {
            downloads >= 100_000L -> "Most Downloaded • 100k+"
            downloads >= 10_000L -> "Most Downloaded • 10k+"
            downloads >= 1_000L -> "Most Downloaded • 1k+"
            downloads > 0L -> "Most Downloaded"
            stars >= 1_000 -> "Popular • ${OrionCatalogProcessor.formatCompactCount(stars.toLong())}★"
            stars >= 100 -> "Popular • ${stars}★"
            stars > 0 -> "${stars}★ on GitHub"
            app.sourceOrigin.contains("F-Droid", ignoreCase = true) && app.featured -> "Featured on F-Droid"
            app.sourceOrigin.contains("IzzyOnDroid", ignoreCase = true) && app.featured -> "Featured on IzzyOnDroid"
            app.featured -> "Featured"
            app.isNew || app.addedAtMs > 0L -> "New Discovery"
            app.lastUpdatedMs > 0L -> "Recently Updated"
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
            downloads >= 100_000L -> "Most Downloaded • 100k+"
            downloads >= 10_000L -> "Most Downloaded • 10k+"
            downloads >= 1_000L -> "Most Downloaded • 1k+"
            downloads > 0L -> "Most Downloaded"
            stars >= 1_000 -> "Popular • ${OrionCatalogProcessor.formatCompactCount(stars.toLong())}★"
            stars >= 100 -> "Popular • ${stars}★"
            stars > 0 -> "${stars}★ on GitHub"
            app.sourceName.contains("F-Droid", ignoreCase = true) && app.isFeatured -> "Featured on F-Droid"
            app.sourceName.contains("IzzyOnDroid", ignoreCase = true) && app.isFeatured -> "Featured on IzzyOnDroid"
            app.isFeatured -> "Featured"
            app.addedAtMs > 0L -> "New Discovery"
            app.lastUpdatedMs > 0L -> "Recently Updated"
            else -> null
        }
    }
}
