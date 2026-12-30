package com.example.platform

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.domain.InstallState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object InstallStatusBus {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    fun emit(newState: InstallState) {
        _state.value = newState
    }

    fun reset() {
        _state.value = InstallState.Idle
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { pkg }

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                    InstallStatusBus.emit(InstallState.PendingUserAction(pkg))
                } else {
                    InstallStatusBus.emit(InstallState.Failed(pkg, "Confirmation dialog unavailable."))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                InstallStatusBus.emit(InstallState.Success(pkg, appName))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                InstallStatusBus.emit(InstallState.Failed(pkg, "Installation cancelled by user."))
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                InstallStatusBus.emit(
                    InstallState.Failed(
                        pkg,
                        "Signature conflict or downgrade rejected. Uninstall the conflicting copy signed by a different developer key before installing. ($message)",
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                InstallStatusBus.emit(
                    InstallState.Failed(
                        pkg,
                        "Incompatible APK for this device's CPU architecture (${android.os.Build.SUPPORTED_ABIS.joinToString()}) or Android version. Pick another variant. ($message)",
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                InstallStatusBus.emit(
                    InstallState.Failed(pkg, "Insufficient free storage to install $appName. Free up space and retry.")
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                InstallStatusBus.emit(
                    InstallState.Failed(pkg, "Corrupt APK or missing split APKs inside the archive. Re-download and retry. ($message)")
                )
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                InstallStatusBus.emit(
                    InstallState.Failed(pkg, "Installation was blocked by Android security policy or device admin. ($message)")
                )
            }
            else -> {
                InstallStatusBus.emit(
                    InstallState.Failed(
                        pkg,
                        message.ifBlank { "PackageInstaller returned status $status" },
                    )
                )
            }
        }
    }

    companion object {
        const val EXTRA_APP_NAME = "zenq_app_name"
    }
}

class AppInstaller(private val context: Context) {

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
    }

    suspend fun installFile(filePath: String, appName: String, packageName: String) = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) {
            InstallStatusBus.emit(InstallState.Failed(packageName, "Downloaded file not found on disk."))
            return@withContext
        }
        if (!canRequestPackageInstalls()) {
            InstallStatusBus.emit(
                InstallState.Failed(
                    packageName,
                    "Enable 'Install unknown apps' for ZENQ STORE in Android Settings to install packages.",
                )
            )
            return@withContext
        }

        InstallStatusBus.emit(InstallState.Installing(packageName, "Preparing installation session…"))
        var tempExtractDir: File? = null
        try {
            val lower = file.name.lowercase()
            val apkFiles: List<File> = if (
                lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm") || lower.endsWith(".zip")
            ) {
                tempExtractDir = File(context.cacheDir, "install_split_${System.currentTimeMillis()}").apply { mkdirs() }
                extractSplitApks(file, tempExtractDir)
            } else {
                listOf(file)
            }

            if (apkFiles.isEmpty()) {
                InstallStatusBus.emit(InstallState.Failed(packageName, "No installable APK entries found inside bundle."))
                return@withContext
            }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                if (packageName.isNotBlank()) setAppPackageName(packageName)
                setAppLabel(appName)
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                apkFiles.forEachIndexed { idx, apk ->
                    FileInputStream(apk).use { input ->
                        session.openWrite("split_$idx.apk", 0, apk.length()).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                            session.fsync(output)
                        }
                    }
                }
                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    putExtra(InstallResultReceiver.EXTRA_APP_NAME, appName)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else 0
                val pi = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            InstallStatusBus.emit(
                InstallState.Failed(packageName, e.localizedMessage ?: "Failed to create PackageInstaller session.")
            )
        } finally {
            tempExtractDir?.deleteRecursively()
        }
    }

    /**
     * Extracts .apk entries from split APK archives (.apks/.xapk/.apkm/.zip) with strict Zip Slip protection.
     */
    private fun extractSplitApks(archive: File, destDir: File): List<File> {
        val canonicalDest = destDir.canonicalFile
        val extracted = mutableListOf<File>()
        ZipInputStream(FileInputStream(archive)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val entryName = entry.name
                if (!entry.isDirectory && entryName.lowercase().endsWith(".apk")) {
                    val safeFileName = File(entryName).name
                    val outFile = File(canonicalDest, safeFileName).canonicalFile
                    if (!outFile.path.startsWith(canonicalDest.path + File.separator)) {
                        throw SecurityException("Blocked unsafe zip entry path: $entryName")
                    }
                    FileOutputStream(outFile).use { out -> zis.copyTo(out) }
                    extracted.add(outFile)
                }
                zis.closeEntry()
            }
        }
        return extracted
    }
}
