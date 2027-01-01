package com.example.data.search

import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.UnifiedListing
import com.example.core.store.UnifiedSearchScope
import com.example.core.store.UnifiedSearchSnapshot
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.community.toCommunityUnifiedListing
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.ForgeType
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StorePlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull

class UnifiedSearchEngine(
    private val communityRemoteConnectors: List<StoreConnector>,
    private val marketplaceConnectors: List<StoreConnector>,
    private val perSourceTimeoutMs: Long = 6_000L,
    private val genuineRemoteConnectors: List<StoreConnector> = emptyList(),
    private val isSourceEnabled: (String) -> Boolean = { true },
) {
    fun search(
        query: String,
        scope: UnifiedSearchScope,
        localCommunityApps: List<StoreApp>,
        category: String = "All",
        forge: ForgeType? = null,
        collection: StoreCollectionFilter = StoreCollectionFilter.ALL,
        sort: SortOption = SortOption.RELEVANCE,
        enableRemote: Boolean = true,
    ): Flow<UnifiedSearchSnapshot> = channelFlow {
        val trimmed = query.trim()

        val scopedCommunityPool = when (scope) {
            UnifiedSearchScope.MODDED -> localCommunityApps.filter {
                AppClassificationPolicy.classifyStoreApp(it) == AppClassification.MODDED
            }
            UnifiedSearchScope.GENUINE, UnifiedSearchScope.APP_MARKETPLACE -> emptyList()
            else -> localCommunityApps
        }
        val localSearch = if (scopedCommunityPool.isNotEmpty()) {
            OrionCatalogProcessor.searchWithRelevance(
                query = trimmed,
                apps = scopedCommunityPool,
                platform = StorePlatform.ALL,
                category = category,
                forge = forge,
                collection = collection,
                sort = if (sort == SortOption.INSTALLED_FIRST) SortOption.RELEVANCE else sort,
            )
        } else {
            OrionCatalogProcessor.SearchResults(trimmed, emptyList(), emptyList())
        }

        val initialCommunity = localSearch.primary.map { it.toCommunityUnifiedListing() }
        val initialDesc = localSearch.mentionedInDescription.map { it.toCommunityUnifiedListing() }

        val includeMarketplace = scope == UnifiedSearchScope.ALL ||
            scope == UnifiedSearchScope.APP_MARKETPLACE ||
            scope == UnifiedSearchScope.GENUINE
        val initialMarketplaceResults = if (includeMarketplace && scope != UnifiedSearchScope.GENUINE) {
            collectSyncMarketplacePreview(trimmed)
        } else emptyList()
        val initialMarketplace = initialMarketplaceResults.flatMap { it.listings }

        val activeConnectors = buildList {
            if (scope == UnifiedSearchScope.ALL || scope == UnifiedSearchScope.COMMUNITY_HUB) {
                addAll(communityRemoteConnectors.filter { isSourceEnabled(it.descriptor.id) })
            }
            if (includeMarketplace) {
                addAll(genuineRemoteConnectors.filter { isSourceEnabled(it.descriptor.id) })
            }
        }
        val shouldQueryRemote = enableRemote && trimmed.length >= 2 && activeConnectors.isNotEmpty()
        send(
            UnifiedSearchSnapshot(
                query = trimmed,
                scope = scope,
                communityResults = deduplicateConservative(initialCommunity),
                communityDescResults = deduplicateConservative(initialDesc),
                marketplaceResults = deduplicateConservative(initialMarketplace),
                sourceStatuses = initialMarketplaceResults,
                isRemoteLoading = shouldQueryRemote,
            )
        )

        if (!shouldQueryRemote) return@channelFlow

        val accumulatedCommunity = initialCommunity.toMutableList()
        val accumulatedMarketplace = initialMarketplace.toMutableList()
        val statusList = initialMarketplaceResults.toMutableList()

        supervisorScope {
            val jobs = activeConnectors.map { connector ->
                async {
                    try {
                        withTimeoutOrNull(perSourceTimeoutMs) {
                            connector.search(trimmed, limit = 10)
                        } ?: ConnectorSearchResult(
                            source = connector.descriptor,
                            listings = emptyList(),
                            status = SourceStatus.OFFLINE,
                            errorMessage = "${connector.descriptor.name} timed out.",
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        ConnectorSearchResult(
                            source = connector.descriptor,
                            listings = emptyList(),
                            status = SourceStatus.DEGRADED,
                            errorMessage = "${connector.descriptor.name} unavailable.",
                        )
                    }
                }
            }

            val results = jobs.awaitAll()
            for (res in results) {
                statusList.add(res)
                if (res.source.storeId == StoreId.COMMUNITY_HUB) {
                    accumulatedCommunity.addAll(res.listings)
                } else {
                    accumulatedMarketplace.addAll(res.listings)
                }
            }
        }

        send(
            UnifiedSearchSnapshot(
                query = trimmed,
                scope = scope,
                communityResults = deduplicateConservative(accumulatedCommunity),
                communityDescResults = deduplicateConservative(initialDesc),
                marketplaceResults = deduplicateConservative(accumulatedMarketplace),
                sourceStatuses = statusList,
                isRemoteLoading = false,
            )
        )
    }

    private suspend fun collectSyncMarketplacePreview(query: String): List<ConnectorSearchResult> = coroutineScope {
        marketplaceConnectors.map { connector ->
            async {
                try {
                    withTimeoutOrNull(perSourceTimeoutMs) {
                        connector.search(query, limit = 8)
                    } ?: ConnectorSearchResult(
                        source = connector.descriptor,
                        listings = emptyList(),
                        status = SourceStatus.OFFLINE,
                        errorMessage = "${connector.descriptor.name} timed out.",
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    ConnectorSearchResult(
                        source = connector.descriptor,
                        listings = emptyList(),
                        status = SourceStatus.DEGRADED,
                        errorMessage = "${connector.descriptor.name} unavailable.",
                    )
                }
            }
        }.awaitAll()
    }

    companion object {
        fun deduplicateConservative(items: List<UnifiedListing>): List<UnifiedListing> {
            val seen = LinkedHashSet<String>()
            val out = ArrayList<UnifiedListing>(items.size)
            for (item in items) {
                val repoOrWeb = item.webUrl.trim().lowercase().trimEnd('/')
                val pkg = item.packageName.trim().lowercase()
                val canonicalKey = when {
                    pkg.isNotBlank() && item.storeId == StoreId.COMMUNITY_HUB ->
                        "${item.storeId.name}|${item.sourceId}|pkg:$pkg"
                    repoOrWeb.isNotBlank() && (repoOrWeb.contains("github.com/") || repoOrWeb.contains("codeberg.org/")) ->
                        "${item.storeId.name}|${item.sourceId}|repo:$repoOrWeb"
                    else -> "${item.storeId.name}|${item.sourceId}|id:${item.stableId.lowercase()}"
                }
                if (seen.add(canonicalKey)) {
                    out.add(item)
                }
            }
            return out
        }
    }
}
