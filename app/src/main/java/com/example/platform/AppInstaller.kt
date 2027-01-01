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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Single-flight coordinator for active PackageInstaller sessions and one-shot confirmation intents.
 * Guarantees:
 * - Only one active installation session can exist for a given package/file at a time.
 * - Each PendingUserAction confirmation Intent can be consumed and launched at most once
 *   even across Activity recreation or Compose recomposition.
 * - Terminal callbacks cleanly clear session tracking so Retry and future installs work reliably.
 */
object InstallStatusBus {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    private val confirmationSeq = AtomicLong(1L)
    private val launchedConfirmationIds = ConcurrentHashMap.newKeySet<Long>()
    private val activeLock = Any()

    @Volatile
    private var pendingConfirmIntent: Intent? = null

    @Volatile
    private var pendingConfirmationId: Long = 0L

    @Volatile
    private var activeSessionId: Int = -1

    @Volatile
    private var activePackageKey: String = ""

    @Volatile
    private var activeFilePathKey: String = ""

    @Volatile
    private var activeIconUrl: String = ""

    fun emit(newState: InstallState) {
        _state.value = newState
    }

    fun tryAcquireActiveInstall(filePath: String, packageName: String, iconUrl: String): Boolean {
        synchronized(activeLock) {
            val cleanPkg = packageName.trim().lowercase(Locale.US)
            val cleanPath = filePath.trim()
            val current = _state.value
            val busy = activeSessionId != -1 ||
                current is InstallState.Installing ||
                current is InstallState.PendingUserAction
            if (busy) {
                // Reject duplicate rapid taps on the same package/file or while another session is active.
                val sameTarget = (cleanPath.isNotBlank() && cleanPath == activeFilePathKey) ||
                    (cleanPkg.isNotBlank() && cleanPkg == activePackageKey)
                if (sameTarget || activeSessionId != -1 || current is InstallState.PendingUserAction) {
                    return false
                }
            }
            activeFilePathKey = cleanPath
            activePackageKey = cleanPkg
            activeIconUrl = iconUrl
            return true
        }
    }

    fun updateActiveIdentity(sessionId: Int, packageName: String) {
        synchronized(activeLock) {
            if (sessionId != -1) activeSessionId = sessionId
            if (packageName.isNotBlank()) activePackageKey = packageName.trim().lowercase(Locale.US)
        }
    }

    fun currentActiveSessionId(): Int = activeSessionId

    fun currentActiveIconUrl(): String = activeIconUrl

    fun registerPendingConfirmIntent(intent: Intent?): Long {
        synchronized(activeLock) {
            if (intent == null) {
                pendingConfirmIntent = null
                pendingConfirmationId = 0L
                return 0L
            }
            val nextId = confirmationSeq.getAndIncrement()
            pendingConfirmIntent = intent
            pendingConfirmationId = nextId
            return nextId
        }
    }

    /**
     * Atomically consumes the pending confirmation Intent for [confirmationId] at most ONCE.
     * Any subsequent call (due to Activity recreation, LaunchedEffect re-entry, or duplicate
     * callbacks) returns null.
     */
    fun consumeConfirmIntentOnce(confirmationId: Long): Intent? {
        if (confirmationId <= 0L) return null
        synchronized(activeLock) {
            if (confirmationId != pendingConfirmationId) return null
            val intent = pendingConfirmIntent ?: return null
            if (!launchedConfirmationIds.add(confirmationId)) return null
            pendingConfirmIntent = null
            return intent
        }
    }

    fun markConfirmationHandedOff(confirmationId: Long) {
        val current = _state.value
        if (current is InstallState.PendingUserAction && current.confirmationId == confirmationId) {
            _state.value = current.copy(handedOffToSystem = true)
        }
    }

    fun hasActiveOrPendingSession(): Boolean {
        val current = _state.value
        return activeSessionId != -1 ||
            current is InstallState.Installing ||
            current is InstallState.PendingUserAction
    }

    fun clearActiveSession(terminalState: InstallState? = null) {
        synchronized(activeLock) {
            pendingConfirmIntent = null
            pendingConfirmationId = 0L
            activeSessionId = -1
            activePackageKey = ""
            activeFilePathKey = ""
            activeIconUrl = ""
        }
        if (terminalState != null) {
            _state.value = terminalState
        }
    }

    fun reset() {
        clearActiveSession(InstallState.Idle)
    }

    /** Exposed solely for deterministic unit tests to avoid cross-test static contamination. */
    internal fun resetAllForTests() {
        launchedConfirmationIds.clear()
        confirmationSeq.set(1L)
        clearActiveSession(InstallState.Idle)
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { pkg }
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH).orEmpty()
        val iconUrl = intent.getStringExtra(EXTRA_ICON_URL).orEmpty().ifBlank { InstallStatusBus.currentActiveIconUrl() }
        val isBundle = filePath.lowercase(Locale.US).let {
            it.endsWith(".apks") || it.endsWith(".xapk") || it.endsWith(".apkm") || it.endsWith(".zip")
        }

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    // Guard against duplicate STATUS_PENDING_USER_ACTION broadcasts for an already-handed-off session
                    val existing = InstallStatusBus.state.value
                    if (existing is InstallState.PendingUserAction &&
                        existing.handedOffToSystem &&
                        (pkg.isBlank() || existing.packageName == pkg)
                    ) {
                        return
                    }
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val confirmId = InstallStatusBus.registerPendingConfirmIntent(confirmIntent)
                    InstallStatusBus.emit(
                        InstallState.PendingUserAction(
                            packageName = pkg,
                            appName = appName,
                            confirmationId = confirmId,
                            handedOffToSystem = false,
                            iconUrl = iconUrl,
                        )
                    )
                } else {
                    InstallStatusBus.clearActiveSession(
                        InstallState.Failed(
                            packageName = pkg,
                            reason = "Android installation confirmation dialog was unavailable. Tap Retry to try again.",
                            appName = appName,
                            filePath = filePath,
                            iconUrl = iconUrl,
                            canRetry = filePath.isNotBlank(),
                        )
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                InstallStatusBus.clearActiveSession(InstallState.Success(pkg, appName))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Installation cancelled. Your downloaded APK is still saved if you want to retry.",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = filePath.isNotBlank(),
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Signing conflict or downgrade rejected. The installed version of $appName was signed by a different key or is newer. Uninstall the existing version first if you trust this source.${formatDetail(message)}",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = false,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Incompatible package for this device's CPU (${Build.SUPPORTED_ABIS.joinToString()}) or Android version. Pick another variant.${formatDetail(message)}",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = false,
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Insufficient free storage to install $appName. Free up space and tap Retry.",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = filePath.isNotBlank(),
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                val reason = if (isBundle) {
                    "Split APK installation failed: required package components could not be verified or installed. Re-download the bundle and retry.${formatDetail(message)}"
                } else {
                    "Invalid or incomplete APK package. Please re-download and retry.${formatDetail(message)}"
                }
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = reason,
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = filePath.isNotBlank(),
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = "Installation was blocked by Android security policy or device restrictions.${formatDetail(message)}",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = filePath.isNotBlank(),
                    )
                )
            }
            else -> {
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = pkg,
                        reason = message.ifBlank { "Android PackageInstaller returned status $status." },
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = filePath.isNotBlank(),
                    )
                )
            }
        }
    }

    private fun formatDetail(message: String): String =
        message.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()

    companion object {
        const val EXTRA_APP_NAME = "zenq_app_name"
        const val EXTRA_FILE_PATH = "zenq_file_path"
        const val EXTRA_ICON_URL = "zenq_icon_url"
    }
}

/**
 * Single installation authority for ZENQ STORE.
 * Uses Android's native PackageInstaller.Session API exclusively for standard APKs,
 * split APKs, APKS/XAPK/APKM bundles, and ZENQ STORE self-updates.
 *
 * Secondary FileProvider + Intent.ACTION_VIEW fallback routes have been intentionally removed
 * so two competing installers can never race or show duplicate dialogs.
 */
class AppInstaller(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val installMutex = Mutex()
    private val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeCallback: PackageInstaller.SessionCallback? = null

    @Volatile
    private var currentSessionId: Int = -1

    @Volatile
    private var watchdogJob: Job? = null

    fun cancelActiveInstall() {
        watchdogJob?.cancel()
        watchdogJob = null
        val sid = currentSessionId.takeIf { it != -1 } ?: InstallStatusBus.currentActiveSessionId()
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

    suspend fun installFile(
        filePath: String,
        appName: String,
        packageName: String,
        iconUrl: String = "",
        expectedSignerSha256: String = "",
    ) = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || !file.canRead() || file.length() < 256L) {
            InstallStatusBus.clearActiveSession(
                InstallState.Failed(
                    packageName = packageName,
                    reason = "Downloaded package is missing or incomplete. Please re-download.",
                    appName = appName,
                    iconUrl = iconUrl,
                    canRetry = false,
                )
            )
            return@withContext
        }
        if (!canRequestPackageInstalls()) {
            InstallStatusBus.clearActiveSession(
                InstallState.Failed(
                    packageName = packageName,
                    reason = "Enable 'Install unknown apps' for ZENQ STORE in Android Settings to install packages.",
                    appName = appName,
                    filePath = filePath,
                    iconUrl = iconUrl,
                    canRetry = true,
                )
            )
            return@withContext
        }

        // Single-flight guard: reject duplicate rapid taps while a session is staging, committed, or awaiting user action.
        if (!InstallStatusBus.tryAcquireActiveInstall(filePath, packageName, iconUrl)) {
            return@withContext
        }

        installMutex.withLock {
            watchdogJob?.cancel()
            watchdogJob = null
            // Stage 1: Processing installation (indeterminate — no invented percentage)
            InstallStatusBus.emit(
                InstallState.Installing(
                    packageName = packageName,
                    appName = appName,
                    message = "Processing installation…",
                    progress = -1f,
                    stageLabel = "Processing installation",
                    filePath = filePath,
                    iconUrl = iconUrl,
                )
            )

            var tempBaseFile: File? = null
            var bundleZip: ZipFile? = null
            var createdSessionId = -1
            val sessionCommitted = AtomicBoolean(false)
            val installer = context.packageManager.packageInstaller
            try {
                // Clean up only stale UNCOMMITTED sessions from prior interrupted attempts.
                runCatching {
                    installer.mySessions.forEach { info ->
                        if (!info.isCommitted && info.sessionId != currentSessionId) {
                            installer.abandonSession(info.sessionId)
                        }
                    }
                }

                // Stage 2: Validating application package
                InstallStatusBus.emit(
                    InstallState.Installing(
                        packageName = packageName,
                        appName = appName,
                        message = "Validating application package…",
                        progress = -1f,
                        stageLabel = "Validating application package",
                        filePath = filePath,
                        iconUrl = iconUrl,
                    )
                )

                val lower = file.name.lowercase(Locale.US)
                val isBundle = lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apkm") || lower.endsWith(".zip")

                var archiveInfo: PackageInfo? = null
                var totalBytes = file.length().coerceAtLeast(1L)
                var selectedBundleEntries: List<ZipEntry> = emptyList()
                var baseBundleEntry: ZipEntry? = null

                if (isBundle) {
                    val openedZip = ZipFile(file)
                    bundleZip = openedZip
                    selectedBundleEntries = selectCompatibleBundleEntries(openedZip)
                    if (selectedBundleEntries.isEmpty()) {
                        InstallStatusBus.clearActiveSession(
                            InstallState.Failed(
                                packageName = packageName,
                                reason = "Split APK installation failed: no installable APK components were found inside the bundle.",
                                appName = appName,
                                filePath = filePath,
                                iconUrl = iconUrl,
                                canRetry = false,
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
                        InstallStatusBus.clearActiveSession(
                            InstallState.Failed(
                                packageName = packageName,
                                reason = "Downloaded APK is corrupt or incomplete (not a valid Android package). Please delete and re-download.",
                                appName = appName,
                                filePath = filePath,
                                iconUrl = iconUrl,
                                canRetry = false,
                            )
                        )
                        return@withLock
                    }
                }

                // Stage 3: Checking compatibility
                InstallStatusBus.emit(
                    InstallState.Installing(
                        packageName = packageName,
                        appName = appName,
                        message = "Checking device, signature, and version compatibility…",
                        progress = -1f,
                        stageLabel = "Checking compatibility",
                        filePath = filePath,
                        iconUrl = iconUrl,
                    )
                )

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
                val archiveCertSha = PackageCompatibilityChecker.readSigningCertSha256(archiveWithSigs)
                val compatReport = PackageCompatibilityChecker.verifyCompatibility(
                    archivePackageName = archivePkg,
                    expectedPackageName = packageName,
                    archiveVersionCode = PackageCompatibilityChecker.packageVersionCode(archiveWithSigs),
                    installedVersionCode = installedInfo?.let { PackageCompatibilityChecker.packageVersionCode(it) },
                    archiveCertSha256 = archiveCertSha,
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
                    InstallStatusBus.clearActiveSession(
                        InstallState.Failed(
                            packageName = archivePkg.ifBlank { packageName },
                            reason = primaryIssue.message,
                            appName = appName,
                            filePath = filePath,
                            iconUrl = iconUrl,
                            canRetry = false,
                        )
                    )
                    return@withLock
                }
                val cleanExpectedSigner = expectedSignerSha256.trim().lowercase(Locale.US)
                if (cleanExpectedSigner.isNotBlank() &&
                    archiveCertSha.isNotBlank() &&
                    !archiveCertSha.equals(cleanExpectedSigner, ignoreCase = true)
                ) {
                    InstallStatusBus.clearActiveSession(
                        InstallState.Failed(
                            packageName = archivePkg.ifBlank { packageName },
                            reason = "APK signing certificate does not match the upstream repository signer. Installation blocked for safety.",
                            appName = appName,
                            filePath = filePath,
                            iconUrl = iconUrl,
                            canRetry = false,
                        )
                    )
                    return@withLock
                }

                val verifiedPkgName = archivePkg
                val effectivePkgName = verifiedPkgName.ifBlank { packageName }
                val canAutoUpdate = effectivePkgName.isNotBlank() && canUpdateWithoutUserAction(effectivePkgName)

                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    if (verifiedPkgName.isNotBlank()) {
                        setAppPackageName(verifiedPkgName)
                    }
                    setAppLabel(appName)
                    setSize(totalBytes)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setInstallReason(PackageManager.INSTALL_REASON_USER)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
                InstallStatusBus.updateActiveIdentity(activeSessionId, effectivePkgName)
                registerProgressCallback(
                    installer = installer,
                    sessionId = activeSessionId,
                    packageName = effectivePkgName,
                    appName = appName,
                    filePath = filePath,
                    iconUrl = iconUrl,
                )

                // Stage 4: Preparing installation (genuine byte-copy progress only)
                var copiedTotal = 0L
                var lastEmitTime = 0L
                val buffer = ByteArray(2 * 1024 * 1024)

                fun emitStagingProgress(force: Boolean = false) {
                    val now = System.currentTimeMillis()
                    if (!force && now - lastEmitTime < 180L) return
                    lastEmitTime = now
                    val hasRealTotal = totalBytes > 0L
                    val copyProgress = if (hasRealTotal) (copiedTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = effectivePkgName,
                            appName = appName,
                            message = if (hasRealTotal) {
                                "Preparing installation… ${VersionUtils.formatBytes(copiedTotal)} / ${VersionUtils.formatBytes(totalBytes)}"
                            } else {
                                "Preparing installation…"
                            },
                            progress = if (hasRealTotal) copyProgress * 0.9f else -1f,
                            stageLabel = "Preparing installation",
                            filePath = filePath,
                            iconUrl = iconUrl,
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

                    // Stage 5: Processed — ready for Android installation
                    InstallStatusBus.emit(
                        InstallState.Installing(
                            packageName = effectivePkgName,
                            appName = appName,
                            message = "Processed — ready for Android installation.",
                            progress = 1f,
                            stageLabel = "Processed",
                            filePath = filePath,
                            iconUrl = iconUrl,
                        )
                    )

                    val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                        setPackage(context.packageName)
                        putExtra(InstallResultReceiver.EXTRA_APP_NAME, appName)
                        putExtra(InstallResultReceiver.EXTRA_FILE_PATH, filePath)
                        putExtra(InstallResultReceiver.EXTRA_ICON_URL, iconUrl)
                        putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, effectivePkgName)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else 0
                    val pi = PendingIntent.getBroadcast(context, activeSessionId, callbackIntent, flags)
                    if (sessionCommitted.compareAndSet(false, true)) {
                        session.commit(pi.intentSender)
                    }
                }

                startCommitWatchdog(activeSessionId)
            } catch (e: Exception) {
                watchdogJob?.cancel()
                watchdogJob = null
                if (createdSessionId != -1 && !sessionCommitted.get()) {
                    runCatching { installer.abandonSession(createdSessionId) }
                }
                if (currentSessionId == createdSessionId) currentSessionId = -1
                unregisterProgressCallback(installer)
                InstallStatusBus.clearActiveSession(
                    InstallState.Failed(
                        packageName = packageName,
                        reason = e.localizedMessage ?: "Failed to prepare Android PackageInstaller session.",
                        appName = appName,
                        filePath = filePath,
                        iconUrl = iconUrl,
                        canRetry = file.exists(),
                    )
                )
            } finally {
                runCatching { bundleZip?.close() }
                runCatching { tempBaseFile?.delete() }
            }
        }
    }

    private fun startCommitWatchdog(sessionId: Int) {
        watchdogJob?.cancel()
        watchdogJob = watchdogScope.launch {
            delay(5_000L)
            if (currentSessionId != sessionId) return@launch
            val current = InstallStatusBus.state.value
            if (current is InstallState.Installing) {
                InstallStatusBus.emit(
                    current.copy(
                        message = "Waiting for Android confirmation…",
                        progress = -1f,
                        stageLabel = "Waiting for Android confirmation",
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

    private fun registerProgressCallback(
        installer: PackageInstaller,
        sessionId: Int,
        packageName: String,
        appName: String,
        filePath: String,
        iconUrl: String,
    ) {
        unregisterProgressCallback(installer)
        val callback = object : PackageInstaller.SessionCallback() {
            override fun onCreated(id: Int) = Unit
            override fun onBadgingChanged(id: Int) = Unit
            override fun onActiveChanged(id: Int, active: Boolean) = Unit
            override fun onProgressChanged(id: Int, progress: Float) {
                if (id != sessionId) return
                val current = InstallStatusBus.state.value
                // Never re-open a ZENQ progress dialog on top of Android's confirmation UI or after a terminal result.
                if (current !is InstallState.Installing) return
                val clamped = progress.coerceIn(0f, 1f)
                InstallStatusBus.emit(
                    InstallState.Installing(
                        packageName = packageName,
                        appName = appName,
                        message = "Waiting for Android confirmation…",
                        progress = clamped,
                        stageLabel = "Waiting for Android confirmation",
                        filePath = filePath,
                        iconUrl = iconUrl,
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
            abiEntries.map { it.second }
        }
        return nonAbiEntries + selectedAbiEntries
    }
}
