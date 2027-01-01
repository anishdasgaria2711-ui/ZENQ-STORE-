package com.example.data.updates

import com.example.core.store.SafeUrlValidator
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.data.local.UpdateEntity
import com.example.data.local.UpdateRecordDao
import com.example.data.marketplace.MarketplaceDescriptors
import com.example.domain.InstalledAppInfo
import com.example.domain.StoreApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder

data class MarketplaceUpdateLink(
    val packageName: String,
    val appName: String,
    val installedVersion: String,
    val sourceId: String,
    val sourceName: String,
    val externalUrl: String,
    val reason: String,
)

data class MarketplaceUpdateState(
    val isRefreshing: Boolean = false,
    val lastRefreshedAt: Long = 0L,
    val connectors: List<SourceDescriptor> = MarketplaceDescriptors.ALL,
    val manualCheckLinks: List<MarketplaceUpdateLink> = emptyList(),
    val statusNote: String = "APKMirror, APKPure, and Uptodown do not provide public update APIs. Automatic background checks are disabled to avoid scraping or fake results.",
)

/**
 * Update Manager #2 — strictly for Store B (APP MARKETPLACE).
 *
 * Completely isolated from:
 *  - Update Manager #1 (Community Hub: [UpdateRepository] / [UpdateChecker])
 *  - Update Manager #3 (ZENQ STORE Self-Update: [com.example.data.selfupdate.StoreUpdateRepository])
 *
 * Only writes to `updates_v2` under [MANAGER_DOMAIN] = `"APP_MARKETPLACE"`.
 * Never claims an app is "up to date" via APKMirror/APKPure/Uptodown APIs that do not exist.
 */
class MarketplaceUpdateManager(
    private val updateRecordDao: UpdateRecordDao? = null,
) {
    private val _state = MutableStateFlow(MarketplaceUpdateState())
    val state: StateFlow<MarketplaceUpdateState> = _state.asStateFlow()

    val persistedRecords: Flow<List<UpdateEntity>>? =
        updateRecordDao?.observeByManager(MANAGER_DOMAIN)

    suspend fun refreshManualCheckLinks(
        installedApps: List<InstalledAppInfo>,
        catalogueApps: List<StoreApp>,
    ): MarketplaceUpdateState {
        _state.value = _state.value.copy(isRefreshing = true)
        val now = System.currentTimeMillis()
        val catalogueByPkg = catalogueApps
            .filter { it.packageName.isNotBlank() }
            .associateBy { it.packageName.trim().lowercase() }

        val links = installedApps
            .asSequence()
            .filter { !it.isSystemApp && it.packageName.isNotBlank() }
            .mapNotNull { installed ->
                val catApp = catalogueByPkg[installed.packageName.trim().lowercase()]
                val officialSite = catApp?.officialSite?.let { SafeUrlValidator.sanitizeExternalUrl(it) }
                if (officialSite != null) {
                    MarketplaceUpdateLink(
                        packageName = installed.packageName,
                        appName = installed.appName.ifBlank { catApp.name },
                        installedVersion = installed.versionName.ifBlank { "installed" },
                        sourceId = StoreSourceIds.OFFICIAL_DEVELOPER,
                        sourceName = "Official Developer Site",
                        externalUrl = officialSite,
                        reason = "Verified official developer website from upstream metadata. Check manually in browser.",
                    )
                } else {
                    null
                }
            }
            .sortedBy { it.appName.lowercase() }
            .toList()

        // Persist strictly under APP_MARKETPLACE domain with isExternalOnly = true
        updateRecordDao?.let { dao ->
            val entities = links.map { link ->
                UpdateEntity(
                    updateKey = "$MANAGER_DOMAIN|${link.sourceId}|${link.packageName}",
                    managerDomain = MANAGER_DOMAIN,
                    storeId = StoreId.APP_MARKETPLACE.name,
                    sourceId = link.sourceId,
                    packageName = link.packageName,
                    appId = link.packageName,
                    appName = link.appName,
                    installedVersion = link.installedVersion,
                    latestVersion = "Manual check",
                    latestVersionCode = 0L,
                    releaseUrl = link.externalUrl,
                    assetUrl = "",
                    expectedSha256 = "",
                    isExternalOnly = true,
                    lastNotifiedVersion = "",
                    checkedAt = now,
                )
            }
            runCatching { dao.replaceForManager(MANAGER_DOMAIN, entities) }
        }

        val next = MarketplaceUpdateState(
            isRefreshing = false,
            lastRefreshedAt = now,
            connectors = MarketplaceDescriptors.ALL,
            manualCheckLinks = links,
            statusNote = if (links.isEmpty()) {
                "No official developer update links matched installed apps. Third-party marketplaces (APKMirror, APKPure, Uptodown) are handoff-only and have no authorised update API."
            } else {
                "Showing ${links.size} verified official site link${if (links.size == 1) "" else "s"} for manual browser checks. External marketplaces remain handoff-only."
            },
        )
        _state.value = next
        return next
    }

    companion object {
        const val MANAGER_DOMAIN = "APP_MARKETPLACE"
        const val COMMUNITY_MANAGER_DOMAIN = "COMMUNITY_HUB"
        const val SELF_UPDATE_MANAGER_DOMAIN = "ZENQ_SELF_UPDATE"

        fun buildExternalSearchUrl(sourceId: String, packageOrQuery: String): String? {
            val clean = packageOrQuery.trim()
            if (clean.isBlank()) return null
            val encoded = URLEncoder.encode(clean, "UTF-8")
            return when (sourceId) {
                StoreSourceIds.APKMIRROR ->
                    "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=$encoded"
                StoreSourceIds.APKPURE ->
                    "https://apkpure.com/search?q=$encoded"
                StoreSourceIds.UPTODOWN ->
                    "https://en.uptodown.com/android/search?q=$encoded"
                else -> null
            }
        }

        fun statusForConnector(sourceId: String): SourceStatus =
            MarketplaceDescriptors.ALL.firstOrNull { it.id == sourceId }?.defaultStatus
                ?: SourceStatus.WEB_HANDOFF
    }
}
