package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AnimationMode
import com.example.domain.InstallerMethod
import com.example.domain.PalettePreset
import com.example.domain.ThemeMode
import com.example.domain.ZenqSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.zenqDataStore by preferencesDataStore(name = "zenq_preferences")

class ZenqPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PALETTE_PRESET = stringPreferencesKey("palette_preset")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ANIMATION_MODE = stringPreferencesKey("animation_mode")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val GRID_VIEW = booleanPreferencesKey("grid_view")
        val INSTALLER_METHOD = stringPreferencesKey("installer_method")
        val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val UPDATE_CHECK_INTERVAL_HOURS = intPreferencesKey("update_check_interval_hours")
        val AUTO_INSTALL_UPDATES = booleanPreferencesKey("auto_install_updates")
        val SHOW_SOURCE_BADGES = booleanPreferencesKey("show_source_badges")
        val PREFERRED_ABI = stringPreferencesKey("preferred_abi")
        val VIRUSTOTAL_API_KEY = stringPreferencesKey("virustotal_api_key")
        val LANGUAGE_LABEL = stringPreferencesKey("language_label")
        val DEVELOPER_MODE = booleanPreferencesKey("developer_mode")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_joined")
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        val LAST_STORE_UPDATE_CHECK_AT = longPreferencesKey("last_store_update_check_at")
        val LAST_STORE_UPDATE_ATTEMPT_AT = longPreferencesKey("last_store_update_attempt_at")
        val STORE_UPDATE_RATE_LIMIT_UNTIL_MS = longPreferencesKey("store_update_rate_limit_until_ms")
        val STORE_UPDATE_RATE_LIMIT_MESSAGE = stringPreferencesKey("store_update_rate_limit_message")
        val STORE_METADATA_BRANCH_MISSING_UNTIL_MS = longPreferencesKey("store_metadata_branch_missing_until_ms")
        val DISMISSED_STORE_UPDATE_KEY = stringPreferencesKey("dismissed_store_update_key")
        val LAST_NOTIFIED_STORE_UPDATE_KEY = stringPreferencesKey("last_notified_store_update_key")
        val CACHED_STORE_RELEASE_JSON = stringPreferencesKey("cached_store_release_json")
        val VERIFIED_STORE_APK_META_JSON = stringPreferencesKey("verified_store_apk_meta_json")
        val PENDING_STORE_INSTALL_JSON = stringPreferencesKey("pending_store_install_json")
        val LAST_CATALOGUE_REFRESH_AT = longPreferencesKey("last_catalogue_refresh_at")
        val LAST_CATALOGUE_REFRESH_OUTCOME = stringPreferencesKey("last_catalogue_refresh_outcome")
        val LAST_CATALOGUE_REFRESH_SUMMARY = stringPreferencesKey("last_catalogue_refresh_summary")
        val DAILY_FEATURED_DATE = stringPreferencesKey("daily_featured_date")
        val DAILY_FEATURED_SEED = intPreferencesKey("daily_featured_seed")
        val PREVIOUS_FEATURED_IDS = stringPreferencesKey("previous_featured_ids")
        val MORPHE_BUNDLE_ADDED_IDS = stringPreferencesKey("morphe_bundle_added_ids")
        fun lockedVariant(appId: String) = stringPreferencesKey("locked_variant_$appId")
        fun preferredForge(appId: String) = stringPreferencesKey("preferred_forge_$appId")
    }

    val settings: Flow<ZenqSettings> = context.zenqDataStore.data.map { prefs ->
        ZenqSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            palettePreset = when (val raw = prefs[Keys.PALETTE_PRESET] ?: PalettePreset.ORION.name) {
                "INDIGO" -> PalettePreset.ORION
                "NEBULA" -> PalettePreset.GRAPE
                "CYAN" -> PalettePreset.OCEAN
                "EMERALD" -> PalettePreset.FOREST
                else -> runCatching { PalettePreset.valueOf(raw) }.getOrDefault(PalettePreset.ORION)
            },
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            animationMode = resolveAnimationMode(prefs[Keys.ANIMATION_MODE], prefs[Keys.REDUCED_MOTION] ?: false),
            reducedMotion = resolveAnimationMode(prefs[Keys.ANIMATION_MODE], prefs[Keys.REDUCED_MOTION] ?: false) != AnimationMode.FULL,
            isGridView = prefs[Keys.GRID_VIEW] ?: false,
            installerMethod = runCatching {
                InstallerMethod.valueOf(prefs[Keys.INSTALLER_METHOD] ?: InstallerMethod.STANDARD.name)
            }.getOrDefault(InstallerMethod.STANDARD),
            concurrentDownloads = (prefs[Keys.CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 4),
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            updateCheckIntervalHours = (prefs[Keys.UPDATE_CHECK_INTERVAL_HOURS] ?: 6).coerceIn(1, 24),
            autoInstallUpdates = prefs[Keys.AUTO_INSTALL_UPDATES] ?: false,
            showSourceBadges = prefs[Keys.SHOW_SOURCE_BADGES] ?: true,
            preferredAbi = prefs[Keys.PREFERRED_ABI] ?: "auto",
            virusTotalApiKey = prefs[Keys.VIRUSTOTAL_API_KEY] ?: "",
            languageLabel = prefs[Keys.LANGUAGE_LABEL] ?: "System Default",
            developerMode = prefs[Keys.DEVELOPER_MODE] ?: false,
        )
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.zenqDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updatePalettePreset(preset: PalettePreset) {
        context.zenqDataStore.edit { it[Keys.PALETTE_PRESET] = preset.name }
    }

    suspend fun updateDynamicColor(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun updateAnimationMode(mode: AnimationMode) {
        context.zenqDataStore.edit {
            it[Keys.ANIMATION_MODE] = mode.name
            it[Keys.REDUCED_MOTION] = mode != AnimationMode.FULL
        }
    }

    suspend fun updateReducedMotion(enabled: Boolean) {
        updateAnimationMode(if (enabled) AnimationMode.REDUCED else AnimationMode.FULL)
    }

    suspend fun updateGridView(grid: Boolean) {
        context.zenqDataStore.edit { it[Keys.GRID_VIEW] = grid }
    }

    suspend fun updateInstallerMethod(method: InstallerMethod) {
        context.zenqDataStore.edit { it[Keys.INSTALLER_METHOD] = method.name }
    }

    suspend fun updateConcurrentDownloads(limit: Int) {
        context.zenqDataStore.edit { it[Keys.CONCURRENT_DOWNLOADS] = limit.coerceIn(1, 4) }
    }

    suspend fun updateWifiOnly(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun updateAutoCheckUpdates(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun updateCheckIntervalHours(hours: Int) {
        context.zenqDataStore.edit { it[Keys.UPDATE_CHECK_INTERVAL_HOURS] = hours.coerceIn(1, 24) }
    }

    suspend fun updateAutoInstallUpdates(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.AUTO_INSTALL_UPDATES] = enabled }
    }

    suspend fun updateShowSourceBadges(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.SHOW_SOURCE_BADGES] = enabled }
    }

    suspend fun updatePreferredAbi(abi: String) {
        context.zenqDataStore.edit { it[Keys.PREFERRED_ABI] = abi }
    }

    suspend fun updateVirusTotalApiKey(key: String) {
        context.zenqDataStore.edit { it[Keys.VIRUSTOTAL_API_KEY] = key.trim() }
    }

    suspend fun updateLanguageLabel(label: String) {
        context.zenqDataStore.edit { it[Keys.LANGUAGE_LABEL] = label }
    }

    suspend fun updateDeveloperMode(enabled: Boolean) {
        context.zenqDataStore.edit { it[Keys.DEVELOPER_MODE] = enabled }
    }

    fun observeLockedVariant(appId: String): Flow<String?> =
        context.zenqDataStore.data.map { it[Keys.lockedVariant(appId)]?.takeIf(String::isNotBlank) }

    suspend fun getLockedVariantsMap(): Map<String, String> {
        val prefs = context.zenqDataStore.data.first()
        val prefix = "locked_variant_"
        val result = HashMap<String, String>()
        prefs.asMap().forEach { (key, value) ->
            if (key.name.startsWith(prefix)) {
                val str = value as? String
                if (!str.isNullOrBlank()) {
                    result[key.name.removePrefix(prefix)] = str
                }
            }
        }
        return result
    }

    suspend fun setLockedVariant(appId: String, keyword: String?) {
        context.zenqDataStore.edit {
            if (keyword.isNullOrBlank()) it.remove(Keys.lockedVariant(appId))
            else it[Keys.lockedVariant(appId)] = keyword
        }
    }

    fun observePreferredForge(appId: String): Flow<String?> =
        context.zenqDataStore.data.map { it[Keys.preferredForge(appId)]?.takeIf(String::isNotBlank) }

    suspend fun setPreferredForge(appId: String, forgeName: String) {
        context.zenqDataStore.edit { it[Keys.preferredForge(appId)] = forgeName }
    }

    val recentSearches: Flow<List<String>> = context.zenqDataStore.data.map { prefs ->
        decodeRecentSearches(prefs[Keys.RECENT_SEARCHES].orEmpty())
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim().take(80)
        if (clean.length < 2) return
        context.zenqDataStore.edit { prefs ->
            val current = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES].orEmpty())
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) })
                .take(MAX_RECENT_SEARCHES)
            prefs[Keys.RECENT_SEARCHES] = encodeRecentSearches(updated)
        }
    }

    suspend fun removeRecentSearch(query: String) {
        context.zenqDataStore.edit { prefs ->
            val updated = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES].orEmpty())
                .filterNot { it.equals(query, ignoreCase = true) }
            prefs[Keys.RECENT_SEARCHES] = encodeRecentSearches(updated)
        }
    }

    suspend fun clearRecentSearches() {
        context.zenqDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES)
        }
    }

    val lastUpdateCheckAt: Flow<Long> = context.zenqDataStore.data.map { it[Keys.LAST_UPDATE_CHECK_AT] ?: 0L }

    suspend fun getLastUpdateCheckAt(): Long = lastUpdateCheckAt.first()

    suspend fun updateLastUpdateCheckAt(timestamp: Long) {
        context.zenqDataStore.edit { it[Keys.LAST_UPDATE_CHECK_AT] = timestamp }
    }

    val lastStoreUpdateCheckAt: Flow<Long> = context.zenqDataStore.data.map {
        it[Keys.LAST_STORE_UPDATE_CHECK_AT] ?: 0L
    }

    suspend fun getLastStoreUpdateCheckAt(): Long = lastStoreUpdateCheckAt.first()

    suspend fun updateLastStoreUpdateCheckAt(timestamp: Long) {
        context.zenqDataStore.edit { it[Keys.LAST_STORE_UPDATE_CHECK_AT] = timestamp }
    }

    suspend fun getLastStoreUpdateAttemptAt(): Long =
        context.zenqDataStore.data.first()[Keys.LAST_STORE_UPDATE_ATTEMPT_AT] ?: 0L

    suspend fun updateLastStoreUpdateAttemptAt(timestamp: Long) {
        context.zenqDataStore.edit { it[Keys.LAST_STORE_UPDATE_ATTEMPT_AT] = timestamp }
    }

    suspend fun getStoreUpdateRateLimitUntilMs(): Long =
        context.zenqDataStore.data.first()[Keys.STORE_UPDATE_RATE_LIMIT_UNTIL_MS] ?: 0L

    suspend fun getStoreUpdateRateLimitMessage(): String =
        context.zenqDataStore.data.first()[Keys.STORE_UPDATE_RATE_LIMIT_MESSAGE].orEmpty()

    suspend fun updateStoreUpdateRateLimit(untilMs: Long, message: String) {
        context.zenqDataStore.edit {
            if (untilMs <= 0L) {
                it.remove(Keys.STORE_UPDATE_RATE_LIMIT_UNTIL_MS)
                it.remove(Keys.STORE_UPDATE_RATE_LIMIT_MESSAGE)
            } else {
                it[Keys.STORE_UPDATE_RATE_LIMIT_UNTIL_MS] = untilMs
                it[Keys.STORE_UPDATE_RATE_LIMIT_MESSAGE] = message
            }
        }
    }

    suspend fun getStoreMetadataBranchMissingUntilMs(): Long =
        context.zenqDataStore.data.first()[Keys.STORE_METADATA_BRANCH_MISSING_UNTIL_MS] ?: 0L

    suspend fun updateStoreMetadataBranchMissingUntilMs(untilMs: Long) {
        context.zenqDataStore.edit {
            if (untilMs <= 0L) it.remove(Keys.STORE_METADATA_BRANCH_MISSING_UNTIL_MS)
            else it[Keys.STORE_METADATA_BRANCH_MISSING_UNTIL_MS] = untilMs
        }
    }

    suspend fun getDismissedStoreUpdateKey(): String =
        context.zenqDataStore.data.first()[Keys.DISMISSED_STORE_UPDATE_KEY].orEmpty()

    suspend fun updateDismissedStoreUpdateKey(key: String) {
        context.zenqDataStore.edit { it[Keys.DISMISSED_STORE_UPDATE_KEY] = key }
    }

    suspend fun getLastNotifiedStoreUpdateKey(): String =
        context.zenqDataStore.data.first()[Keys.LAST_NOTIFIED_STORE_UPDATE_KEY].orEmpty()

    suspend fun updateLastNotifiedStoreUpdateKey(key: String) {
        context.zenqDataStore.edit { it[Keys.LAST_NOTIFIED_STORE_UPDATE_KEY] = key }
    }

    suspend fun getCachedStoreReleaseJson(): String =
        context.zenqDataStore.data.first()[Keys.CACHED_STORE_RELEASE_JSON].orEmpty()

    suspend fun updateCachedStoreReleaseJson(json: String) {
        context.zenqDataStore.edit {
            if (json.isBlank()) it.remove(Keys.CACHED_STORE_RELEASE_JSON)
            else it[Keys.CACHED_STORE_RELEASE_JSON] = json
        }
    }

    suspend fun getVerifiedStoreApkMetaJson(): String =
        context.zenqDataStore.data.first()[Keys.VERIFIED_STORE_APK_META_JSON].orEmpty()

    suspend fun updateVerifiedStoreApkMetaJson(json: String) {
        context.zenqDataStore.edit {
            if (json.isBlank()) it.remove(Keys.VERIFIED_STORE_APK_META_JSON)
            else it[Keys.VERIFIED_STORE_APK_META_JSON] = json
        }
    }

    suspend fun getPendingStoreInstallJson(): String =
        context.zenqDataStore.data.first()[Keys.PENDING_STORE_INSTALL_JSON].orEmpty()

    suspend fun updatePendingStoreInstallJson(json: String) {
        context.zenqDataStore.edit {
            if (json.isBlank()) it.remove(Keys.PENDING_STORE_INSTALL_JSON)
            else it[Keys.PENDING_STORE_INSTALL_JSON] = json
        }
    }

    val lastCatalogueRefreshAt: Flow<Long> = context.zenqDataStore.data.map {
        it[Keys.LAST_CATALOGUE_REFRESH_AT] ?: 0L
    }

    suspend fun getLastCatalogueRefreshAt(): Long = lastCatalogueRefreshAt.first()

    suspend fun updateLastCatalogueRefreshAt(timestamp: Long) {
        context.zenqDataStore.edit { it[Keys.LAST_CATALOGUE_REFRESH_AT] = timestamp }
    }

    val lastCatalogueRefreshOutcome: Flow<String> = context.zenqDataStore.data.map {
        it[Keys.LAST_CATALOGUE_REFRESH_OUTCOME].orEmpty()
    }

    val lastCatalogueRefreshSummary: Flow<String> = context.zenqDataStore.data.map {
        it[Keys.LAST_CATALOGUE_REFRESH_SUMMARY].orEmpty()
    }

    suspend fun updateCatalogueRefreshMeta(
        outcome: String,
        summary: String,
        successfulTimestampMs: Long? = null,
    ) {
        context.zenqDataStore.edit { prefs ->
            prefs[Keys.LAST_CATALOGUE_REFRESH_OUTCOME] = outcome
            prefs[Keys.LAST_CATALOGUE_REFRESH_SUMMARY] = summary
            if (successfulTimestampMs != null && successfulTimestampMs > 0L) {
                prefs[Keys.LAST_CATALOGUE_REFRESH_AT] = successfulTimestampMs
            }
        }
    }

    suspend fun getDailyFeaturedDate(): String =
        context.zenqDataStore.data.first()[Keys.DAILY_FEATURED_DATE].orEmpty()

    suspend fun getDailyFeaturedSeed(): Int =
        context.zenqDataStore.data.first()[Keys.DAILY_FEATURED_SEED] ?: 0

    suspend fun getPreviousFeaturedIds(): Set<String> =
        context.zenqDataStore.data.first()[Keys.PREVIOUS_FEATURED_IDS].orEmpty()
            .split(DELIM)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()

    val morpheBundleAddedIds: Flow<List<String>> = context.zenqDataStore.data.map { prefs ->
        prefs[Keys.MORPHE_BUNDLE_ADDED_IDS].orEmpty()
            .split(DELIM)
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    suspend fun addMorpheBundleAppId(appId: String) {
        val clean = appId.trim()
        if (clean.isEmpty()) return
        context.zenqDataStore.edit { prefs ->
            val current = prefs[Keys.MORPHE_BUNDLE_ADDED_IDS].orEmpty()
                .split(DELIM)
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (clean !in current) {
                prefs[Keys.MORPHE_BUNDLE_ADDED_IDS] = (current + clean).joinToString(DELIM)
            }
        }
    }

    suspend fun removeMorpheBundleAppId(appId: String) {
        val clean = appId.trim()
        if (clean.isEmpty()) return
        context.zenqDataStore.edit { prefs ->
            val updated = prefs[Keys.MORPHE_BUNDLE_ADDED_IDS].orEmpty()
                .split(DELIM)
                .map { it.trim() }
                .filter { it.isNotBlank() && it != clean }
            if (updated.isEmpty()) prefs.remove(Keys.MORPHE_BUNDLE_ADDED_IDS)
            else prefs[Keys.MORPHE_BUNDLE_ADDED_IDS] = updated.joinToString(DELIM)
        }
    }

    suspend fun clearMorpheBundleAddedIds() {
        context.zenqDataStore.edit { prefs ->
            prefs.remove(Keys.MORPHE_BUNDLE_ADDED_IDS)
        }
    }

    suspend fun updateDailyFeaturedRotation(dateIso: String, seed: Int, previousIds: Set<String>) {
        context.zenqDataStore.edit {
            it[Keys.DAILY_FEATURED_DATE] = dateIso
            it[Keys.DAILY_FEATURED_SEED] = seed
            if (previousIds.isEmpty()) {
                it.remove(Keys.PREVIOUS_FEATURED_IDS)
            } else {
                it[Keys.PREVIOUS_FEATURED_IDS] = previousIds.take(40).joinToString(DELIM)
            }
        }
    }

    companion object {
        const val MAX_RECENT_SEARCHES = 12
        private const val DELIM = "\u001F"

        fun encodeRecentSearches(items: List<String>): String =
            items.map { it.replace(DELIM, " ").trim() }.filter { it.isNotBlank() }.joinToString(DELIM)

        fun decodeRecentSearches(raw: String): List<String> =
            if (raw.isBlank()) emptyList() else raw.split(DELIM).map { it.trim() }.filter { it.isNotBlank() }

        fun resolveAnimationMode(rawMode: String?, legacyReduced: Boolean): AnimationMode {
            val fallback = if (legacyReduced) AnimationMode.REDUCED else AnimationMode.FULL
            return if (!rawMode.isNullOrBlank()) {
                runCatching { AnimationMode.valueOf(rawMode) }.getOrDefault(fallback)
            } else {
                fallback
            }
        }
    }
}
