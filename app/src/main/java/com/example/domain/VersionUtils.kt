package com.example.domain

import android.os.Build
import java.net.URI
import kotlin.math.max

object VersionUtils {
    /**
     * Normalizes version strings like "v1.4.2-beta1" -> "1.4.2-beta1" and compares numerically.
     * Returns > 0 if a > b, < 0 if a < b, 0 if equal.
     */
    fun compareVersions(a: String, b: String): Int {
        val cleanA = normalize(a)
        val cleanB = normalize(b)
        if (cleanA == cleanB) return 0
        if (cleanA.isEmpty()) return -1
        if (cleanB.isEmpty()) return 1

        val mainA = cleanA.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val mainB = cleanB.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val len = max(mainA.size, mainB.size)
        for (i in 0 until len) {
            val partA = mainA.getOrElse(i) { 0 }
            val partB = mainB.getOrElse(i) { 0 }
            if (partA != partB) return partA.compareTo(partB)
        }
        val preA = cleanA.substringAfter('-', "")
        val preB = cleanB.substringAfter('-', "")
        return when {
            preA.isEmpty() && preB.isNotEmpty() -> 1
            preA.isNotEmpty() && preB.isEmpty() -> -1
            else -> preA.compareTo(preB, ignoreCase = true)
        }
    }

    fun normalize(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .replace(Regex("[^0-9A-Za-z.\\-]"), "")
            .trim('.')
    }

    fun isUpdateAvailable(installedVersion: String, latestVersion: String): Boolean {
        if (installedVersion.isBlank() || latestVersion.isBlank()) return false
        return compareVersions(latestVersion, installedVersion) > 0
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format("%.2f GB", bytes / gb)
            bytes >= mb -> String.format("%.1f MB", bytes / mb)
            bytes >= kb -> String.format("%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun detectArchitecture(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            "arm64-v8a" in lower || "arm64" in lower || "aarch64" in lower -> "arm64-v8a"
            "armeabi-v7a" in lower || "armv7" in lower || "arm32" in lower -> "armeabi-v7a"
            "x86_64" in lower || "x64" in lower -> "x86_64"
            "x86" in lower -> "x86"
            "universal" in lower || "all" in lower -> "universal"
            else -> "universal"
        }
    }

    fun detectPackageFormat(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".xapk") -> "XAPK"
            lower.endsWith(".apkm") -> "APKM"
            lower.endsWith(".apks") -> "APKS"
            lower.endsWith(".zip") -> "ZIP"
            else -> "APK"
        }
    }

    fun isInstallableAsset(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".apk") ||
            lower.endsWith(".xapk") ||
            lower.endsWith(".apkm") ||
            lower.endsWith(".apks") ||
            (lower.endsWith(".zip") && ("apk" in lower || "split" in lower))
    }

    fun deviceAbis(): List<String> = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf("arm64-v8a") }

    fun scoreAssetCompatibility(assetName: String, releaseKeyword: String, preferredAbi: String): Int {
        val lower = assetName.lowercase()
        var score = 0
        if (lower.endsWith(".apk")) score += 50
        else if (lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm")) score += 30
        if (releaseKeyword.isNotBlank() && releaseKeyword.lowercase() in lower) score += 25
        if ("foss" in lower) score += 10
        if ("debug" in lower || "unsigned" in lower) score -= 40

        val arch = detectArchitecture(assetName)
        val abis = if (preferredAbi != "auto" && preferredAbi.isNotBlank()) listOf(preferredAbi) else deviceAbis()
        val abiIndex = abis.indexOf(arch)
        score += when {
            abiIndex == 0 -> 40
            abiIndex > 0 -> 25
            arch == "universal" -> 20
            else -> -30
        }
        return score
    }

    data class DetectedRepo(
        val forgeType: ForgeType,
        val repoSlug: String,
        val displayName: String,
        val domain: String = "",
    )

    fun detectSourceFromUrl(rawUrl: String): DetectedRepo {
        val trimmed = rawUrl.trim()
        val normalized = if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            "https://$trimmed"
        } else trimmed

        return try {
            val uri = URI(normalized)
            val host = uri.host?.lowercase().orEmpty()
            val pathParts = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }

            when {
                normalized.lowercase().endsWith(".apk") || normalized.lowercase().endsWith(".xapk") -> {
                    val file = pathParts.lastOrNull() ?: "Direct APK"
                    DetectedRepo(ForgeType.DIRECT, normalized, file.substringBeforeLast('.'), host)
                }
                "github.com" in host && pathParts.size >= 2 -> {
                    val slug = "${pathParts[0]}/${pathParts[1].removeSuffix(".git")}"
                    DetectedRepo(ForgeType.GITHUB, slug, pathParts[1].removeSuffix(".git"), "github.com")
                }
                "codeberg.org" in host && pathParts.size >= 2 -> {
                    val slug = "${pathParts[0]}/${pathParts[1].removeSuffix(".git")}"
                    DetectedRepo(ForgeType.CODEBERG, slug, pathParts[1].removeSuffix(".git"), "codeberg.org")
                }
                "gitlab" in host && pathParts.size >= 2 -> {
                    val slug = pathParts.take(2).joinToString("/").removeSuffix(".git")
                    DetectedRepo(ForgeType.GITLAB, slug, pathParts[1].removeSuffix(".git"), host)
                }
                else -> {
                    val name = pathParts.lastOrNull()?.ifBlank { host } ?: host.ifBlank { "Source" }
                    DetectedRepo(ForgeType.WEBSITE, normalized, name, host)
                }
            }
        } catch (_: Exception) {
            DetectedRepo(ForgeType.UNKNOWN, trimmed, trimmed.take(24))
        }
    }
}
