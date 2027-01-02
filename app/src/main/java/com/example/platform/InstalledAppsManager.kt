package com.example.platform

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.domain.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class InstalledAppsManager(private val context: Context) {

    suspend fun loadInstalledApps(
        includeSystem: Boolean = true,
        includePermissions: Boolean = false,
    ): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = if (includePermissions) PackageManager.GET_PERMISSIONS else 0
        val packages: List<PackageInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        }.getOrDefault(emptyList())

        packages.mapNotNull { pkg ->
            toInstalledAppInfo(pm, pkg)
        }.filter { includeSystem || !it.isSystemApp }
            .sortedBy { it.appName.lowercase() }
    }

    suspend fun loadInstalledPackageFast(packageName: String): InstalledAppInfo? = withContext(Dispatchers.IO) {
        if (packageName.isBlank()) return@withContext null
        val pm = context.packageManager
        val pkg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull() ?: return@withContext null
        toInstalledAppInfo(pm, pkg)
    }

    private fun toInstalledAppInfo(pm: PackageManager, pkg: PackageInfo): InstalledAppInfo? {
        val appInfo = pkg.applicationInfo ?: return null
        val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg.packageName)
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg.packageName)
            }
        }.getOrNull()
        val apkSize = runCatching { File(appInfo.sourceDir).length() }.getOrDefault(0L)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkg.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
        return InstalledAppInfo(
            packageName = pkg.packageName,
            appName = label,
            versionName = pkg.versionName.orEmpty(),
            versionCode = versionCode,
            isSystemApp = isSys,
            sourceDir = appInfo.sourceDir.orEmpty(),
            installerPackage = installer,
            apkSizeBytes = apkSize,
            requestedPermissions = pkg.requestedPermissions?.toList().orEmpty(),
            targetSdk = appInfo.targetSdkVersion,
            minSdk = minSdk,
            lastUpdateTime = pkg.lastUpdateTime,
        )
    }

    suspend fun extractApk(app: InstalledAppInfo): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(app.sourceDir)
            require(src.exists() && src.canRead()) { "APK file cannot be read on this device." }
            val exportsDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }
            val safeName = "${app.appName}_${app.versionName}".replace(Regex("[^A-Za-z0-9._\\-]"), "_")
            val dest = File(exportsDir, "$safeName.apk")
            src.copyTo(dest, overwrite = true)
            dest
        }
    }

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun openAppDetailsSettings(packageName: String) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun isPackageInstalled(packageName: String): Boolean {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isBlank()) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(cleanPkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(cleanPkg, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun requestUninstall(packageName: String): Result<Unit> {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing package name for uninstall."))
        }
        if (!isPackageInstalled(cleanPkg)) {
            return Result.failure(IllegalStateException("This app is not currently installed on your device."))
        }
        val intent = Intent(
            Intent.ACTION_DELETE,
            Uri.parse("package:$cleanPkg"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
        }
    }
}
