package com.example.data.selfupdate

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Validates a downloaded ZENQ STORE self-update APK before passing it to Android's package
 * installer:
 * 1. File exists, is non-empty, and is a valid ZIP archive containing AndroidManifest.xml.
 * 2. Package name matches the installed ZENQ STORE package (com.zenq.store).
 * 3. Archive versionCode is strictly greater than the installed versionCode.
 * 4. Signing certificate SHA-256 digest(s) are compatible with the currently installed app.
 */
class StoreApkValidator(private val context: Context) {

    fun validate(
        apkFile: File,
        expectedPackageName: String = context.packageName,
        installedVersionCode: Long = getInstalledVersionCode(context),
        installedCertDigestsOverride: Set<String>? = null,
    ): StoreApkValidationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return StoreApkValidationResult.Invalid("Downloaded update APK is missing or empty.")
        }

        if (!isValidApkZip(apkFile)) {
            return StoreApkValidationResult.Invalid(
                "Downloaded file is not a valid APK archive. Please try downloading again."
            )
        }

        val archiveInfo = readArchivePackageInfo(apkFile)
            ?: return StoreApkValidationResult.Invalid(
                "Could not read Android package metadata from the downloaded APK."
            )

        val archivePkg = archiveInfo.packageName.orEmpty()
        if (!archivePkg.equals(expectedPackageName, ignoreCase = false)) {
            return StoreApkValidationResult.Invalid(
                "Package mismatch: expected $expectedPackageName but downloaded APK is ${archivePkg.ifBlank { "unknown" }}."
            )
        }

        val archiveCode = extractVersionCode(archiveInfo)
        if (archiveCode <= installedVersionCode) {
            return StoreApkValidationResult.Invalid(
                "Update blocked: downloaded version code ($archiveCode) is not newer than installed ($installedVersionCode)."
            )
        }

        val installedCerts = installedCertDigestsOverride ?: readInstalledCertDigests(expectedPackageName)
        if (installedCerts.isNotEmpty()) {
            val archiveCerts = extractCertDigests(archiveInfo)
            if (archiveCerts.isEmpty()) {
                return StoreApkValidationResult.Invalid(
                    "Downloaded APK has no readable signing certificate. Installation blocked for safety."
                )
            }
            if (installedCerts.intersect(archiveCerts).isEmpty()) {
                return StoreApkValidationResult.Invalid(
                    "Signing certificate mismatch. The downloaded APK was signed with a different key and cannot safely update this installation."
                )
            }
        }

        return StoreApkValidationResult.Valid(
            packageName = archivePkg,
            versionName = archiveInfo.versionName.orEmpty(),
            versionCode = archiveCode,
            filePath = apkFile.absolutePath,
        )
    }

    /**
     * Pure certificate-compatibility check useful for deterministic JVM/Robolectric testing.
     */
    fun validateMetadata(
        expectedPackageName: String,
        archivePackageName: String,
        installedVersionCode: Long,
        archiveVersionCode: Long,
        installedCertDigests: Set<String>,
        archiveCertDigests: Set<String>,
        filePath: String,
        archiveVersionName: String = "",
    ): StoreApkValidationResult {
        if (!archivePackageName.equals(expectedPackageName, ignoreCase = false)) {
            return StoreApkValidationResult.Invalid(
                "Package mismatch: expected $expectedPackageName but downloaded APK is ${archivePackageName.ifBlank { "unknown" }}."
            )
        }
        if (archiveVersionCode <= installedVersionCode) {
            return StoreApkValidationResult.Invalid(
                "Update blocked: downloaded version code ($archiveVersionCode) is not newer than installed ($installedVersionCode)."
            )
        }
        if (installedCertDigests.isNotEmpty()) {
            if (archiveCertDigests.isEmpty() || installedCertDigests.intersect(archiveCertDigests).isEmpty()) {
                return StoreApkValidationResult.Invalid(
                    "Signing certificate mismatch. The downloaded APK was signed with a different key and cannot safely update this installation."
                )
            }
        }
        return StoreApkValidationResult.Valid(
            packageName = archivePackageName,
            versionName = archiveVersionName,
            versionCode = archiveVersionCode,
            filePath = filePath,
        )
    }

    fun isValidApkZip(apkFile: File): Boolean = runCatching {
        ZipFile(apkFile).use { zip ->
            zip.getEntry("AndroidManifest.xml") != null
        }
    }.getOrDefault(false)

    private fun readArchivePackageInfo(apkFile: File): PackageInfo? = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }
    }.getOrNull()

    private fun readInstalledCertDigests(packageName: String): Set<String> = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
        extractCertDigests(info)
    }.getOrDefault(emptySet())

    private fun extractCertDigests(info: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo == null) emptyArray()
            else if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: emptyArray()

        return rawSigs.mapNotNull { sig ->
            runCatching {
                val md = MessageDigest.getInstance("SHA-256")
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    companion object {
        fun getInstalledVersionCode(context: Context): Long = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            extractVersionCode(info)
        }.getOrDefault(com.example.branding.BrandConfig.VERSION_CODE.toLong())

        fun getInstalledVersionName(context: Context): String = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: com.example.branding.BrandConfig.VERSION_NAME

        fun extractVersionCode(info: PackageInfo): Long {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }
    }
}
