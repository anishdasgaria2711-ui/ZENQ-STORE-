package com.example.branding

import androidx.compose.ui.graphics.Color
import com.example.R

/**
 * Centralized branding & public data source configuration for ZENQ STORE.
 * Uses the real Orion-Data data plane (data branch + FNV-1a/64 sharded releases)
 * with official multi-host mirror failover (GitHub, GitLab, Codeberg, JSDelivr).
 */
object BrandConfig {
    const val APP_NAME = "ZENQ STORE"
    const val SHORT_NAME = "ZENQ"
    const val TAGLINE = "Open-source apps, direct from the source."
    const val APPLICATION_ID = "com.zenq.store"
    val VERSION_NAME: String get() = com.example.BuildConfig.VERSION_NAME
    val VERSION_CODE: Int get() = com.example.BuildConfig.VERSION_CODE
    val USER_AGENT: String get() = "ZENQ-STORE/$VERSION_NAME (Android)"
    const val ZENQ_GITHUB_REPO = "anishdasgaria2711-ui/ZENQ-STORE-"
    const val ZENQ_REPO_URL = "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-"
    const val ZENQ_LATEST_RELEASE_URL = "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest"
    const val ZENQ_LATEST_APK_URL = "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk"
    const val ZENQ_RELEASE_INFO_RAW_URL = "https://raw.githubusercontent.com/anishdasgaria2711-ui/ZENQ-STORE-/metadata/release-info.json"
    const val ZENQ_RELEASE_INFO_ASSET_URL = "https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/release-info.json"

    // Brand visual tokens
    val BrandIndigo = Color(0xFF6366F1)
    val BrandViolet = Color(0xFF8B5CF6)
    val BrandCyan = Color(0xFF22D3EE)
    val BrandCharcoal = Color(0xFF0D0E14)
    val BrandCharcoalSurface = Color(0xFF151722)
    val BrandIconBgHex = "#0D0E18"

    // Branded drawable assets
    val LogoDrawableRes = R.drawable.zenq_icon_fg_1798626827065
    val HeroBannerDrawableRes = R.drawable.img_zenq_hero_1798626828051
    val OrbitBannerDrawableRes = R.drawable.img_zenq_orbit_1798626828176

    // Real Orion-Data tiered data plane (schema 3)
    const val CATALOG_DATA_BASE =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/"
    const val CATALOG_APPS_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/apps.json"
    val CATALOG_APPS_MIRRORS = listOf(
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/apps.json",
        "https://gitlab.com/Grininja/orion-data/-/raw/data/apps.json",
        "https://codeberg.org/RookieZ/Orion-Data/raw/branch/data/apps.json",
        "https://cdn.jsdelivr.net/gh/RookieEnough/Orion-Data@data/apps.json",
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/apps.json",
    )
    const val CATALOG_STARS_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/stars.json"
    val CATALOG_CONFIG_URLS = listOf(
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/config.json",
        "https://gitlab.com/Grininja/orion-data/-/raw/main/config.json",
        "https://codeberg.org/RookieZ/Orion-Data/raw/branch/main/config.json",
        "https://cdn.jsdelivr.net/gh/RookieEnough/Orion-Data@main/config.json",
    )
    const val CATALOG_CONFIG_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/config.json"
    const val CATALOG_MIRROR_CONFIG_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/mirror_config.json"
    const val CATALOG_RELEASE_NOTES_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/release_notes.json"
    const val SHIZUKU_AWESOME_README_URL =
        "https://raw.githubusercontent.com/timschneeb/awesome-shizuku/master/README.md"
    const val MAGISK_ALT_REPO_URL =
        "https://raw.githubusercontent.com/Magisk-Modules-Alt-Repo/json/main/modules.json"

    /** Every host serving a raw GitHub file, matching Orion Store's `rawMirrors()`. */
    fun rawMirrors(url: String): List<String> {
        val m = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.+)$")
            .find(url.trim()) ?: return listOf(url)
        val (o, r, b, p) = m.destructured
        return listOf(url, "https://raw.githack.com/$o/$r/$b/$p", "https://cdn.jsdelivr.net/gh/$o/$r@$b/$p")
    }

    // Upstream links & legally preserved attribution
    const val UPSTREAM_PROJECT_NAME = "Orion Store"
    const val UPSTREAM_REPO_URL = "https://github.com/RookieEnough/Orion-Store"
    const val UPSTREAM_DATA_REPO_URL = "https://github.com/RookieEnough/Orion-Data"
    const val UPSTREAM_DOCS_URL = "https://rookieenough.github.io/Orion-Docs/index.html"
    const val UPSTREAM_WEBSITE_URL = "https://orionstore.pages.dev/"
    const val SHIZUKU_REPO_URL = "https://github.com/RikkaApps/Shizuku"
    const val DHIZUKU_REPO_URL = "https://github.com/iamr0s/Dhizuku"
    const val AWESOME_SHIZUKU_URL = "https://github.com/timschneeb/awesome-shizuku"
    const val MAGISK_ALT_REPO_WEB_URL = "https://github.com/Magisk-Modules-Alt-Repo"
    const val MICROG_INFO_URL = "https://github.com/microg/GmsCore/wiki"
    const val LICENSE_NAME = "GNU General Public License v3.0 (GPL-3.0)"
    const val UPSTREAM_LICENSE_URL = "https://github.com/RookieEnough/Orion-Store/blob/main/LICENSE"

    // Optional VirusTotal API v3 endpoint (user supplies their own key in Settings)
    const val VIRUSTOTAL_FILE_API = "https://www.virustotal.com/api/v3/files/"

    // Notification channel
    const val DOWNLOAD_CHANNEL_ID = "zenq_downloads"
    const val DOWNLOAD_CHANNEL_NAME = "ZENQ Downloads"
}
