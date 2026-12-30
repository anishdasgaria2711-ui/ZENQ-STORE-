package com.example.branding

import androidx.compose.ui.graphics.Color
import com.example.R

/**
 * Centralized branding & public data source configuration for ZENQ STORE.
 * Modify values here to rebrand the application without hunting across screens.
 */
object BrandConfig {
    const val APP_NAME = "ZENQ STORE"
    const val SHORT_NAME = "ZENQ"
    const val TAGLINE = "Open-source apps, direct from the source."
    const val APPLICATION_ID = "com.zenq.store"
    const val VERSION_NAME = "1.0.0"
    const val VERSION_CODE = 1
    const val USER_AGENT = "ZENQ-STORE/$VERSION_NAME (Android)"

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

    // Public catalogue sources (serverless, repo-as-a-backend)
    const val CATALOG_APPS_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/apps.json"
    const val CATALOG_CONFIG_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/config.json"
    const val CATALOG_RELEASE_NOTES_URL =
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/release_notes.json"
    const val SHIZUKU_AWESOME_README_URL =
        "https://raw.githubusercontent.com/timschneeb/awesome-shizuku/master/README.md"
    const val MAGISK_ALT_REPO_URL =
        "https://raw.githubusercontent.com/Magisk-Modules-Alt-Repo/json/main/modules.json"

    // Upstream links & legally preserved attribution
    const val UPSTREAM_PROJECT_NAME = "Orion Store"
    const val UPSTREAM_REPO_URL = "https://github.com/RookieEnough/Orion-Store"
    const val UPSTREAM_DATA_REPO_URL = "https://github.com/RookieEnough/Orion-Data"
    const val UPSTREAM_DOCS_URL = "https://rookieenough.github.io/Orion-Docs/index.html"
    const val UPSTREAM_WEBSITE_URL = "https://orionstore.net/"
    const val SHIZUKU_REPO_URL = "https://github.com/RikkaApps/Shizuku"
    const val DHIZUKU_REPO_URL = "https://github.com/iamr0s/Dhizuku"
    const val AWESOME_SHIZUKU_URL = "https://github.com/timschneeb/awesome-shizuku"
    const val MAGISK_ALT_REPO_WEB_URL = "https://github.com/Magisk-Modules-Alt-Repo"

    // Optional VirusTotal API v3 endpoint (user supplies their own key in Settings)
    const val VIRUSTOTAL_FILE_API = "https://www.virustotal.com/api/v3/files/"

    // Notification channel
    const val DOWNLOAD_CHANNEL_ID = "zenq_downloads"
    const val DOWNLOAD_CHANNEL_NAME = "ZENQ Downloads"
}
