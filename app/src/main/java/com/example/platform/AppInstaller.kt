package com.example.platform

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.domain.InstallState
import com.example.domain.VersionUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

object InstallStatusBus {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    @Volatile
    var pendingConfirmIntent: Intent? = null
        private set

    private val autoLaunchConsumed = AtomicBoolean(false)

    fun emit(newState: InstallState) {
        _state.value = newState
    }

    fun setPendingConfirmIntent(intent: Intent?) {
        pendingConfirmIntent = intent
        autoLaunchConsumed.set(false)
    }

    fun consumeAutoLaunchConfirmIntent(): Intent? {
        val current = pendingConfirmIntent ?: return null
        return if (autoLaunchConsumed.compareAndSet(false, true)) current else null
    }

    fun consumePendingConfirmIntent(): Intent? {
        val current = pendingConfirmIntent
        pendingConfirmIntent = null
        autoLaunchConsumed.set(true)
        return current
    }

    fun peekPendingConfirmIntent(): Intent? = pendingConfirmIntent

    fun reset() {
        pendingConfirmIntent = null
        autoLaunchConsumed.set(false)
        _state.value = InstallState.Idle
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { pkg }
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        val isSingleApk = filePath.isNotBlank() && filePath.lowercase(Locale.US).endsWith(".apk")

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
                    // Store once and let foreground MainActivity's LaunchedEffect launch it cleanly
                    // (eliminates double-startActivity races & BAL rejections on Android 12-16).
                    InstallStatusBus.setPendingConfirmIntent(confirmIntent)
                    InstallStatusBus.emit(
                        InstallState.PendingUserAction(
                            packageName = pkg,
                            appName = appName,
                            canLaunchConfirm = true,
                        )
                    )
                } else {
                    InstallStatusBus.emit(
                        InstallState.Failed(
                            packageName = pkg,
                            reason = "System install confirmation dialog was unavailable.",
                            appName = appName,
                            filePath = filePath,
                            canTrySystemInstaller = isSingleApk,
                        )
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(InstallState.Success(pkg, appName))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Installation cancelled.",
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Signature conflict or downgrade rejected. Uninstall the existing version signed by a different key before installing. ${message.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()}".trim(),
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = false,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Incompatible APK for this device's CPU (${Build.SUPPORTED_ABIS.joinToString()}) or Android version. Pick another variant. ${message.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()}".trim(),
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Insufficient free storage to install $appName. Free up space and retry.",
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = false,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Invalid APK or missing split APKs inside the archive. Try re-downloading or using the system installer. ${message.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()}".trim(),
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Installation was blocked by Android security policy or device UI restrictions. You can try the system installer below. ${message.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()}".trim(),
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            }
            else -> {
                InstallStatusBus.setPendingConfirmIntent(null)
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = message.ifBlank { "PackageInstaller returned status $status" },
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            }
        }
    }

    companion object {
        const val EXTRA_APP_NAME = "zenq_app_name"
        const val EXTRA_FILE_PATH = "zenq_file_path"
    }
}

class AppInstaller(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val installMutex = Mutex()
    private val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeCallback: PackageInstaller.SessionCallback? = null

    @Volatile
    private var activeInstallPath: String? = null

    @Volatile
    private var currentSessionId: Int = -1

    @Volatile
    private var watchdogJob: Job? = null

    fun cancelActiveInstall() {
        watchdogJob?.cancel()
        watchdogJob = null
        activeInstallPath = null
        val sid = currentSessionId
        currentSessionId = -1
        val installer = context.packageManager.packageInstaller
        if (sid != -1) {
            runCatching { installer.abandonSession(sid) }
        }
        unregisterProgressCallback(installer)
        InstallStatusBus.reset()
    }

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

    fun installViaSystemIntent(filePath: String, appName: String, packageName: String): Boolean {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) {
            InstallStatusBus.emit(
                InstallState.Failed(
                    packageName = packageName,
                    reason = "APK file not found on disk. Please re-download.",
                    appName = appName,
                )
            )
            return false
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            InstallStatusBus.reset()
            true
        }.onFailure { e ->
            InstallStatusBus.emit(
                InstallState.Failed(
                    packageName = packageName,
                    reason = e.localizedMessage ?: "Unable to launch system installer.",
                    appName = appName,
                    filePath = filePath,
                    canTrySystemInstaller = false,
                )
            )
        }.getOrDefault(false)
    }

    suspend fun installFile(filePath: String, appName: String, packageName: String) = withContext(Dispatchers.IO) {
        val file = File(filePath)
        val isSingleApk = file.name.lowercase(Locale.US).endsWith(".apk")
        if (!file.exists() || !file.canRead() || file.length() < 256L) {
            InstallStatusBus.emit(
                InstallState.Failed(
                    packageName = packageName,
                    reason = "Downloaded file is missing or incomplete. Please re-download.",
                    appName = appName,
                )
            )
            return@withContext
        }
        if (!canRequestPackageInstalls()) {
            InstallStatusBus.emit(
                InstallState.Failed(
                    packageName = packageName,
                    reason = "Enable 'Install unknown apps' for ZENQ STORE in Android Settings to install packages.",
                    appName = appName,
                    filePath = filePath,
                    canTrySystemInstaller = isSingleApk,
                )
            )
            return@withContext
        }

        // Ignore duplicate rapid taps while the exact same file is actively staging.
        if (activeInstallPath == filePath && installMutex.isLocked) {
            val current = InstallStatusBus.state.value
            if (current is InstallState.PendingUserAction) {
                InstallStatusBus.peekPendingConfirmIntent()?.let { pending ->
                    runCatching { context.startActivity(pending) }
                }
            }
            return@withContext
        }

        installMutex.withLock {
            watchdogJob?.cancel()
            watchdogJob = null
            activeInstallPath = filePath
            InstallStatusBus.setPendingConfirmIntent(null)
            InstallStatusBus.emit(
                InstallState.Installing(
                    packageName = packageName,
                    appName = appName,
                    message = "Preparing package…",
                    progress = -1f,
                    stageLabel = "Preparing",
                    filePath = if (isSingleApk) filePath else "",
                )
            )

            var tempExtractDir: File? = null
            var createdSessionId: Int = -1
            val installer = context.packageManager.packageInstaller
            try {
                // Clean up any stale uncommitted sessions from prior interrupted installs.
                runCatching {
                    installer.mySessions.forEach { info ->
                        if (!info.isCommitted) {
                            installer.abandonSession(info.sessionId)
                        }
                    }
                }

                val lower = file.name.lowercase(Locale.US)
                val isBundle = lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm") || lower.endsWith(".zip")
                val apkFiles: List<File> = if (isBundle) {
                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = packageName,
                            appName = appName,
                            message = "Extracting split APK bundle…",
                            progress = 0.05f,
                            stageLabel = "Extracting",
                        )
                    )
                    tempExtractDir = File(context.cacheDir, "install_split_${System.currentTimeMillis()}").apply { mkdirs() }
                    extractSplitApks(file, tempExtractDir, appName, packageName)
                } else {
                    listOf(file)
                }

                if (apkFiles.isEmpty()) {
                    InstallStatusBus.emit(
                        InstallState.Failed(
                            packageName = packageName,
                            reason = "No installable APK entries found inside bundle.",
                            appName = appName,
                            filePath = filePath,
                            canTrySystemInstaller = false,
                        )
                    )
                    return@withLock
                }

                // Inspect actual APK metadata so we NEVER pass a mismatched catalogue packageName
                // to PackageInstaller.SessionParams.setAppPackageName() (which causes STATUS_FAILURE_INVALID).
                val primaryApk = selectBaseApk(apkFiles)
                val archiveInfo = readPackageArchiveInfo(primaryApk)
                if (!isBundle && archiveInfo == null && !hasManifestEntry(primaryApk)) {
                    InstallStatusBus.emit(
                        InstallState.Failed(
                            packageName = packageName,
                            reason = "Downloaded APK is corrupt or incomplete (not a valid Android package). Please delete and re-download.",
                            appName = appName,
                            filePath = filePath,
                            canTrySystemInstaller = false,
                        )
                    )
                    return@withLock
                }

                if (archiveInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val minSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 0
                    if (minSdk > Build.VERSION.SDK_INT) {
                        InstallStatusBus.emit(
                            InstallState.Failed(
                                packageName = archiveInfo.packageName.orEmpty().ifBlank { packageName },
                                reason = "$appName requires Android API $minSdk or newer (this device is API ${Build.VERSION.SDK_INT}).",
                                appName = appName,
                                filePath = filePath,
                                canTrySystemInstaller = false,
                            )
                        )
                        return@withLock
                    }
                }

                val verifiedPkgName = archiveInfo?.packageName?.takeIf { it.isNotBlank() }.orEmpty()
                val effectivePkgName = verifiedPkgName.ifBlank { packageName }
                val totalBytes = apkFiles.sumOf { it.length() }.coerceAtLeast(1L)
                val isUpdatingExisting = effectivePkgName.isNotBlank() && isPackageInstalled(effectivePkgName)

                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    // Only pin package name when confirmed directly from the APK's own manifest!
                    if (verifiedPkgName.isNotBlank()) {
                        setAppPackageName(verifiedPkgName)
                    }
                    setAppLabel(appName)
                    setSize(totalBytes)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setInstallReason(PackageManager.INSTALL_REASON_USER)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // Updates to apps owned by ZENQ STORE skip redundant confirmation prompts automatically;
                        // if not eligible, Android safely sends STATUS_PENDING_USER_ACTION.
                        setRequireUserAction(
                            if (isUpdatingExisting) {
                                PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                            } else {
                                PackageInstaller.SessionParams.USER_ACTION_REQUIRED
                            }
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        setRequestUpdateOwnership(true)
                    }
                }

                createdSessionId = installer.createSession(params)
                val activeSessionId = createdSessionId
                currentSessionId = activeSessionId
                registerProgressCallback(
                    installer = installer,
                    sessionId = activeSessionId,
                    packageName = effectivePkgName,
                    appName = appName,
                    filePath = if (isSingleApk) filePath else "",
                )

                var copiedTotal = 0L
                var lastEmitTime = 0L
                installer.openSession(activeSessionId).use { session ->
                    val buffer = ByteArray(512 * 1024)
                    apkFiles.forEachIndexed { idx, apk ->
                        val safeEntryName = apk.name.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                            .ifBlank { "split_$idx.apk" }
                            .let { if (it.lowercase(Locale.US).endsWith(".apk")) it else "$it.apk" }
                        val writeName = if (apk == primaryApk) "base.apk" else "${idx}_$safeEntryName"
                        FileInputStream(apk).use { input ->
                            session.openWrite(writeName, 0, apk.length()).use { output ->
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    copiedTotal += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitTime >= 220L || copiedTotal == totalBytes) {
                                        lastEmitTime = now
                                        val copyProgress = (copiedTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                        val pct = (copyProgress * 100f).toInt()
                                        InstallStatusBus.emit(
                                            InstallState.Installing(
                                                packageName = effectivePkgName,
                                                appName = appName,
                                                message = "Staging package… $pct% (${VersionUtils.formatBytes(copiedTotal)} / ${VersionUtils.formatBytes(totalBytes)})",
                                                progress = copyProgress * 0.85f,
                                                stageLabel = "Staging ($pct%)",
                                                filePath = if (isSingleApk) filePath else "",
                                            )
                                        )
                                    }
                                }
                                session.fsync(output)
                            }
                        }
                    }

                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = effectivePkgName,
                            appName = appName,
                            message = "Finalizing with Android PackageInstaller…",
                            progress = 0.90f,
                            stageLabel = "Finalizing",
                            filePath = if (isSingleApk) filePath else "",
                        )
                    )

                    val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                        setPackage(context.packageName)
                        putExtra(InstallResultReceiver.EXTRA_APP_NAME, appName)
                        putExtra(InstallResultReceiver.EXTRA_FILE_PATH, filePath)
                        putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, effectivePkgName)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else 0
                    val pi = PendingIntent.getBroadcast(context, activeSessionId, callbackIntent, flags)
                    session.commit(pi.intentSender)
                }

                startCommitWatchdog(
                    sessionId = activeSessionId,
                    packageName = effectivePkgName,
                    appName = appName,
                    filePath = filePath,
                    isSingleApk = isSingleApk,
                )
            } catch (e: Exception) {
                watchdogJob?.cancel()
                watchdogJob = null
                if (createdSessionId != -1) {
                    runCatching { installer.abandonSession(createdSessionId) }
                    if (currentSessionId == createdSessionId) currentSessionId = -1
                    unregisterProgressCallback(installer)
                }
                InstallStatusBus.emit(
                    InstallState.Failed(
                        packageName = packageName,
                        reason = e.localizedMessage ?: "Failed to create PackageInstaller session.",
                        appName = appName,
                        filePath = filePath,
                        canTrySystemInstaller = isSingleApk,
                    )
                )
            } finally {
                activeInstallPath = null
                tempExtractDir?.deleteRecursively()
            }
        }
    }

    private fun startCommitWatchdog(
        sessionId: Int,
        packageName: String,
        appName: String,
        filePath: String,
        isSingleApk: Boolean,
    ) {
        watchdogJob?.cancel()
        watchdogJob = watchdogScope.launch {
            delay(3_500L)
            if (currentSessionId != sessionId) return@launch
            val current = InstallStatusBus.state.value
            if (current is InstallState.Installing && isSingleApk) {
                InstallStatusBus.emit(
                    current.copy(
                        message = "PackageInstaller is taking longer than usual. You can continue waiting or tap System Installer for immediate installation.",
                        filePath = filePath,
                        canTrySystemInstaller = true,
                    )
                )
            }
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)

    private fun registerProgressCallback(
        installer: PackageInstaller,
        sessionId: Int,
        packageName: String,
        appName: String,
        filePath: String,
    ) {
        unregisterProgressCallback(installer)
        val sessionActivated = AtomicBoolean(false)
        val callback = object : PackageInstaller.SessionCallback() {
            override fun onCreated(id: Int) = Unit
            override fun onBadgingChanged(id: Int) = Unit
            override fun onActiveChanged(id: Int, active: Boolean) {
                if (id == sessionId && active) {
                    sessionActivated.set(true)
                }
            }
            override fun onProgressChanged(id: Int, progress: Float) {
                if (id != sessionId) return
                val clamped = progress.coerceIn(0f, 1f)
                val current = InstallStatusBus.state.value
                if (current is InstallState.Success || current is InstallState.Failed || current is InstallState.Idle) return
                // Never overwrite PendingUserAction while waiting on the user's install confirmation tap
                if (current is InstallState.PendingUserAction && !sessionActivated.get() && clamped < 0.85f) {
                    return
                }
                // Keep progress monotonically advancing after 90% staging so bar never jumps back to 0%
                val mappedProgress = (0.90f + clamped * 0.10f).coerceIn(0.90f, 0.99f)
                val pct = (mappedProgress * 100f).toInt()
                InstallStatusBus.emit(
                    InstallState.Installing(
                        packageName = packageName,
                        appName = appName,
                        message = "Installing on device… $pct%",
                        progress = mappedProgress,
                        stageLabel = "Installing ($pct%)",
                        filePath = filePath,
                        canTrySystemInstaller = (current as? InstallState.Installing)?.canTrySystemInstaller ?: false,
                    )
                )
            }

            override fun onFinished(id: Int, success: Boolean) {
                if (id == sessionId) {
                    watchdogJob?.cancel()
                    watchdogJob = null
                    if (currentSessionId == sessionId) currentSessionId = -1
                    unregisterProgressCallback(installer)
                }
            }
        }
        activeCallback = callback
        mainHandler.post {
            runCatching { installer.registerSessionCallback(callback) }
        }
    }

    private fun unregisterProgressCallback(installer: PackageInstaller) {
        val cb = activeCallback ?: return
        activeCallback = null
        mainHandler.post {
            runCatching { installer.unregisterSessionCallback(cb) }
        }
    }

    private fun readPackageArchiveInfo(apk: File): PackageInfo? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apk.absolutePath, 0)
        }
    }.getOrNull()

    private fun hasManifestEntry(apk: File): Boolean = runCatching {
        ZipFile(apk).use { zf -> zf.getEntry("AndroidManifest.xml") != null }
    }.getOrDefault(false)

    private fun selectBaseApk(apkFiles: List<File>): File {
        if (apkFiles.size == 1) return apkFiles.first()
        return apkFiles.firstOrNull { it.name.equals("base.apk", ignoreCase = true) }
            ?: apkFiles.firstOrNull { !it.name.startsWith("split_config", ignoreCase = true) && !it.name.startsWith("config.", ignoreCase = true) }
            ?: apkFiles.maxByOrNull { it.length() }
            ?: apkFiles.first()
    }

    /**
     * Extracts compatible .apk entries from split APK archives (.apks/.xapk/.apkm/.zip)
     * with strict Zip Slip protection and ABI filtering so conflicting CPU splits aren't installed together.
     */
    private fun extractSplitApks(
        archive: File,
        destDir: File,
        appName: String,
        packageName: String,
    ): List<File> {
        val canonicalDest = destDir.canonicalFile
        val allExtracted = mutableListOf<File>()
        val zipBuffer = ByteArray(256 * 1024)
        ZipInputStream(FileInputStream(archive)).use { zis ->
            var count = 0
            while (true) {
                val entry = zis.nextEntry ?: break
                val entryName = entry.name
                if (!entry.isDirectory && entryName.lowercase(Locale.US).endsWith(".apk")) {
                    val safeFileName = File(entryName).name
                    val outFile = File(canonicalDest, safeFileName).canonicalFile
                    if (!outFile.path.startsWith(canonicalDest.path + File.separator)) {
                        throw SecurityException("Blocked unsafe zip entry path: $entryName")
                    }
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            val n = zis.read(zipBuffer)
                            if (n <= 0) break
                            out.write(zipBuffer, 0, n)
                        }
                    }
                    allExtracted.add(outFile)
                    count++
                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = packageName,
                            appName = appName,
                            message = "Extracted $count split APK${if (count == 1) "" else "s"}…",
                            progress = 0.08f,
                            stageLabel = "Extracting",
                        )
                    )
                }
                zis.closeEntry()
            }
        }
        if (allExtracted.size <= 1) return allExtracted

        val deviceAbis = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf("arm64-v8a") }
        val abiSplitRegex = Regex("""(?:config\.|split_config\.)(arm64_v8a|arm64-v8a|armeabi_v7a|armeabi-v7a|armeabi|x86_64|x86-64|x86)(?:\.|$)""", RegexOption.IGNORE_CASE)
        val nonAbiSplits = mutableListOf<File>()
        val abiSplits = mutableListOf<Pair<String, File>>()

        for (apk in allExtracted) {
            val match = abiSplitRegex.find(apk.name.lowercase(Locale.US))
            if (match == null) {
                nonAbiSplits.add(apk)
            } else {
                val normalizedAbi = match.groupValues[1].replace('_', '-')
                abiSplits.add(normalizedAbi to apk)
            }
        }
        if (abiSplits.isEmpty()) return allExtracted

        val chosenAbi = deviceAbis.firstOrNull { devAbi ->
            abiSplits.any { it.first.equals(devAbi, ignoreCase = true) }
        }
        val selectedAbiFiles = if (chosenAbi != null) {
            abiSplits.filter { it.first.equals(chosenAbi, ignoreCase = true) }.map { it.second }
        } else {
            // Keep all if none match explicitly so PackageInstaller reports exact ABI incompatibility
            abiSplits.map { it.second }
        }
        return nonAbiSplits + selectedAbiFiles
    }
}
