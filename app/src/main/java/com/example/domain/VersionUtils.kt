package com.example.domain

import android.os.Build
import java.net.URI
import java.util.Locale
import kotlin.math.max

/**
 * Robust version comparison, ABI compatibility, and release asset selection engine.
 * Handles prefixed tags (`v21.35.448`, `release-1.4.2`, `app-v2.0-beta.3`), build metadata
 * (`+123`), semantic pre-releases (`alpha` < `beta` < `rc` < stable), numeric version codes,
 * and strict downgrade prevention.
 */
object VersionUtils {
    private val SEMVER_EXTRACT = Regex("""(\d+(?:\.\d+)+(?:[-._][A-Za-z0-9.]+)*)""")
    private val SOURCE_ARCHIVE_PATTERN = Regex(
        """(?:\.tar\.(?:gz|xz|bz2)|\.sha256|\.sha512|\.md5|\.asc|\.sig|\.idsig|\.json|\.txt)$""",
        RegexOption.IGNORE_CASE,
    )

    private data class ParsedVersion(
        val numericParts: List<Long>,
        val prereleaseTokens: List<String>,
    )

    private fun parseVersion(raw: String): ParsedVersion? {
        val clean = normalize(raw)
        if (clean.isEmpty()) return null
        val coreStr = clean.substringBefore('-')
        val preStr = clean.substringAfter('-', "")
        val nums = coreStr.split('.').mapNotNull { seg ->
            seg.takeWhile(Char::isDigit).toLongOrNull()
        }
        if (nums.isEmpty()) return null
        val preTokens = if (preStr.isBlank()) {
            emptyList()
        } else {
            preStr.split('.', '-', '_').filter { it.isNotBlank() }
        }
        return ParsedVersion(nums, preTokens)
    }

    /**
     * Normalizes version strings like `"v21.35.448"`, `"youtube-morphe-v21.35.448"`,
     * `"release-1.4.2-beta.3+build99"` -> `"21.35.448"` / `"1.4.2-beta.3"`.
     */
    fun normalize(raw: String): String {
        val trimmed = raw.trim().substringBefore('+').trim()
        if (trimmed.isEmpty()) return ""
        val extracted = SEMVER_EXTRACT.find(trimmed)?.groupValues?.get(1)
        if (!extracted.isNullOrBlank()) {
            return extracted.trim('.', '-', '_')
        }
        return trimmed
            .removePrefix("v")
            .removePrefix("V")
            .removePrefix("r")
            .replace(Regex("[^0-9A-Za-z.\\-]"), "")
            .trim('.', '-')
    }

    /**
     * Compares two version strings numerically.
     * Returns > 0 if a > b, < 0 if a < b, 0 if equal.
     */
    fun compareVersions(a: String, b: String): Int {
        val parsedA = parseVersion(a)
        val parsedB = parseVersion(b)
        if (parsedA == null && parsedB == null) {
            return normalize(a).compareTo(normalize(b), ignoreCase = true)
        }
        if (parsedA == null) return -1
        if (parsedB == null) return 1

        val len = max(parsedA.numericParts.size, parsedB.numericParts.size)
        for (i in 0 until len) {
            val partA = parsedA.numericParts.getOrElse(i) { 0L }
            val partB = parsedB.numericParts.getOrElse(i) { 0L }
            if (partA != partB) return partA.compareTo(partB)
        }

        val preA = parsedA.prereleaseTokens
        val preB = parsedB.prereleaseTokens
        if (preA.isEmpty() && preB.isEmpty()) return 0
        if (preA.isEmpty()) return 1 // stable > prerelease
        if (preB.isEmpty()) return -1 // prerelease < stable

        val preLen = max(preA.size, preB.size)
        for (i in 0 until preLen) {
            val tokA = preA.getOrNull(i) ?: return -1
            val tokB = preB.getOrNull(i) ?: return 1
            val cmp = comparePrereleaseToken(tokA, tokB)
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun comparePrereleaseToken(a: String, b: String): Int {
        val numA = a.toLongOrNull()
        val numB = b.toLongOrNull()
        if (numA != null && numB != null) return numA.compareTo(numB)

        val splitA = Regex("""([A-Za-z]+)(\d+)""").matchEntire(a)
        val splitB = Regex("""([A-Za-z]+)(\d+)""").matchEntire(b)
        if (splitA != null && splitB != null) {
            val rankCmp = prereleaseRank(splitA.groupValues[1]).compareTo(prereleaseRank(splitB.groupValues[1]))
            if (rankCmp != 0) return rankCmp
            val textCmp = splitA.groupValues[1].compareTo(splitB.groupValues[1], ignoreCase = true)
            if (textCmp != 0) return textCmp
            val nA = splitA.groupValues[2].toLongOrNull() ?: 0L
            val nB = splitB.groupValues[2].toLongOrNull() ?: 0L
            return nA.compareTo(nB)
        }

        val rA = prereleaseRank(a)
        val rB = prereleaseRank(b)
        if (rA != rB) return rA.compareTo(rB)
        return a.compareTo(b, ignoreCase = true)
    }

    private fun prereleaseRank(token: String): Int = when (token.lowercase(Locale.US)) {
        "dev", "snapshot", "nightly" -> 1
        "alpha", "a" -> 2
        "beta", "b" -> 3
        "pre", "preview" -> 4
        "rc" -> 5
        else -> 4
    }

    /**
     * Checks whether [latestVersion] is strictly newer than [installedVersion] (never suggesting
     * a downgrade unless [allowDowngrade] is true). Also checks optional numeric versionCodes when
     * semantic strings are equal.
     */
    fun isUpdateAvailable(
        installedVersion: String,
        latestVersion: String,
        installedVersionCode: Long? = null,
        latestVersionCode: Long? = null,
        allowDowngrade: Boolean = false,
    ): Boolean {
        if (latestVersion.isBlank()) return false
        if (installedVersion.isBlank()) {
            return if (installedVersionCode != null && latestVersionCode != null) {
                if (allowDowngrade) latestVersionCode != installedVersionCode else latestVersionCode > installedVersionCode
            } else false
        }
        val cmp = compareVersions(latestVersion, installedVersion)
        if (cmp > 0) return true
        if (cmp < 0) return allowDowngrade
        return if (installedVersionCode != null && latestVersionCode != null) {
            if (allowDowngrade) latestVersionCode != installedVersionCode else latestVersionCode > installedVersionCode
        } else false
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun detectArchitecture(fileName: String): String {
        val lower = fileName.lowercase(Locale.US)
        return when {
            "arm64-v8a" in lower || "arm64_v8a" in lower || "arm64" in lower || "aarch64" in lower || "armv8" in lower || "arm-v8a" in lower || "v8a" in lower -> "arm64-v8a"
            "armeabi-v7a" in lower || "armeabi_v7a" in lower || "armv7" in lower || "arm-v7a" in lower || "arm32" in lower || "armeabi" in lower || "v7a" in lower -> "armeabi-v7a"
            "x86_64" in lower || "x86-64" in lower || "x64" in lower || "amd64" in lower -> "x86_64"
            Regex("""(?:^|[-_.])x86(?:[-_.]|$)""").containsMatchIn(lower) -> "x86"
            "universal" in lower || "all" in lower -> "universal"
            else -> "universal"
        }
    }

    fun detectPackageFormat(fileName: String): String {
        val lower = fileName.lowercase(Locale.US)
        return when {
            lower.endsWith(".xapk") -> "XAPK"
            lower.endsWith(".apkm") -> "APKM"
            lower.endsWith(".apks") -> "APKS"
            lower.endsWith(".zip") -> "ZIP"
            else -> "APK"
        }
    }

    fun isInstallableAsset(fileName: String): Boolean {
        val clean = fileName.substringBefore('?').substringBefore('#').trim().lowercase(Locale.US)
        if (clean.isBlank() || SOURCE_ARCHIVE_PATTERN.containsMatchIn(clean)) return false
        if ("source" in clean && clean.endsWith(".zip")) return false
        return clean.endsWith(".apk") ||
            clean.endsWith(".xapk") ||
            clean.endsWith(".apkm") ||
            clean.endsWith(".apks") ||
            (clean.endsWith(".zip") && ("apk" in clean || "split" in clean))
    }

    fun deviceAbis(): List<String> = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf("arm64-v8a") }

    fun isArchitectureCompatible(
        arch: String,
        preferredAbi: String = "auto",
        supportedDeviceAbis: List<String> = deviceAbis(),
    ): Boolean {
        if (arch == "universal") return true
        val targetAbis = if (preferredAbi != "auto" && preferredAbi.isNotBlank()) {
            listOf(preferredAbi)
        } else {
            supportedDeviceAbis
        }
        return arch in targetAbis
    }

    fun scoreAssetCompatibility(
        assetName: String,
        releaseKeyword: String,
        preferredAbi: String,
        supportedDeviceAbis: List<String> = deviceAbis(),
    ): Int {
        val lower = assetName.lowercase(Locale.US)
        if (!isInstallableAsset(assetName)) return Int.MIN_VALUE / 2
        var score = 0
        if (lower.endsWith(".apk")) score += 60
        else if (lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm")) score += 35
        if (releaseKeyword.isNotBlank() && releaseKeyword.lowercase(Locale.US) in lower) score += 25
        if ("foss" in lower) score += 10
        if ("debug" in lower || "unsigned" in lower) score -= 45

        val arch = detectArchitecture(assetName)
        val abis = if (preferredAbi != "auto" && preferredAbi.isNotBlank()) listOf(preferredAbi) else supportedDeviceAbis
        val abiIndex = abis.indexOf(arch)
        score += when {
            abiIndex == 0 -> 50
            abiIndex > 0 -> 35 - abiIndex * 5
            arch == "universal" -> 25
            else -> -120
        }
        return score
    }

    /**
     * Selects the best **compatible** installable asset without silently picking an unsupported CPU ABI
     * or a source archive.
     */
    fun selectBestAsset(
        assets: List<ReleaseAsset>,
        releaseKeyword: String = "",
        preferredAbi: String = "auto",
        lockedVariant: String? = null,
        supportedDeviceAbis: List<String> = deviceAbis(),
    ): ReleaseAsset? {
        val installable = assets.filter {
            isInstallableAsset(it.name.ifBlank { it.downloadUrl }) &&
                isArchitectureCompatible(it.architecture, preferredAbi, supportedDeviceAbis)
        }
        if (installable.isEmpty()) return null

        val variantPool = if (!lockedVariant.isNullOrBlank()) {
            installable.filter { it.name.contains(lockedVariant, ignoreCase = true) }.ifEmpty { installable }
        } else installable

        return variantPool.maxByOrNull { asset ->
            scoreAssetCompatibility(asset.name, releaseKeyword, preferredAbi, supportedDeviceAbis)
        }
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
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val pathParts = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }

            when {
                normalized.lowercase(Locale.US).endsWith(".apk") || normalized.lowercase(Locale.US).endsWith(".xapk") -> {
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
                    DetectedRepo(ForgeType.UNKNOWN.takeIf { host.isBlank() } ?: ForgeType.WEBSITE, normalized, name, host)
                }
            }
        } catch (_: Exception) {
            DetectedRepo(ForgeType.UNKNOWN, trimmed, trimmed.take(24))
        }
    }
}

typealias VersionComparator = VersionUtils
