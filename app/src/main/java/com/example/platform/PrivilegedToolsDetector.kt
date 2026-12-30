package com.example.platform

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.domain.InstallerMethod
import java.io.File

data class PrivilegedEnvironmentStatus(
    val shizukuInstalled: Boolean,
    val dhizukuInstalled: Boolean,
    val magiskInstalled: Boolean,
    val kernelSuInstalled: Boolean,
    val rootBinaryPresent: Boolean,
    val canInstallUnknownApps: Boolean,
)

class PrivilegedToolsDetector(private val context: Context) {

    fun inspect(): PrivilegedEnvironmentStatus {
        return PrivilegedEnvironmentStatus(
            shizukuInstalled = isPackageInstalled("moe.shizuku.privileged.api"),
            dhizukuInstalled = isPackageInstalled("com.rosan.dhizuku"),
            magiskInstalled = isPackageInstalled("com.topjohnwu.magisk"),
            kernelSuInstalled = isPackageInstalled("me.weishu.kernelsu"),
            rootBinaryPresent = hasSuBinary(),
            canInstallUnknownApps = AppInstaller(context).canRequestPackageInstalls(),
        )
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    private fun hasSuBinary(): Boolean {
        val paths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/data/local/bin/su",
        )
        return paths.any { runCatching { File(it).exists() }.getOrDefault(false) }
    }

    fun openDeveloperSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openAppOrFallback(pkg: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }

    fun methodAvailabilityNote(method: InstallerMethod, status: PrivilegedEnvironmentStatus): String {
        return when (method) {
            InstallerMethod.STANDARD -> if (status.canInstallUnknownApps) {
                "Ready — uses Android PackageInstaller prompt."
            } else {
                "Grant 'Install unknown apps' permission in Android Settings."
            }
            InstallerMethod.SHIZUKU -> if (status.shizukuInstalled) {
                "Shizuku detected. Open Shizuku to verify service & grant authorization."
            } else {
                "Shizuku not installed on this device. Install from GitHub to enable."
            }
            InstallerMethod.DHIZUKU -> if (status.dhizukuInstalled) {
                "Dhizuku detected. Ensure Device Owner permission is granted."
            } else {
                "Dhizuku not installed on this device."
            }
            InstallerMethod.WIRELESS_ADB -> "Requires Developer Options → Wireless Debugging pairing code."
        }
    }
}
