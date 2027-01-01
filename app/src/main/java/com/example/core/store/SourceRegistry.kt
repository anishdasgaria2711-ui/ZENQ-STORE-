package com.example.core.store

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.example.data.catalogue.AppClassification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

enum class SourceCategory(val label: String) {
    OPEN_SOURCE_REPO("Open Source Repository"),
    OFFICIAL_DEVELOPER("Official Developer Release"),
    THIRD_PARTY_METADATA("Third-Party Metadata"),
    COMMUNITY_MOD("Verified Modded Release"),
    RESTRICTED_PORTAL("Restricted Portal"),
}

enum class SourceTrustLevel(val label: String) {
    HIGH_OFFICIAL("High Provenance"),
    MODERATE_COMMUNITY("Community Attributed"),
    EXTERNAL_METADATA_ONLY("Metadata / Web Link Only"),
    UNSUPPORTED("Unsupported / Restricted"),
}

@Immutable
data class RegisteredSourceEntry(
    val sourceId: String,
    val displayName: String,
    val description: String,
    val baseUrl: String,
    val category: SourceCategory,
    val trustLevel: SourceTrustLevel,
    val supportedClassifications: Set<AppClassification>,
    val capabilities: Set<ConnectorCapability>,
    val availabilityStatus: SourceStatus,
    val isEnabled: Boolean = true,
    val canToggleEnabled: Boolean = true,
    val lastSuccessAtMs: Long = 0L,
    val lastAttemptAtMs: Long = 0L,
    val lastError: String? = null,
    val itemCount: Int = 0,
    val rateLimitNote: String = "",
    val integrationVersion: String = "v2",
    val limitations: String = "",
    val isFromCache: Boolean = false,
) {
    val supportsDirectDownload: Boolean
        get() = ConnectorCapability.DIRECT_DOWNLOAD in capabilities

    val supportsSearch: Boolean
        get() = ConnectorCapability.REMOTE_SEARCH in capabilities

    val supportsUpdates: Boolean
        get() = ConnectorCapability.UPDATE_CHECK in capabilities
}

/**
 * Dynamic capability-driven registry tracking all Genuine, Modded, Community, and External sources
 * in ZENQ STORE. Supports per-source enable/disable persistence, health/rate-limit updates, and
 * single-source failure isolation.
 */
class SourceRegistry(context: Context) {

    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val entries = ConcurrentHashMap<String, RegisteredSourceEntry>()
    private val orderedIds = mutableListOf<String>()
    private val registryLock = Any()

    private val _sourcesFlow = MutableStateFlow<List<RegisteredSourceEntry>>(emptyList())
    val sources: StateFlow<List<RegisteredSourceEntry>> = _sourcesFlow.asStateFlow()

    fun registerAll(list: List<RegisteredSourceEntry>) {
        synchronized(registryLock) {
            list.forEach { raw ->
                val persistedEnabled = if (raw.canToggleEnabled && prefs.contains(enabledKey(raw.sourceId))) {
                    prefs.getBoolean(enabledKey(raw.sourceId), raw.isEnabled)
                } else {
                    raw.isEnabled
                }
                val entry = raw.copy(isEnabled = persistedEnabled)
                if (raw.sourceId !in orderedIds) orderedIds.add(raw.sourceId)
                val existing = entries[raw.sourceId]
                entries[raw.sourceId] = if (existing != null) {
                    entry.copy(
                        availabilityStatus = existing.availabilityStatus,
                        lastSuccessAtMs = maxOf(existing.lastSuccessAtMs, entry.lastSuccessAtMs),
                        lastAttemptAtMs = maxOf(existing.lastAttemptAtMs, entry.lastAttemptAtMs),
                        lastError = existing.lastError ?: entry.lastError,
                        itemCount = if (existing.itemCount > 0) existing.itemCount else entry.itemCount,
                        isFromCache = existing.isFromCache,
                    )
                } else entry
            }
            emitSnapshotLocked()
        }
    }

    fun isEnabled(sourceId: String): Boolean = entries[sourceId]?.isEnabled ?: true

    fun setEnabled(sourceId: String, enabled: Boolean) {
        synchronized(registryLock) {
            val current = entries[sourceId] ?: return
            if (!current.canToggleEnabled) return
            prefs.edit().putBoolean(enabledKey(sourceId), enabled).apply()
            entries[sourceId] = current.copy(isEnabled = enabled)
            emitSnapshotLocked()
        }
    }

    fun updateRuntimeStatus(
        sourceId: String,
        status: SourceStatus,
        itemCount: Int? = null,
        errorMessage: String? = null,
        timestampMs: Long = System.currentTimeMillis(),
        isFromCache: Boolean = false,
        rateLimitNote: String? = null,
    ) {
        synchronized(registryLock) {
            val current = entries[sourceId] ?: return
            val succeeded = (status == SourceStatus.AVAILABLE || status == SourceStatus.WEB_HANDOFF) && errorMessage.isNullOrBlank()
            entries[sourceId] = current.copy(
                availabilityStatus = status,
                itemCount = itemCount ?: current.itemCount,
                lastAttemptAtMs = timestampMs,
                lastSuccessAtMs = if (succeeded && !isFromCache) timestampMs else current.lastSuccessAtMs,
                lastError = errorMessage,
                isFromCache = isFromCache,
                rateLimitNote = rateLimitNote ?: current.rateLimitNote,
            )
            emitSnapshotLocked()
        }
    }

    fun get(sourceId: String): RegisteredSourceEntry? = entries[sourceId]

    fun snapshot(): List<RegisteredSourceEntry> = _sourcesFlow.value

    private fun emitSnapshotLocked() {
        _sourcesFlow.value = orderedIds.mapNotNull { entries[it] }
    }

    private fun enabledKey(sourceId: String) = "src_enabled_$sourceId"

    companion object {
        private const val PREFS_NAME = "zenq_source_registry_v1"
    }
}
