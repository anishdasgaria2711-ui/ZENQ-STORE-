package com.example.platform

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

enum class CompatibilityIssueCode {
    ARCHIVE_INVALID,
    PACKAGE_MISMATCH,
    SIGNATURE_MISMATCH,
    DOWNGRADE_BLOCKED,
    MIN_SDK_TOO_HIGH,
    ABI_MISMATCH,
    INSUFFICIENT_STORAGE,
}

enum class CompatibilitySeverity {
    BLOCKING,
    WARNING,
}

data class CompatibilityIssue(
    val code: CompatibilityIssueCode,
    val severity: CompatibilitySeverity,
    val message: String,
)

data class CompatibilityReport(
    val issues: List<CompatibilityIssue>,
) {
    val blockingIssues: List<CompatibilityIssue>
        get() = issues.filter { it.severity == CompatibilitySeverity.BLOCKING }

    val warnings: List<CompatibilityIssue>
        get() = issues.filter { it.severity == CompatibilitySeverity.WARNING }

    val isCompatible: Boolean
        get() = blockingIssues.isEmpty()

    val primaryBlockingMessage: String?
        get() = blockingIssues.firstOrNull()?.message
}

sealed interface PostInstallVerification {
    data class Verified(val packageName: String, val installedVersionCode: Long) : PostInstallVerification
    data class VersionMismatch(
        val packageName: String,
        val expectedVersionCode: Long,
        val actualVersionCode: Long,
    ) : PostInstallVerification
    data class NotInstalled(val packageName: String) : PostInstallVerification
}

/**
 * Pure, testable compatibility checks run before opening an Android PackageInstaller session
 * and after returning from the system installer to verify actual device state.
 */
object PackageCompatibilityChecker {

    const val STORAGE_SAFETY_MARGIN_BYTES = 16L * 1024L * 1024L

    fun verifyCompatibility(
        archivePackageName: String,
        expectedPackageName: String = "",
        archiveVersionCode: Long = 0L,
        installedVersionCode: Long? = null,
        archiveCertSha256: String = "",
        installedCertSha256: String = "",
        minSdk: Int = 0,
        deviceSdk: Int = Build.VERSION.SDK_INT,
        archiveAbis: Set<String> = emptySet(),
        deviceAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty(),
        requiredBytes: Long = 0L,
        availableBytes: Long = Long.MAX_VALUE,
        appLabel: String = archivePackageName,
    ): CompatibilityReport {
        val issues = mutableListOf<CompatibilityIssue>()
        val cleanArchivePkg = archivePackageName.trim()
        val cleanExpectedPkg = expectedPackageName.trim()

        if (cleanExpectedPkg.isNotBlank() &&
            cleanArchivePkg.isNotBlank() &&
            !cleanArchivePkg.equals(cleanExpectedPkg, ignoreCase = false)
        ) {
            issues.add(
                CompatibilityIssue(
                    code = CompatibilityIssueCode.PACKAGE_MISMATCH,
                    severity = CompatibilitySeverity.BLOCKING,
                    message = "Package mismatch: expected $cleanExpectedPkg, but the downloaded APK is $cleanArchivePkg. Installation blocked for safety.",
                )
            )
        }

        if (minSdk > 0 && deviceSdk > 0 && minSdk > deviceSdk) {
            issues.add(
                CompatibilityIssue(
                    code = CompatibilityIssueCode.MIN_SDK_TOO_HIGH,
                    severity = CompatibilitySeverity.BLOCKING,
                    message = "$appLabel requires Android API $minSdk or newer (this device is API $deviceSdk).",
                )
            )
        }

        if (archiveCertSha256.isNotBlank() &&
            installedCertSha256.isNotBlank() &&
            !archiveCertSha256.equals(installedCertSha256, ignoreCase = true)
        ) {
            issues.add(
                CompatibilityIssue(
                    code = CompatibilityIssueCode.SIGNATURE_MISMATCH,
                    severity = CompatibilitySeverity.BLOCKING,
                    message = "Signing certificate mismatch for $appLabel. The installed version was signed by a different key. Uninstall it first if you trust this source.",
                )
            )
        }

        if (installedVersionCode != null && archiveVersionCode > 0L && archiveVersionCode < installedVersionCode) {
            issues.add(
                CompatibilityIssue(
                    code = CompatibilityIssueCode.DOWNGRADE_BLOCKED,
                    severity = CompatibilitySeverity.BLOCKING,
                    message = "Cannot downgrade $appLabel (build $archiveVersionCode is older than installed build $installedVersionCode).",
                )
            )
        }

        if (archiveAbis.isNotEmpty() && deviceAbis.isNotEmpty()) {
            val normalizedDevice = deviceAbis.map { normalizeAbi(it) }.toSet()
            val normalizedArchive = archiveAbis.map { normalizeAbi(it) }.toSet()
            if (normalizedArchive.intersect(normalizedDevice).isEmpty()) {
                issues.add(
                    CompatibilityIssue(
                        code = CompatibilityIssueCode.ABI_MISMATCH,
                        severity = CompatibilitySeverity.BLOCKING,
                        message = "Incompatible CPU architecture for $appLabel. APK contains ${archiveAbis.sorted().joinToString()}, device supports ${deviceAbis.joinToString()}.",
                    )
                )
            }
        }

        val neededWithMargin = if (requiredBytes > 0L) {
            (requiredBytes * 2L) + STORAGE_SAFETY_MARGIN_BYTES
        } else 0L
        if (neededWithMargin > 0L && availableBytes in 0L until neededWithMargin) {
            issues.add(
                CompatibilityIssue(
                    code = CompatibilityIssueCode.INSUFFICIENT_STORAGE,
                    severity = CompatibilitySeverity.BLOCKING,
                    message = "Insufficient free storage to install $appLabel. Free up space and try again.",
                )
            )
        }

        return CompatibilityReport(issues)
    }

    fun verifyPostInstall(
        packageName: String,
        expectedVersionCode: Long,
        installedVersionCode: Long?,
    ): PostInstallVerification {
        if (installedVersionCode == null) {
            return PostInstallVerification.NotInstalled(packageName)
        }
        return if (expectedVersionCode <= 0L || installedVersionCode >= expectedVersionCode) {
            PostInstallVerification.Verified(packageName, installedVersionCode)
        } else {
            PostInstallVerification.VersionMismatch(
                packageName = packageName,
                expectedVersionCode = expectedVersionCode,
                actualVersionCode = installedVersionCode,
            )
        }
    }

    fun normalizeAbi(raw: String): String =
        raw.trim().lowercase(Locale.US).replace('_', '-')

    fun extractArchiveAbis(apkFile: File): Set<String> = runCatching {
        val abis = linkedSetOf<String>()
        ZipFile(apkFile).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val name = entries.nextElement().name
                if (name.startsWith("lib/") && name.endsWith(".so")) {
                    val parts = name.split('/')
                    if (parts.size >= 3 && parts[1].isNotBlank()) {
                        abis.add(parts[1])
                    }
                }
            }
        }
        abis
    }.getOrDefault(emptySet())

    fun readSigningCertSha256(packageInfo: PackageInfo?): String {
        if (packageInfo == null) return ""
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.let { info ->
                val sigs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures?.firstOrNull()?.toByteArray()
        } ?: return ""
        return runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(certBytes)
                .joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    fun readArchiveWithSignatures(context: Context, apkFile: File): PackageInfo? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    fun readInstalledWithSignatures(context: Context, packageName: String): PackageInfo? {
        if (packageName.isBlank()) return null
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    fun packageVersionCode(info: PackageInfo?): Long {
        if (info == null) return 0L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    fun availableStorageBytes(directory: File): Long = runCatching {
        val target = if (directory.exists()) directory else (directory.parentFile ?: directory)
        StatFs(target.absolutePath).availableBytes
    }.getOrDefault(Long.MAX_VALUE)
}
