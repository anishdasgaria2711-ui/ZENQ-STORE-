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
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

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

        // Ignore duplicate rapid taps while the exact same file is actively staging or awaiting confirmation.
        if (activeInstallPath == filePath && installMutex.isLocked) {
            return@withContext
        }
        val currentState = InstallStatusBus.state.value
        if (currentState is InstallState.PendingUserAction &&
            packageName.isNotBlank() &&
            currentState.packageName == packageName
        ) {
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

            var tempBaseFile: File? = null
            var bundleZip: ZipFile? = null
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

                var archiveInfo: PackageInfo? = null
                var verifiedPkgName = ""
                var effectivePkgName = packageName
                var totalBytes = file.length().coerceAtLeast(1L)
                var selectedBundleEntries: List<ZipEntry> = emptyList()
                var baseBundleEntry: ZipEntry? = null

                if (isBundle) {
                    val openedZip = ZipFile(file)
                    bundleZip = openedZip
                    selectedBundleEntries = selectCompatibleBundleEntries(openedZip)
                    if (selectedBundleEntries.isEmpty()) {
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
                    baseBundleEntry = selectBaseEntry(selectedBundleEntries)
                    val baseOut = File(context.cacheDir, "zenq_base_${System.currentTimeMillis()}.apk")
                    tempBaseFile = baseOut
                    openedZip.getInputStream(baseBundleEntry).use { ins ->
                        FileOutputStream(baseOut).use { out ->
                            ins.copyTo(out, bufferSize = 512 * 1024)
                        }
                    }
                    archiveInfo = readPackageArchiveInfo(baseOut)
                    val knownEntrySum = selectedBundleEntries.sumOf { entry ->
                        if (entry === baseBundleEntry) baseOut.length()
                        else entry.size.coerceAtLeast(0L)
                    }
                    totalBytes = if (selectedBundleEntries.all { it === baseBundleEntry || it.size >= 0L }) {
                        knownEntrySum.coerceAtLeast(1L)
                    } else {
                        maxOf(baseOut.length(), file.length()).coerceAtLeast(1L)
                    }
                } else {
                    archiveInfo = readPackageArchiveInfo(file)
                    if (archiveInfo == null && !hasManifestEntry(file)) {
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
                }

                // Run pre-install compatibility & safety checks before opening a PackageInstaller session
                val compatibilityTargetFile = tempBaseFile ?: file
                val resolvedArchiveInfo = archiveInfo ?: PackageCompatibilityChecker.readArchiveWithSignatures(context, compatibilityTargetFile)
                val archivePkg = resolvedArchiveInfo?.packageName?.takeIf { it.isNotBlank() }.orEmpty()
                val archiveWithSigs = PackageCompatibilityChecker.readArchiveWithSignatures(context, compatibilityTargetFile) ?: resolvedArchiveInfo
                val installedInfo = if (archivePkg.isNotBlank()) {
                    PackageCompatibilityChecker.readInstalledWithSignatures(context, archivePkg)
                } else null
                val archiveAbis = if (!isBundle) {
                    PackageCompatibilityChecker.extractArchiveAbis(compatibilityTargetFile)
                } else emptySet()
                val compatReport = PackageCompatibilityChecker.verifyCompatibility(
                    archivePackageName = archivePkg,
                    expectedPackageName = packageName,
                    archiveVersionCode = PackageCompatibilityChecker.packageVersionCode(archiveWithSigs),
                    installedVersionCode = installedInfo?.let { PackageCompatibilityChecker.packageVersionCode(it) },
                    archiveCertSha256 = PackageCompatibilityChecker.readSigningCertSha256(archiveWithSigs),
                    installedCertSha256 = PackageCompatibilityChecker.readSigningCertSha256(installedInfo),
                    minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        archiveWithSigs?.applicationInfo?.minSdkVersion ?: 0
                    } else 0,
                    deviceSdk = Build.VERSION.SDK_INT,
                    archiveAbis = archiveAbis,
                    deviceAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
                    requiredBytes = totalBytes,
                    availableBytes = PackageCompatibilityChecker.availableStorageBytes(context.filesDir),
                    appLabel = appName,
                )
                if (!compatReport.isCompatible) {
                    val primaryIssue = compatReport.blockingIssues.first()
                    val allowSystemFallback = primaryIssue.code == CompatibilityIssueCode.ABI_MISMATCH && isSingleApk
                    InstallStatusBus.emit(
                        InstallState.Failed(
                            packageName = archivePkg.ifBlank { packageName },
                            reason = primaryIssue.message,
                            appName = appName,
                            filePath = filePath,
                            canTrySystemInstaller = allowSystemFallback,
                        )
                    )
                    return@withLock
                }

                verifiedPkgName = archivePkg
                effectivePkgName = verifiedPkgName.ifBlank { packageName }
                val canAutoUpdate = effectivePkgName.isNotBlank() && canUpdateWithoutUserAction(effectivePkgName)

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
                        // Only request USER_ACTION_NOT_REQUIRED when ZENQ STORE is the verified installer/update owner;
                        // otherwise request confirmation upfront to avoid OEM PackageInstaller stalls.
                        setRequireUserAction(
                            if (canAutoUpdate) {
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
                val buffer = ByteArray(2 * 1024 * 1024)

                fun emitStagingProgress(force: Boolean = false) {
                    val now = System.currentTimeMillis()
                    if (!force && now - lastEmitTime < 180L) return
                    lastEmitTime = now
                    val copyProgress = (copiedTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val pct = (copyProgress * 100f).toInt()
                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = effectivePkgName,
                            appName = appName,
                            message = "Staging package… $pct% (${VersionUtils.formatBytes(copiedTotal)} / ${VersionUtils.formatBytes(totalBytes)})",
                            progress = copyProgress * 0.88f,
                            stageLabel = "Staging ($pct%)",
                            filePath = if (isSingleApk) filePath else "",
                        )
                    )
                }

                installer.openSession(activeSessionId).use { session ->
                    if (!isBundle) {
                        FileInputStream(file).use { input ->
                            session.openWrite("base.apk", 0, file.length()).use { output ->
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    copiedTotal += read
                                    emitStagingProgress(force = copiedTotal >= totalBytes)
                                }
                                output.flush()
                            }
                        }
                    } else {
                        val zf = bundleZip!!
                        val baseEntry = baseBundleEntry!!
                        val baseFile = tempBaseFile!!
                        // Stream base.apk first, then compatible split entries directly from ZipFile (zero temp files)
                        FileInputStream(baseFile).use { input ->
                            session.openWrite("base.apk", 0, baseFile.length()).use { output ->
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    copiedTotal += read
                                    emitStagingProgress()
                                }
                                output.flush()
                            }
                        }
                        val extraEntries = selectedBundleEntries.filterNot { it === baseEntry }
                        extraEntries.forEachIndexed { idx, entry ->
                            val rawLeaf = File(entry.name).name.replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                                .ifBlank { "split_$idx.apk" }
                                .let { if (it.lowercase(Locale.US).endsWith(".apk")) it else "$it.apk" }
                            val writeName = "${idx + 1}_$rawLeaf"
                            val expectedLen = if (entry.size > 0L) entry.size else -1L
                            zf.getInputStream(entry).use { input ->
                                session.openWrite(writeName, 0, expectedLen).use { output ->
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        output.write(buffer, 0, read)
                                        copiedTotal += read
                                        emitStagingProgress()
                                    }
                                    output.flush()
                                }
                            }
                        }
                        emitStagingProgress(force = true)
                    }

                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = effectivePkgName,
                            appName = appName,
                            message = "Finalizing with Android PackageInstaller…",
                            progress = 0.92f,
                            stageLabel = "Finalizing",
                            filePath = if (isSingleApk) filePath else "",
                            canTrySystemInstaller = isSingleApk,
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
                runCatching { bundleZip?.close() }
                runCatching { tempBaseFile?.delete() }
            }
        }
    }

    private fun startCommitWatchdog(
        sessionId: Int,
        filePath: String,
        isSingleApk: Boolean,
    ) {
        watchdogJob?.cancel()
        watchdogJob = watchdogScope.launch {
            delay(4_500L)
            if (currentSessionId != sessionId) return@launch
            val current = InstallStatusBus.state.value
            if (current is InstallState.Installing && isSingleApk) {
                InstallStatusBus.emit(
                    current.copy(
                        message = "Waiting on Android PackageInstaller… Tap System Installer below if needed.",
                        filePath = filePath,
                        canTrySystemInstaller = true,
                    )
                )
            }
        }
    }

    fun canUpdateWithoutUserAction(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            val pm = context.packageManager
            val installerPkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val srcInfo = pm.getInstallSourceInfo(packageName)
                val ownerPkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    srcInfo.updateOwnerPackageName
                } else null
                ownerPkg ?: srcInfo.installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
            installerPkg == context.packageName
        }.getOrDefault(false)
    }

    fun verifyInstalledVersion(packageName: String, expectedVersionCode: Long): PostInstallVerification {
        val installed = PackageCompatibilityChecker.readInstalledWithSignatures(context, packageName)
        val versionCode = installed?.let { PackageCompatibilityChecker.packageVersionCode(it) }
        return PackageCompatibilityChecker.verifyPostInstall(
            packageName = packageName,
            expectedVersionCode = expectedVersionCode,
            installedVersionCode = versionCode,
        )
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
                        canTrySystemInstaller = (current as? InstallState.Installing)?.canTrySystemInstaller ?: filePath.isNotBlank(),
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

    private fun selectBaseEntry(entries: List<ZipEntry>): ZipEntry {
        if (entries.size == 1) return entries.first()
        return entries.firstOrNull { File(it.name).name.equals("base.apk", ignoreCase = true) }
            ?: entries.firstOrNull {
                val leaf = File(it.name).name.lowercase(Locale.US)
                !leaf.startsWith("split_config") && !leaf.startsWith("config.")
            }
            ?: entries.maxByOrNull { it.size }
            ?: entries.first()
    }

    /**
     * Inspects a split APK bundle central directory and selects ONLY base + device-compatible ABI splits
     * before reading any entry payload, preventing wasted flash extraction for unused architectures.
     */
    private fun selectCompatibleBundleEntries(zipFile: ZipFile): List<ZipEntry> {
        val apkEntries = mutableListOf<ZipEntry>()
        val entries = zipFile.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            val entryName = entry.name
            if (entryName.contains("..")) {
                throw SecurityException("Blocked unsafe zip entry path: $entryName")
            }
            if (!entry.isDirectory && entryName.lowercase(Locale.US).endsWith(".apk")) {
                apkEntries.add(entry)
            }
        }
        if (apkEntries.size <= 1) return apkEntries

        val deviceAbis = Build.SUPPORTED_ABIS.toList().ifEmpty { listOf("arm64-v8a") }
        val abiSplitRegex = Regex(
            """(?:config\.|split_config\.)(arm64_v8a|arm64-v8a|armeabi_v7a|armeabi-v7a|armeabi|x86_64|x86-64|x86)(?:\.|$)""",
            RegexOption.IGNORE_CASE,
        )
        val nonAbiEntries = mutableListOf<ZipEntry>()
        val abiEntries = mutableListOf<Pair<String, ZipEntry>>()

        for (entry in apkEntries) {
            val leaf = File(entry.name).name.lowercase(Locale.US)
            val match = abiSplitRegex.find(leaf)
            if (match == null) {
                nonAbiEntries.add(entry)
            } else {
                val normalizedAbi = match.groupValues[1].replace('_', '-')
                abiEntries.add(normalizedAbi to entry)
            }
        }
        if (abiEntries.isEmpty()) return apkEntries

        val chosenAbi = deviceAbis.firstOrNull { devAbi ->
            abiEntries.any { it.first.equals(devAbi, ignoreCase = true) }
        }
        val selectedAbiEntries = if (chosenAbi != null) {
            abiEntries.filter { it.first.equals(chosenAbi, ignoreCase = true) }.map { it.second }
        } else {
            // Keep all if none match explicitly so PackageInstaller reports exact ABI incompatibility
            abiEntries.map { it.second }
        }
        return nonAbiEntries + selectedAbiEntries
    }
}
