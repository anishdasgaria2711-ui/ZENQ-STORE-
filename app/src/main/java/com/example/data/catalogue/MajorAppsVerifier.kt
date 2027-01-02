package com.example.data.catalogue

import androidx.compose.runtime.Immutable
import com.example.domain.StoreApp
import java.util.Locale

enum class MajorAppAvailability(val label: String) {
    DIRECT_DOWNLOAD("Direct APK Available"),
    METADATA_HANDOFF("Metadata / Official Web"),
    MODDED_ONLY("Modded Variant Only (Separate Tab)"),
    UNAVAILABLE_DIRECT("Official Store Only"),
}

@Immutable
data class MajorAppTarget(
    val displayName: String,
    val officialPackageName: String,
    val officialWebUrl: String,
    val isOpenSourceOrDirectCapable: Boolean,
    val note: String,
)

@Immutable
data class MajorAppVerificationReport(
    val target: MajorAppTarget,
    val availability: MajorAppAvailability,
    val matchedGenuineListing: CatalogueApp? = null,
    val matchedStoreApp: StoreApp? = null,
    val matchedModdedCount: Int = 0,
    val sourceAttribution: String = "",
    val detailNote: String = "",
)

/**
 * Verifies availability of major well-known Android apps strictly against real loaded catalogue
 * records. Never fabricates listings, APK URLs, or download buttons, and strictly separates
 * genuine official releases from modded/patched community variants.
 */
object MajorAppsVerifier {

    val TARGETS: List<MajorAppTarget> = listOf(
        MajorAppTarget(
            displayName = "YouTube",
            officialPackageName = "com.google.android.youtube",
            officialWebUrl = "https://www.youtube.com/",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary Google app. Not hosted as a genuine direct APK on FOSS repos.",
        ),
        MajorAppTarget(
            displayName = "YouTube Music",
            officialPackageName = "com.google.android.apps.youtube.music",
            officialWebUrl = "https://music.youtube.com/",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary Google app. Not hosted as a genuine direct APK on FOSS repos.",
        ),
        MajorAppTarget(
            displayName = "Netflix",
            officialPackageName = "com.netflix.mediaclient",
            officialWebUrl = "https://www.netflix.com/",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary DRM streaming app. Official builds are distributed via Google Play / Netflix.",
        ),
        MajorAppTarget(
            displayName = "Spotify",
            officialPackageName = "com.spotify.music",
            officialWebUrl = "https://www.spotify.com/download/android/",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary streaming app. Official builds are distributed via Google Play / Spotify.",
        ),
        MajorAppTarget(
            displayName = "VLC",
            officialPackageName = "org.videolan.vlc",
            officialWebUrl = "https://www.videolan.org/vlc/download-android.html",
            isOpenSourceOrDirectCapable = true,
            note = "Open-source VideoLAN player available via F-Droid / VideoLAN.",
        ),
        MajorAppTarget(
            displayName = "Telegram",
            officialPackageName = "org.telegram.messenger",
            officialWebUrl = "https://telegram.org/android",
            isOpenSourceOrDirectCapable = true,
            note = "Official direct APK available from telegram.org/android; Telegram FOSS exists on F-Droid.",
        ),
        MajorAppTarget(
            displayName = "Firefox",
            officialPackageName = "org.mozilla.firefox",
            officialWebUrl = "https://www.mozilla.org/firefox/browsers/mobile/android/",
            isOpenSourceOrDirectCapable = true,
            note = "Open-source browser; Fennec F-Droid / official Mozilla builds exist.",
        ),
        MajorAppTarget(
            displayName = "WhatsApp",
            officialPackageName = "com.whatsapp",
            officialWebUrl = "https://www.whatsapp.com/android",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary Meta app. Official APK is distributed directly on whatsapp.com/android.",
        ),
        MajorAppTarget(
            displayName = "Google Chrome",
            officialPackageName = "com.android.chrome",
            officialWebUrl = "https://www.google.com/chrome/",
            isOpenSourceOrDirectCapable = false,
            note = "Proprietary Google browser. Not hosted as a genuine direct APK on FOSS repos.",
        ),
    )

    fun verifyAll(
        genuineCatalogue: List<CatalogueApp>,
        storeApps: List<StoreApp>,
        moddedCatalogue: List<CatalogueApp>,
    ): List<MajorAppVerificationReport> = TARGETS.map { target ->
        verifyTarget(target, genuineCatalogue, storeApps, moddedCatalogue)
    }

    fun verifyTarget(
        target: MajorAppTarget,
        genuineCatalogue: List<CatalogueApp>,
        storeApps: List<StoreApp>,
        moddedCatalogue: List<CatalogueApp>,
    ): MajorAppVerificationReport {
        val pkgLower = target.officialPackageName.lowercase(Locale.US)
        val nameLower = target.displayName.lowercase(Locale.US)

        // Strict identity matching on official package name first (never confuse similar names)
        val exactGenuine = genuineCatalogue.firstOrNull {
            it.classification == AppClassification.GENUINE &&
                it.packageName.equals(target.officialPackageName, ignoreCase = true)
        }
        val metadataGenuine = exactGenuine ?: genuineCatalogue.firstOrNull {
            it.classification == AppClassification.GENUINE &&
                it.externalHandoffOnly &&
                it.name.equals(target.displayName, ignoreCase = true)
        }
        val exactStore = storeApps.firstOrNull {
            AppClassificationPolicy.classifyStoreApp(it) != AppClassification.MODDED &&
                it.packageName.equals(target.officialPackageName, ignoreCase = true)
        }
        val moddedMatches = moddedCatalogue.filter {
            it.classification == AppClassification.MODDED && (
                it.packageName.lowercase(Locale.US).contains(nameLower.replace(" ", "")) ||
                    (pkgLower.isNotBlank() && it.packageName.equals(target.officialPackageName, ignoreCase = true)) ||
                    it.name.lowercase(Locale.US).contains(nameLower)
                )
        }

        return when {
            exactGenuine != null && exactGenuine.canDownloadDirectly -> MajorAppVerificationReport(
                target = target,
                availability = MajorAppAvailability.DIRECT_DOWNLOAD,
                matchedGenuineListing = exactGenuine,
                matchedModdedCount = moddedMatches.size,
                sourceAttribution = exactGenuine.sourceName,
                detailNote = "Verified genuine listing via ${exactGenuine.sourceName} (${exactGenuine.packageName}).",
            )
            exactStore != null && exactStore.availableForges.isNotEmpty() -> MajorAppVerificationReport(
                target = target,
                availability = MajorAppAvailability.DIRECT_DOWNLOAD,
                matchedStoreApp = exactStore,
                matchedModdedCount = moddedMatches.size,
                sourceAttribution = exactStore.sourceOrigin.ifBlank { exactStore.primaryForge.label },
                detailNote = "Verified upstream listing (${exactStore.packageName}).",
            )
            metadataGenuine != null -> MajorAppVerificationReport(
                target = target,
                availability = MajorAppAvailability.METADATA_HANDOFF,
                matchedGenuineListing = metadataGenuine,
                matchedModdedCount = moddedMatches.size,
                sourceAttribution = metadataGenuine.sourceName,
                detailNote = "Listed as metadata-only via ${metadataGenuine.sourceName}. Download via official browser handoff.",
            )
            moddedMatches.isNotEmpty() -> MajorAppVerificationReport(
                target = target,
                availability = MajorAppAvailability.MODDED_ONLY,
                matchedModdedCount = moddedMatches.size,
                sourceAttribution = "Modded Tab (Separate)",
                detailNote = "Genuine official APK unavailable from integrated direct sources. ${moddedMatches.size} modded/patched variant(s) exist separately in the Modded tab.",
            )
            else -> MajorAppVerificationReport(
                target = target,
                availability = MajorAppAvailability.UNAVAILABLE_DIRECT,
                matchedModdedCount = 0,
                sourceAttribution = "Official Website Handoff",
                detailNote = target.note,
            )
        }
    }
}
