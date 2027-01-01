package com.example.data.catalogue

import java.util.Locale

/**
 * Organizes normalized Genuine and Modded catalogue items into structured store shelves
 * (Featured, Popular/Trending, Recently Updated, New Arrivals, Category Picks) strictly from
 * verified metadata signals (timestamps, stars, downloadCount, explicit featured flags,
 * and metadata richness) — never fabricating counts or ratings.
 */
object TrendingDiscoveryEngine {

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
            featured = featured,
            popularOrTrending = popularOrTrending,
            recentlyUpdated = recentlyUpdated,
            newlyAdded = newlyAdded,
            categoryPicks = categoryPicks,
        )
    }

    fun buildModdedSections(apps: List<CatalogueApp>): MarketplaceDiscoverySections {
        if (apps.isEmpty()) return MarketplaceDiscoverySections()

        val featured = apps
            .filter { it.isFeatured || (it.stars ?: 0) > 0 }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.isFeatured }
                    .thenByDescending { it.stars ?: 0 }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        val popularOrTrending = apps
            .filter { (it.stars ?: 0) > 0 || (it.downloadCount ?: 0L) > 0L }
            .sortedWith(
                compareByDescending<CatalogueApp> { (it.stars ?: 0).toLong() * 10L + (it.downloadCount ?: 0L) }
                    .thenByDescending { it.patches.size }
            )
            .take(10)

        val recentlyUpdated = apps
            .filter { it.lastUpdatedMs > 0L || it.backingStoreApp?.isNew == true }
            .sortedWith(
                compareByDescending<CatalogueApp> { it.lastUpdatedMs }
                    .thenByDescending { it.backingStoreApp?.isNew == true }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
            .take(10)

        val revancedPicks = apps
            .filter { it.sourceName.contains("ReVanced", ignoreCase = true) }
            .sortedWith(compareByDescending<CatalogueApp> { it.stars ?: 0 }.thenBy { it.name.lowercase(Locale.US) })
            .take(8)

        val morphePicks = apps
            .filter { it.sourceName.contains("Morphe", ignoreCase = true) }
            .sortedWith(compareByDescending<CatalogueApp> { it.stars ?: 0 }.thenBy { it.name.lowercase(Locale.US) })
            .take(8)

        return MarketplaceDiscoverySections(
            featured = featured,
            popularOrTrending = popularOrTrending,
            recentlyUpdated = recentlyUpdated,
            revancedPicks = revancedPicks,
            morphePicks = morphePicks,
        )
    }
}
