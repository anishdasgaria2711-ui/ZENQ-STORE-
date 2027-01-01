package com.example.data.marketplace

import com.example.core.store.ConnectorCapability
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.core.store.UnifiedListing
import com.example.domain.StoreApp
import java.net.URLEncoder

/**
 * Store B: APP MARKETPLACE connectors.
 *
 * Integration integrity rules enforced across every marketplace connector:
 * - Neither APKMirror, APKPure, nor Uptodown expose an open, authorised third-party direct APK API
 *   for Android app stores without bot-protection bypasses or partner authorisation.
 * - Therefore these connectors honestly advertise [SourceStatus.WEB_HANDOFF] and
 *   [ConnectorCapability.EXTERNAL_PAGE_HANDOFF] only (never [ConnectorCapability.DIRECT_DOWNLOAD]
 *   and never claiming "connected" to a private API).
 * - No download URLs, versions, ratings, sizes, or search hits are ever fabricated.
 * - [OfficialDeveloperWebsiteConnector] surfaces strictly real developer websites verified from
 *   cached upstream listing metadata (`StoreApp.officialSite`).
 */
object MarketplaceDescriptors {
    val APKMIRROR = SourceDescriptor(
        id = StoreSourceIds.APKMIRROR,
        storeId = StoreId.APP_MARKETPLACE,
        name = "APKMirror",
        description = "Official APKMirror search handoff in your browser. Direct API downloading is not authorised or publicly provided.",
        baseUrl = "https://www.apkmirror.com/",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.EXTERNAL_PAGE_HANDOFF,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.WEB_HANDOFF,
    )

    val APKPURE = SourceDescriptor(
        id = StoreSourceIds.APKPURE,
        storeId = StoreId.APP_MARKETPLACE,
        name = "APKPure",
        description = "Official APKPure search handoff in your browser. Direct third-party API downloading is unavailable.",
        baseUrl = "https://apkpure.com/",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.EXTERNAL_PAGE_HANDOFF,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.WEB_HANDOFF,
    )

    val UPTODOWN = SourceDescriptor(
        id = StoreSourceIds.UPTODOWN,
        storeId = StoreId.APP_MARKETPLACE,
        name = "Uptodown",
        description = "Official Uptodown Android search handoff in your browser. Direct third-party API downloading is unavailable.",
        baseUrl = "https://en.uptodown.com/android",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.EXTERNAL_PAGE_HANDOFF,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.WEB_HANDOFF,
    )

    val OFFICIAL_DEVELOPER = SourceDescriptor(
        id = StoreSourceIds.OFFICIAL_DEVELOPER,
        storeId = StoreId.APP_MARKETPLACE,
        name = "Official Developer Sites",
        description = "Verified developer homepages supplied directly in upstream project metadata.",
        baseUrl = "",
        capabilities = setOf(
            ConnectorCapability.REMOTE_SEARCH,
            ConnectorCapability.EXTERNAL_PAGE_HANDOFF,
        ),
        isOfficialApi = false,
        defaultStatus = SourceStatus.AVAILABLE,
    )

    val ALL: List<SourceDescriptor> = listOf(
        APKMIRROR,
        APKPURE,
        UPTODOWN,
        OFFICIAL_DEVELOPER,
    )
}

class ApkMirrorConnector : StoreConnector {
    override val descriptor: SourceDescriptor = MarketplaceDescriptors.APKMIRROR

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim()
        if (clean.length < 2) {
            return ConnectorSearchResult(descriptor, emptyList(), SourceStatus.WEB_HANDOFF)
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val isPkg = SafeUrlValidator.sanitizePackageName(clean) != null
        val targetUrl = "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=$encoded"
        val listing = UnifiedListing(
            stableId = "marketplace:${StoreSourceIds.APKMIRROR}:${clean.lowercase()}",
            storeId = StoreId.APP_MARKETPLACE,
            sourceId = StoreSourceIds.APKMIRROR,
            sourceName = descriptor.name,
            name = "Search \"$clean\" on APKMirror",
            description = if (isPkg) {
                "Opens the official APKMirror page for package $clean. Direct downloads happen on APKMirror in your browser."
            } else {
                "Opens official APKMirror search results in your browser. No results are scraped or fabricated."
            },
            packageName = if (isPkg) clean else "",
            category = "External Marketplace",
            webUrl = targetUrl,
            supportsDirectDownload = false,
            externalHandoffOnly = true,
            capabilityNote = "Opens official web page",
        )
        return ConnectorSearchResult(descriptor, listOf(listing), SourceStatus.WEB_HANDOFF)
    }
}

class ApkPureConnector : StoreConnector {
    override val descriptor: SourceDescriptor = MarketplaceDescriptors.APKPURE

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim()
        if (clean.length < 2) {
            return ConnectorSearchResult(descriptor, emptyList(), SourceStatus.WEB_HANDOFF)
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val isPkg = SafeUrlValidator.sanitizePackageName(clean) != null
        val targetUrl = "https://apkpure.com/search?q=$encoded"
        val listing = UnifiedListing(
            stableId = "marketplace:${StoreSourceIds.APKPURE}:${clean.lowercase()}",
            storeId = StoreId.APP_MARKETPLACE,
            sourceId = StoreSourceIds.APKPURE,
            sourceName = descriptor.name,
            name = "Search \"$clean\" on APKPure",
            description = "Opens official APKPure search results in your browser. Direct API access is not authorised.",
            packageName = if (isPkg) clean else "",
            category = "External Marketplace",
            webUrl = targetUrl,
            supportsDirectDownload = false,
            externalHandoffOnly = true,
            capabilityNote = "Opens official web page",
        )
        return ConnectorSearchResult(descriptor, listOf(listing), SourceStatus.WEB_HANDOFF)
    }
}

class UptodownConnector : StoreConnector {
    override val descriptor: SourceDescriptor = MarketplaceDescriptors.UPTODOWN

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim()
        if (clean.length < 2) {
            return ConnectorSearchResult(descriptor, emptyList(), SourceStatus.WEB_HANDOFF)
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val isPkg = SafeUrlValidator.sanitizePackageName(clean) != null
        val targetUrl = "https://en.uptodown.com/android/search?q=$encoded"
        val listing = UnifiedListing(
            stableId = "marketplace:${StoreSourceIds.UPTODOWN}:${clean.lowercase()}",
            storeId = StoreId.APP_MARKETPLACE,
            sourceId = StoreSourceIds.UPTODOWN,
            sourceName = descriptor.name,
            name = "Search \"$clean\" on Uptodown",
            description = "Opens official Uptodown Android search results in your browser. Direct API access is not authorised.",
            packageName = if (isPkg) clean else "",
            category = "External Marketplace",
            webUrl = targetUrl,
            supportsDirectDownload = false,
            externalHandoffOnly = true,
            capabilityNote = "Opens official web page",
        )
        return ConnectorSearchResult(descriptor, listOf(listing), SourceStatus.WEB_HANDOFF)
    }
}

/**
 * Surfaces verified official developer websites taken strictly from real upstream metadata.
 * Never invents URLs or claims apps have official websites when metadata is absent.
 */
class OfficialDeveloperWebsiteConnector(
    private val cachedAppsProvider: () -> List<StoreApp>,
) : StoreConnector {
    override val descriptor: SourceDescriptor = MarketplaceDescriptors.OFFICIAL_DEVELOPER

    override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
        val clean = query.trim().lowercase()
        val withSite = cachedAppsProvider().filter { app ->
            SafeUrlValidator.sanitizeExternalUrl(app.officialSite) != null
        }
        val matches = if (clean.isEmpty()) {
            withSite.take(limit)
        } else {
            withSite.filter { app ->
                app.name.lowercase().contains(clean) ||
                    app.packageName.lowercase().contains(clean) ||
                    app.developer.lowercase().contains(clean) ||
                    app.author.lowercase().contains(clean)
            }.take(limit)
        }
        val listings = matches.map { app ->
            val safeSite = SafeUrlValidator.sanitizeExternalUrl(app.officialSite).orEmpty()
            UnifiedListing(
                stableId = "marketplace:${StoreSourceIds.OFFICIAL_DEVELOPER}:${app.id}",
                storeId = StoreId.APP_MARKETPLACE,
                sourceId = StoreSourceIds.OFFICIAL_DEVELOPER,
                sourceName = "Official Site",
                name = app.name,
                description = app.description.ifBlank { "Official website reported by ${app.developer.ifBlank { app.author }}." },
                packageName = app.packageName,
                developer = app.developer.ifBlank { app.author },
                version = app.latestVersion,
                iconUrl = app.iconUrl,
                category = app.category,
                webUrl = safeSite,
                supportsDirectDownload = false,
                externalHandoffOnly = true,
                capabilityNote = "Verified developer website",
            )
        }
        return ConnectorSearchResult(
            source = descriptor,
            listings = listings,
            status = SourceStatus.AVAILABLE,
            isFromCache = true,
        )
    }
}
