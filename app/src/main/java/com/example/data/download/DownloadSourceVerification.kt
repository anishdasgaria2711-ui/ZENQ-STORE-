package com.example.data.download

import com.example.core.store.SafeUrlValidator
import com.example.core.store.StoreSourceIds
import com.example.domain.VersionUtils
import com.example.platform.PackageCompatibilityChecker
import java.io.File
import java.net.URI
import java.util.Locale

enum class VerificationTrustStatus(val label: String, val shortLabel: String) {
    VERIFIED("Verified", "Verified"),
    SOURCE_AUTHENTICATED("Source Authenticated", "Authenticated"),
    CHECKSUM_UNAVAILABLE("Checksum Unavailable", "No Checksum"),
    SIGNATURE_UNVERIFIED("Signature Unverified", "Sig Unverified"),
    VERIFICATION_FAILED("Verification Failed", "Failed"),
    UNSUPPORTED("Unsupported", "Unsupported"),
}

data class PreDownloadVerificationResult(
    val canProceed: Boolean,
    val status: VerificationTrustStatus,
    val summary: String,
    val normalizedUrl: String,
    val expectedSha256: String = "",
    val allowedRedirectHosts: Set<String> = emptySet(),
)

data class PostDownloadVerificationResult(
    val canInstall: Boolean,
    val status: VerificationTrustStatus,
    val headline: String,
    val detail: String,
    val actualSha256: String = "",
    val archivePackageName: String = "",
    val archiveVersionCode: Long = 0L,
    val archiveCertSha256: String = "",
)

/**
 * Evaluates pre-download source authenticity and post-download cryptographic/package integrity.
 * Never promotes an unverified HTTP 200 download to "Verified" unless a real SHA-256 checksum
 * or signer verification passed cleanly.
 */
object DownloadSourceVerification {

    private val OFFICIAL_FORGE_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com",
        "gitlab.com",
        "codeberg.org",
    )

    private val FDROID_HOSTS = setOf(
        "f-droid.org",
        "www.f-droid.org",
        "ftp.f-droid.org",
        "plug-mirror.rcac.purdue.edu",
        "mirror.cyberbits.eu",
        "ftp.agdsn.de",
    )

    private val IZZY_HOSTS = setOf(
        "apt.izzysoft.de",
        "izzysoft.de",
    )

    private val GUARDIAN_HOSTS = setOf("guardianproject.info")
    private val MICROG_HOSTS = setOf("microg.org")
    private val DIVESTOS_HOSTS = setOf("divestos.org")

    fun allowedHostsForSource(sourceId: String, primaryUrl: String = ""): Set<String> {
        val base = when (sourceId) {
            StoreSourceIds.FDROID -> FDROID_HOSTS
            StoreSourceIds.IZZYONDROID -> IZZY_HOSTS
            StoreSourceIds.GUARDIAN_PROJECT -> GUARDIAN_HOSTS
            StoreSourceIds.MICROG -> MICROG_HOSTS
            StoreSourceIds.DIVESTOS -> DIVESTOS_HOSTS
            StoreSourceIds.OFFICIAL_DEV_RELEASES,
            StoreSourceIds.GITHUB,
            StoreSourceIds.GITLAB,
            StoreSourceIds.CODEBERG,
            StoreSourceIds.ORION_DATA,
            StoreSourceIds.REVANCED_MORPHE -> OFFICIAL_FORGE_HOSTS
            else -> emptySet()
        }.toMutableSet()

        val initialHost = extractHost(primaryUrl)
        if (initialHost.isNotBlank() && sourceId == StoreSourceIds.ORBIT_CUSTOM) {
            base.add(initialHost)
        }
        if (sourceId == StoreSourceIds.ORION_DATA || sourceId == StoreSourceIds.REVANCED_MORPHE) {
            if (initialHost.isNotBlank()) base.add(initialHost)
        }
        return base
    }

    fun verifyPreDownload(
        sourceId: String,
        downloadUrl: String,
        expectedPackageName: String = "",
        expectedSha256: String = "",
        expectedSignerSha256: String = "",
        fileFormat: String = "APK",
        externalHandoffOnly: Boolean = false,
        allowCleartextForTests: Boolean = false,
    ): PreDownloadVerificationResult {
        if (externalHandoffOnly ||
            sourceId in setOf(
                StoreSourceIds.APKMIRROR_RSS,
                StoreSourceIds.APKMIRROR,
                StoreSourceIds.APKPURE,
                StoreSourceIds.UPTODOWN,
                StoreSourceIds.OFFICIAL_DEVELOPER,
            )
        ) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.UNSUPPORTED,
                summary = "This source does not support direct APK downloads inside ZENQ STORE. Open the official web page in your browser.",
                normalizedUrl = "",
            )
        }

        val cleanUrl = SafeUrlValidator.sanitizeExternalUrl(downloadUrl).orEmpty()
        if (cleanUrl.isBlank()) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                summary = "Missing or malformed APK download URL.",
                normalizedUrl = "",
            )
        }

        val isHttps = cleanUrl.startsWith("https://", ignoreCase = true)
        val host = extractHost(cleanUrl)
        if (!isHttps && !(allowCleartextForTests && (host == "127.0.0.1" || host == "localhost"))) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                summary = "Blocked insecure non-HTTPS download URL ($host).",
                normalizedUrl = cleanUrl,
            )
        }

        if (expectedPackageName.isNotBlank() && SafeUrlValidator.sanitizePackageName(expectedPackageName) == null) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                summary = "Invalid target Android package ID: $expectedPackageName",
                normalizedUrl = cleanUrl,
            )
        }

        val allowedHosts = allowedHostsForSource(sourceId, cleanUrl)
        if (allowedHosts.isNotEmpty() && !isHostAuthorized(host, allowedHosts) && !(allowCleartextForTests && (host == "127.0.0.1" || host == "localhost"))) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                summary = "Download host \"$host\" is not authorized for source $sourceId.",
                normalizedUrl = cleanUrl,
                allowedRedirectHosts = allowedHosts,
            )
        }

        if (!VersionUtils.isInstallableAsset(cleanUrl) && !fileFormat.equals("APK", ignoreCase = true)) {
            return PreDownloadVerificationResult(
                canProceed = false,
                status = VerificationTrustStatus.UNSUPPORTED,
                summary = "Unsupported file format ($fileFormat). Expected an Android APK or bundle.",
                normalizedUrl = cleanUrl,
            )
        }

        val cleanSha = expectedSha256.trim().lowercase(Locale.US)
        val hasValidSha = cleanSha.matches(Regex("^[a-f0-9]{64}$"))
        val hasSigner = expectedSignerSha256.trim().isNotBlank()

        val initialStatus = when {
            hasValidSha -> VerificationTrustStatus.VERIFIED
            hasSigner || allowedHosts.isNotEmpty() -> VerificationTrustStatus.CHECKSUM_UNAVAILABLE
            else -> VerificationTrustStatus.SOURCE_AUTHENTICATED
        }
        val summary = when (initialStatus) {
            VerificationTrustStatus.VERIFIED -> "HTTPS & source domain verified; SHA-256 checksum will be enforced after download."
            VerificationTrustStatus.CHECKSUM_UNAVAILABLE -> "HTTPS source authenticated; upstream did not publish a separate SHA-256 checksum."
            VerificationTrustStatus.SOURCE_AUTHENTICATED -> "HTTPS source authenticated."
            else -> "Source ready."
        }
        return PreDownloadVerificationResult(
            canProceed = true,
            status = initialStatus,
            summary = summary,
            normalizedUrl = cleanUrl,
            expectedSha256 = if (hasValidSha) cleanSha else "",
            allowedRedirectHosts = allowedHosts,
        )
    }

    fun verifyPostDownload(
        file: File,
        sourceId: String,
        finalResolvedUrl: String = "",
        expectedPackageName: String = "",
        expectedVersionCode: Long = 0L,
        expectedSha256: String = "",
        actualSha256: String = "",
        expectedSignerSha256: String = "",
        archivePackageName: String = "",
        archiveVersionCode: Long = 0L,
        archiveCertSha256: String = "",
        allowCleartextForTests: Boolean = false,
    ): PostDownloadVerificationResult {
        if (!file.exists() || file.length() < 256L) {
            return PostDownloadVerificationResult(
                canInstall = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                detail = "Downloaded package is missing or empty.",
            )
        }

        if (finalResolvedUrl.isNotBlank()) {
            val finalHost = extractHost(finalResolvedUrl)
            val isHttps = finalResolvedUrl.startsWith("https://", ignoreCase = true)
            if (!isHttps && !(allowCleartextForTests && (finalHost == "127.0.0.1" || finalHost == "localhost"))) {
                return PostDownloadVerificationResult(
                    canInstall = false,
                    status = VerificationTrustStatus.VERIFICATION_FAILED,
                    headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                    detail = "Download redirected to an insecure HTTP URL ($finalHost).",
                )
            }
            val allowed = allowedHostsForSource(sourceId, finalResolvedUrl)
            if (allowed.isNotEmpty() && !isHostAuthorized(finalHost, allowed) && !(allowCleartextForTests && (finalHost == "127.0.0.1" || finalHost == "localhost"))) {
                return PostDownloadVerificationResult(
                    canInstall = false,
                    status = VerificationTrustStatus.VERIFICATION_FAILED,
                    headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                    detail = "Download redirected to an untrusted host: $finalHost.",
                )
            }
        }

        val cleanExpectedSha = expectedSha256.trim().lowercase(Locale.US)
        val cleanActualSha = actualSha256.trim().lowercase(Locale.US)
        if (cleanExpectedSha.isNotBlank()) {
            if (cleanActualSha.isBlank() || !cleanActualSha.equals(cleanExpectedSha, ignoreCase = true)) {
                return PostDownloadVerificationResult(
                    canInstall = false,
                    status = VerificationTrustStatus.VERIFICATION_FAILED,
                    headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                    detail = "SHA-256 checksum mismatch! Expected ${cleanExpectedSha.take(12)}…, got ${cleanActualSha.take(12)}….",
                    actualSha256 = cleanActualSha,
                )
            }
        }

        if (expectedPackageName.isNotBlank() &&
            archivePackageName.isNotBlank() &&
            !archivePackageName.equals(expectedPackageName, ignoreCase = false)
        ) {
            return PostDownloadVerificationResult(
                canInstall = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                detail = "Package ID mismatch: expected $expectedPackageName, got $archivePackageName.",
                actualSha256 = cleanActualSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveCertSha256 = archiveCertSha256,
            )
        }

        if (expectedVersionCode > 0L && archiveVersionCode > 0L && archiveVersionCode < expectedVersionCode) {
            return PostDownloadVerificationResult(
                canInstall = false,
                status = VerificationTrustStatus.VERIFICATION_FAILED,
                headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                detail = "APK versionCode ($archiveVersionCode) is older than expected ($expectedVersionCode).",
                actualSha256 = cleanActualSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveCertSha256 = archiveCertSha256,
            )
        }

        val cleanExpectedSigner = expectedSignerSha256.trim().lowercase(Locale.US)
        val cleanArchiveCert = archiveCertSha256.trim().lowercase(Locale.US)
        if (cleanExpectedSigner.isNotBlank()) {
            if (cleanArchiveCert.isBlank()) {
                return PostDownloadVerificationResult(
                    canInstall = true,
                    status = VerificationTrustStatus.SIGNATURE_UNVERIFIED,
                    headline = VerificationTrustStatus.SIGNATURE_UNVERIFIED.label,
                    detail = "APK signing certificate could not be extracted locally for comparison against expected repository signer.",
                    actualSha256 = cleanActualSha,
                    archivePackageName = archivePackageName,
                    archiveVersionCode = archiveVersionCode,
                )
            }
            if (!cleanArchiveCert.equals(cleanExpectedSigner, ignoreCase = true)) {
                return PostDownloadVerificationResult(
                    canInstall = false,
                    status = VerificationTrustStatus.VERIFICATION_FAILED,
                    headline = VerificationTrustStatus.VERIFICATION_FAILED.label,
                    detail = "APK signing certificate does not match the upstream repository signer.",
                    actualSha256 = cleanActualSha,
                    archivePackageName = archivePackageName,
                    archiveVersionCode = archiveVersionCode,
                    archiveCertSha256 = cleanArchiveCert,
                )
            }
        }

        val hasChecksumPass = cleanExpectedSha.isNotBlank() && cleanActualSha.equals(cleanExpectedSha, ignoreCase = true)
        val hasSignerPass = cleanExpectedSigner.isNotBlank() && cleanArchiveCert.equals(cleanExpectedSigner, ignoreCase = true)

        val finalStatus = when {
            hasChecksumPass -> VerificationTrustStatus.VERIFIED
            hasSignerPass -> VerificationTrustStatus.SOURCE_AUTHENTICATED
            cleanExpectedSha.isBlank() -> VerificationTrustStatus.CHECKSUM_UNAVAILABLE
            else -> VerificationTrustStatus.SOURCE_AUTHENTICATED
        }
        val detail = when (finalStatus) {
            VerificationTrustStatus.VERIFIED -> "SHA-256 checksum${if (hasSignerPass) ", signing certificate," else ""} and package identity verified."
            VerificationTrustStatus.SOURCE_AUTHENTICATED -> "Authenticated from official HTTPS source and package verified."
            VerificationTrustStatus.CHECKSUM_UNAVAILABLE -> "Downloaded over HTTPS; no separate SHA-256 digest was provided by source."
            else -> "Package validated."
        }
        return PostDownloadVerificationResult(
            canInstall = true,
            status = finalStatus,
            headline = finalStatus.label,
            detail = detail,
            actualSha256 = cleanActualSha,
            archivePackageName = archivePackageName,
            archiveVersionCode = archiveVersionCode,
            archiveCertSha256 = cleanArchiveCert,
        )
    }

    /**
     * Derives static listing verification trust indicator BEFORE download begins.
     */
    fun classifyListingTrust(
        sourceId: String,
        externalHandoffOnly: Boolean,
        expectedSha256: String,
        expectedSignerSha256: String = "",
    ): VerificationTrustStatus = when {
        externalHandoffOnly -> VerificationTrustStatus.UNSUPPORTED
        expectedSha256.trim().matches(Regex("^[a-fA-F0-9]{64}$")) -> VerificationTrustStatus.VERIFIED
        expectedSignerSha256.isNotBlank() || allowedHostsForSource(sourceId).isNotEmpty() -> VerificationTrustStatus.SOURCE_AUTHENTICATED
        else -> VerificationTrustStatus.CHECKSUM_UNAVAILABLE
    }

    fun extractHost(rawUrl: String): String = runCatching {
        URI(rawUrl.trim()).host.orEmpty().lowercase(Locale.US)
    }.getOrDefault("")

    fun isHostAuthorized(host: String, allowed: Set<String>): Boolean {
        if (host.isBlank()) return false
        val norm = host.lowercase(Locale.US)
        return allowed.any { allow ->
            norm == allow || norm.endsWith(".$allow")
        }
    }
}
