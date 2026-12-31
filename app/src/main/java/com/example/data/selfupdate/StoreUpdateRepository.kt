package com.example.data.selfupdate

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.branding.BrandConfig
import com.example.data.local.ZenqPreferences
import com.example.data.network.NetworkClient
import com.example.domain.ForgeType
import com.example.domain.VersionUtils
import com.example.platform.AppInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Completely independent self-update repository for ZENQ STORE itself.
 * Fetches exclusively from GitHub Releases API (`releases/latest`) and optional attached
 * `release-info.json`, caches release metadata + ETag/Last-Modified with HTTP 304 support,
 * deduplicates concurrent requests & downloads, reuses verified APKs via `VerifiedApkMeta`,
 * and maintains an explicit persisted installation state machine preventing duplicate prompts.
 */
class StoreUpdateRepository(
    private val context: Context,
    private val networkClient: NetworkClient,
    private val preferences: ZenqPreferences,
    private val notifier: StoreUpdateNotifier,
    private val validator: StoreApkValidator = StoreApkValidator(context),
    private val latestReleaseApiUrl: String = DEFAULT_LATEST_API_URL,
    private val enforceTrustedHosts: Boolean = true,
    private val appInstaller: AppInstaller? = null,
    private val installedVersionProvider: () -> Pair<String, Long> = {
        StoreApkValidator.getInstalledVersionName(context) to StoreApkValidator.getInstalledVersionCode(context)
    },
    private val canRequestPackageInstallsProvider: () -> Boolean = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    },
    private val installerLauncher: ((File) -> Result<Unit>)? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val releaseInfoEndpoints: List<String>? = null,
) {
    private val effectiveReleaseInfoEndpoints: List<String> = releaseInfoEndpoints
        ?: if (latestReleaseApiUrl == DEFAULT_LATEST_API_URL) DEFAULT_RELEASE_INFO_ENDPOINTS else emptyList()

    private val _status = MutableStateFlow<StoreUpdateCheckStatus>(StoreUpdateCheckStatus.Idle)
    val status: StateFlow<StoreUpdateCheckStatus> = _status.asStateFlow()

    private val _downloadState = MutableStateFlow<StoreDownloadState>(StoreDownloadState.Idle)
    val downloadState: StateFlow<StoreDownloadState> = _downloadState.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _updateStage = MutableStateFlow(StoreUpdateStage.IDLE)
    val updateStage: StateFlow<StoreUpdateStage> = _updateStage.asStateFlow()

    private val _rateLimitUntilMs = MutableStateFlow(0L)
    val rateLimitUntilMs: StateFlow<Long> = _rateLimitUntilMs.asStateFlow()

    private val _lastAttemptAt = MutableStateFlow(0L)
    val lastAttemptAt: StateFlow<Long> = _lastAttemptAt.asStateFlow()

    private val _lastKnownRelease = MutableStateFlow<StoreReleaseInfo?>(null)
    val lastKnownRelease: StateFlow<StoreReleaseInfo?> = _lastKnownRelease.asStateFlow()

    private val activeCall = AtomicReference<Call?>(null)
    private val cancelRequested = AtomicBoolean(false)

    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    private val checkFlightLock = Any()
    @Volatile
    private var inFlightCheck: Deferred<StoreUpdateCheckStatus>? = null

    private val downloadMutex = Mutex()
    private val downloadFlightLock = Any()
    @Volatile
    private var activeDownloadKey: String? = null
    @Volatile
    private var inFlightDownload: Deferred<StoreDownloadState>? = null

    private val installMutex = Mutex()

    @Volatile
    private var cachedRelease: StoreReleaseInfo? = null
    @Volatile
    private var cachedVerifiedMeta: VerifiedApkMeta? = null

    val lastCheckAt = preferences.lastStoreUpdateCheckAt

    private fun updateCheckStatus(newStatus: StoreUpdateCheckStatus) {
        _status.value = newStatus
        syncStage()
    }

    private fun updateDownloadState(newState: StoreDownloadState) {
        _downloadState.value = newState
        syncStage()
    }

    private fun setChecking(checking: Boolean) {
        _isChecking.value = checking
        syncStage()
    }

    private fun syncStage() {
        val dl = _downloadState.value
        val st = _status.value
        _updateStage.value = when (dl) {
            is StoreDownloadState.Downloading -> StoreUpdateStage.DOWNLOADING
            is StoreDownloadState.Verifying -> StoreUpdateStage.VERIFYING
            is StoreDownloadState.ReadyToInstall -> StoreUpdateStage.READY_TO_INSTALL
            is StoreDownloadState.InstallerOpened -> StoreUpdateStage.INSTALLER_OPENED
            is StoreDownloadState.InstallationPending -> StoreUpdateStage.INSTALLATION_PENDING
            is StoreDownloadState.Installed -> StoreUpdateStage.INSTALLED
            is StoreDownloadState.Failed -> StoreUpdateStage.FAILED
            is StoreDownloadState.Idle -> when {
                _isChecking.value || st is StoreUpdateCheckStatus.Checking -> StoreUpdateStage.CHECKING
                st is StoreUpdateCheckStatus.UpdateAvailable -> StoreUpdateStage.UPDATE_AVAILABLE
                st is StoreUpdateCheckStatus.Error -> StoreUpdateStage.FAILED
                else -> StoreUpdateStage.IDLE
            }
        }
    }

    /**
     * Deterministic, idempotent startup restoration:
     * 1. Restores cached release metadata, verified APK metadata, and pending install record.
     * 2. Verifies whether a pending installation already completed on device and cleans up stale APKs.
     * 3. Populates immediate cached status & ReadyToInstall/InstallationPending state before any network call.
     */
    suspend fun initialize(
        installedVersionNameOverride: String? = null,
        installedVersionCodeOverride: Long? = null,
    ) = withContext(Dispatchers.IO) {
        if (initialized) return@withContext
        initMutex.withLock {
            if (initialized) return@withContext
            val (provName, provCode) = installedVersionProvider()
            val instName = installedVersionNameOverride ?: provName
            val instCode = installedVersionCodeOverride ?: provCode

            val savedRelease = decodeReleaseInfo(preferences.getCachedStoreReleaseJson())
            cachedRelease = savedRelease
            _lastKnownRelease.value = savedRelease
            val savedVerified = decodeVerifiedApkMeta(preferences.getVerifiedStoreApkMetaJson())
            cachedVerifiedMeta = savedVerified
            val pending = decodePendingStoreInstall(preferences.getPendingStoreInstallJson())
            val lastAt = preferences.getLastStoreUpdateCheckAt()
            val lastAttempt = preferences.getLastStoreUpdateAttemptAt()
            _lastAttemptAt.value = lastAttempt
            val savedRateLimitUntil = preferences.getStoreUpdateRateLimitUntilMs()
            val savedRateLimitMsg = preferences.getStoreUpdateRateLimitMessage()
            val now = clockMs()
            if (savedRateLimitUntil > now) {
                _rateLimitUntilMs.value = savedRateLimitUntil
            } else if (savedRateLimitUntil > 0L) {
                _rateLimitUntilMs.value = 0L
                preferences.updateStoreUpdateRateLimit(0L, "")
            }
            val dismissedKey = preferences.getDismissedStoreUpdateKey()

            var reconciledInstalled = false
            if (pending != null) {
                if (pending.targetVersionCode > 0L && instCode >= pending.targetVersionCode) {
                    reconciledInstalled = true
                    cleanupCompletedUpdateFiles()
                    preferences.updatePendingStoreInstallJson("")
                    preferences.updateVerifiedStoreApkMetaJson("")
                    cachedVerifiedMeta = null
                    notifier.cancelNotification()
                    updateDownloadState(
                        StoreDownloadState.Installed(
                            release = pending.release,
                            installedVersionCode = instCode,
                        )
                    )
                    updateCheckStatus(
                        StoreUpdateCheckStatus.UpToDate(
                            installedVersionName = instName,
                            installedVersionCode = instCode,
                            checkedAt = lastAt,
                            isFromCache = true,
                        )
                    )
                } else {
                    val apkFile = File(pending.filePath)
                    if (apkFile.exists() && apkFile.length() > 0L) {
                        val wasCancelled = pending.stage == StoreUpdateStage.INSTALLATION_PENDING.name
                        val updatedPending = pending.copy(stage = StoreUpdateStage.INSTALLATION_PENDING.name)
                        preferences.updatePendingStoreInstallJson(encodePendingStoreInstall(updatedPending))
                        updateDownloadState(
                            StoreDownloadState.InstallationPending(
                                filePath = pending.filePath,
                                release = pending.release,
                                message = if (wasCancelled) "Installation cancelled." else "Waiting for Android installation confirmation.",
                                wasCancelled = wasCancelled,
                            )
                        )
                    } else {
                        preferences.updatePendingStoreInstallJson("")
                    }
                }
            }

            if (!reconciledInstalled && savedRelease != null) {
                if (isNewerRelease(instName, instCode, savedRelease)) {
                    updateCheckStatus(
                        StoreUpdateCheckStatus.UpdateAvailable(
                            release = savedRelease,
                            installedVersionName = instName,
                            installedVersionCode = instCode,
                            checkedAt = lastAt,
                            isDismissed = dismissedKey == savedRelease.uniqueKey,
                            isFromCache = true,
                        )
                    )
                    if (_downloadState.value is StoreDownloadState.Idle && savedVerified != null) {
                        val f = File(savedVerified.filePath)
                        if (isVerifiedMetaMatching(savedVerified, savedRelease, f, instCode)) {
                            updateDownloadState(StoreDownloadState.ReadyToInstall(f.absolutePath, savedRelease))
                        }
                    }
                } else {
                    if (savedVerified != null && savedVerified.versionCode <= instCode) {
                        cleanupCompletedUpdateFiles()
                        preferences.updateVerifiedStoreApkMetaJson("")
                        cachedVerifiedMeta = null
                    }
                    updateCheckStatus(
                        StoreUpdateCheckStatus.UpToDate(
                            installedVersionName = instName,
                            installedVersionCode = instCode,
                            checkedAt = lastAt,
                            isFromCache = true,
                        )
                    )
                }
            } else if (!reconciledInstalled && savedVerified != null && savedVerified.versionCode <= instCode) {
                cleanupCompletedUpdateFiles()
                preferences.updateVerifiedStoreApkMetaJson("")
                cachedVerifiedMeta = null
            }

            if (_rateLimitUntilMs.value > now && _status.value !is StoreUpdateCheckStatus.Error) {
                val msg = savedRateLimitMsg.ifBlank { formatRateLimitMessage(_rateLimitUntilMs.value, now) }
                updateCheckStatus(
                    StoreUpdateCheckStatus.Error(
                        message = msg,
                        checkedAt = lastAttempt.takeIf { it > 0L } ?: now,
                        isRateLimited = true,
                        retryAtMs = _rateLimitUntilMs.value,
                        cachedRelease = savedRelease,
                        lastSuccessfulCheckAt = lastAt,
                    )
                )
            }

            initialized = true
        }
    }

    /**
     * Checks GitHub Releases using ETag / If-Modified-Since conditional caching and request
     * deduplication. Concurrent callers share the exact same in-flight network request.
     */
    suspend fun checkForUpdate(
        notifyUser: Boolean = false,
        bypassCache: Boolean = false,
        installedVersionNameOverride: String? = null,
        installedVersionCodeOverride: Long? = null,
    ): StoreUpdateCheckStatus = withContext(Dispatchers.IO) {
        initialize(installedVersionNameOverride, installedVersionCodeOverride)

        val existingFlight = synchronized(checkFlightLock) {
            inFlightCheck?.takeIf { it.isActive }
        }
        if (existingFlight != null) {
            return@withContext existingFlight.await()
        }

        val deferred = CompletableDeferred<StoreUpdateCheckStatus>()
        val activeDeferred = synchronized(checkFlightLock) {
            val race = inFlightCheck?.takeIf { it.isActive }
            if (race != null) {
                race
            } else {
                inFlightCheck = deferred
                deferred
            }
        }
        if (activeDeferred !== deferred) {
            return@withContext activeDeferred.await()
        }

        try {
            val outcome = executeCheckForUpdate(
                notifyUser = notifyUser,
                bypassCache = bypassCache,
                installedVersionNameOverride = installedVersionNameOverride,
                installedVersionCodeOverride = installedVersionCodeOverride,
            )
            deferred.complete(outcome)
            outcome
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            synchronized(checkFlightLock) {
                if (inFlightCheck === deferred) {
                    inFlightCheck = null
                }
            }
        }
    }

    private suspend fun executeCheckForUpdate(
        notifyUser: Boolean,
        bypassCache: Boolean,
        installedVersionNameOverride: String?,
        installedVersionCodeOverride: Long?,
    ): StoreUpdateCheckStatus {
        val (provName, provCode) = installedVersionProvider()
        val installedName = installedVersionNameOverride ?: provName
        val installedCode = installedVersionCodeOverride ?: provCode

        val now = clockMs()
        val lastAt = preferences.getLastStoreUpdateCheckAt()
        val lastAttempt = preferences.getLastStoreUpdateAttemptAt()
        val existingStatus = _status.value
        val existingCached = cachedRelease

        // Strictly respect active GitHub rate-limit cooldown — never repeat requests before reset.
        val savedRateLimitUntil = preferences.getStoreUpdateRateLimitUntilMs()
        if (savedRateLimitUntil > now) {
            _rateLimitUntilMs.value = savedRateLimitUntil
            val msg = preferences.getStoreUpdateRateLimitMessage()
                .ifBlank { formatRateLimitMessage(savedRateLimitUntil, now) }
            val rateErr = StoreUpdateCheckStatus.Error(
                message = msg,
                checkedAt = lastAttempt.takeIf { it > 0L } ?: now,
                isRateLimited = true,
                retryAtMs = savedRateLimitUntil,
                cachedRelease = existingCached,
                lastSuccessfulCheckAt = lastAt,
            )
            updateCheckStatus(rateErr)
            return rateErr
        } else if (savedRateLimitUntil > 0L) {
            _rateLimitUntilMs.value = 0L
            preferences.updateStoreUpdateRateLimit(0L, "")
        }

        if (!bypassCache) {
            if (existingCached != null &&
                existingStatus !is StoreUpdateCheckStatus.Idle &&
                existingStatus !is StoreUpdateCheckStatus.Error &&
                now - lastAt < AUTO_CHECK_COOLDOWN_MS
            ) {
                return existingStatus
            }
            if (existingStatus is StoreUpdateCheckStatus.Error &&
                !existingStatus.isRateLimited &&
                lastAttempt > 0L &&
                now - lastAttempt < ERROR_BACKOFF_MS
            ) {
                return existingStatus
            }
        }

        setChecking(true)
        if (existingStatus is StoreUpdateCheckStatus.Idle || existingStatus is StoreUpdateCheckStatus.Error) {
            updateCheckStatus(StoreUpdateCheckStatus.Checking)
        }
        val checkedAt = now
        _lastAttemptAt.value = checkedAt
        preferences.updateLastStoreUpdateAttemptAt(checkedAt)

        return try {
            val fetchResult = runCatching {
                fetchLatestReleaseWithFallback(
                    existingCached = existingCached,
                    bypassCache = bypassCache,
                    nowMs = checkedAt,
                )
            }

            fetchResult.fold(
                onSuccess = { (release, wasNotModified) ->
                    _rateLimitUntilMs.value = 0L
                    preferences.updateStoreUpdateRateLimit(0L, "")
                    cachedRelease = release
                    _lastKnownRelease.value = release
                    preferences.updateCachedStoreReleaseJson(encodeReleaseInfo(release))
                    preferences.updateLastStoreUpdateCheckAt(checkedAt)

                    if (isNewerRelease(installedName, installedCode, release)) {
                        val dismissedKey = preferences.getDismissedStoreUpdateKey()
                        val isDismissed = dismissedKey == release.uniqueKey
                        val newStatus = StoreUpdateCheckStatus.UpdateAvailable(
                            release = release,
                            installedVersionName = installedName,
                            installedVersionCode = installedCode,
                            checkedAt = checkedAt,
                            isDismissed = isDismissed,
                            isFromCache = wasNotModified,
                        )
                        updateCheckStatus(newStatus)

                        val curDl = _downloadState.value
                        if (curDl is StoreDownloadState.ReadyToInstall && curDl.release.uniqueKey != release.uniqueKey) {
                            updateDownloadState(StoreDownloadState.Idle)
                        }

                        if (notifyUser && !isDismissed) {
                            val lastNotified = preferences.getLastNotifiedStoreUpdateKey()
                            if (lastNotified != release.uniqueKey) {
                                if (notifier.notifyStoreUpdateAvailable(release, installedName)) {
                                    preferences.updateLastNotifiedStoreUpdateKey(release.uniqueKey)
                                }
                            }
                        }
                        newStatus
                    } else {
                        notifier.cancelNotification()
                        val meta = cachedVerifiedMeta
                        if (meta != null && meta.versionCode <= installedCode) {
                            cleanupCompletedUpdateFiles()
                            preferences.updateVerifiedStoreApkMetaJson("")
                            cachedVerifiedMeta = null
                        }
                        val upToDate = StoreUpdateCheckStatus.UpToDate(
                            installedVersionName = installedName,
                            installedVersionCode = installedCode,
                            checkedAt = checkedAt,
                            isFromCache = wasNotModified,
                        )
                        updateCheckStatus(upToDate)
                        upToDate
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    if (err is NetworkClient.RateLimitException) {
                        val rawUntil = when {
                            err.retryAfterMs != null && err.retryAfterMs > 0L -> checkedAt + err.retryAfterMs
                            err.resetAtMs != null && err.resetAtMs > checkedAt -> err.resetAtMs
                            else -> checkedAt + DEFAULT_RATE_LIMIT_COOLDOWN_MS
                        }
                        val clampedUntil = rawUntil.coerceIn(
                            checkedAt + MIN_RATE_LIMIT_COOLDOWN_MS,
                            checkedAt + MAX_RATE_LIMIT_COOLDOWN_MS,
                        )
                        val msg = formatRateLimitMessage(clampedUntil, checkedAt)
                        _rateLimitUntilMs.value = clampedUntil
                        preferences.updateStoreUpdateRateLimit(clampedUntil, msg)
                        val rateErr = StoreUpdateCheckStatus.Error(
                            message = msg,
                            checkedAt = checkedAt,
                            isRateLimited = true,
                            retryAtMs = clampedUntil,
                            cachedRelease = existingCached,
                            lastSuccessfulCheckAt = lastAt,
                        )
                        updateCheckStatus(rateErr)
                        return rateErr
                    }
                    // Offline/background graceful fallback: preserve valid cached release metadata when not explicitly forced
                    if (!bypassCache && existingCached != null &&
                        (existingStatus is StoreUpdateCheckStatus.UpdateAvailable || existingStatus is StoreUpdateCheckStatus.UpToDate)
                    ) {
                        return when (existingStatus) {
                            is StoreUpdateCheckStatus.UpdateAvailable -> existingStatus.copy(isFromCache = true)
                            is StoreUpdateCheckStatus.UpToDate -> existingStatus.copy(isFromCache = true)
                        }
                    }
                    val friendly = when {
                        err.message?.contains("404") == true ->
                            "No published GitHub release found yet. Check back after the first release build completes."
                        err.message?.contains("403") == true || err.message?.contains("429") == true ->
                            "GitHub API rate limit reached. Please try again in a few minutes."
                        err is InvalidReleaseMetadataException ->
                            "Latest release metadata is invalid. Please try again later."
                        else -> "Unable to check for updates. Please try again."
                    }
                    val errStatus = StoreUpdateCheckStatus.Error(
                        message = friendly,
                        checkedAt = checkedAt,
                        isRateLimited = false,
                        retryAtMs = 0L,
                        cachedRelease = existingCached,
                        lastSuccessfulCheckAt = lastAt,
                    )
                    updateCheckStatus(errStatus)
                    errStatus
                }
            )
        } finally {
            setChecking(false)
        }
    }

    private suspend fun fetchLatestReleaseWithFallback(
        existingCached: StoreReleaseInfo?,
        bypassCache: Boolean,
        nowMs: Long,
    ): Pair<StoreReleaseInfo, Boolean> {
        var lastError: Throwable? = null

        for (metaUrl in effectiveReleaseInfoEndpoints) {
            if (metaUrl == BrandConfig.ZENQ_RELEASE_INFO_RAW_URL) {
                val missingUntil = preferences.getStoreMetadataBranchMissingUntilMs()
                if (missingUntil > nowMs) continue
            }
            val metaOutcome = runCatching {
                val cond = networkClient.getConditional(
                    url = metaUrl,
                    accept = "application/json",
                    etag = existingCached?.etag.orEmpty(),
                    lastModified = existingCached?.lastModified.orEmpty(),
                    bypassCache = bypassCache,
                    forge = null,
                    maxRetries = 0,
                )
                when (cond) {
                    is NetworkClient.ConditionalGetResult.NotModified -> {
                        val base = existingCached
                            ?: throw InvalidReleaseMetadataException("304 Not Modified received without cached release metadata.")
                        base.copy(
                            etag = cond.etag.ifBlank { base.etag },
                            lastModified = cond.lastModified.ifBlank { base.lastModified },
                        ) to true
                    }
                    is NetworkClient.ConditionalGetResult.Body -> {
                        val parsed = parseReleaseInfoJson(cond.body)
                            ?: throw InvalidReleaseMetadataException("Invalid release-info.json from $metaUrl")
                        parsed.copy(
                            etag = cond.etag,
                            lastModified = cond.lastModified,
                        ) to false
                    }
                }
            }

            metaOutcome.onSuccess { pair ->
                if (metaUrl == BrandConfig.ZENQ_RELEASE_INFO_RAW_URL) {
                    preferences.updateStoreMetadataBranchMissingUntilMs(0L)
                }
                return pair
            }.onFailure { err ->
                if (err is CancellationException || err is NetworkClient.RateLimitException) throw err
                if (err is NetworkClient.NonRetryableHttpException &&
                    err.code == 404 &&
                    metaUrl == BrandConfig.ZENQ_RELEASE_INFO_RAW_URL
                ) {
                    preferences.updateStoreMetadataBranchMissingUntilMs(nowMs + METADATA_BRANCH_404_TTL_MS)
                }
                lastError = err
            }
        }

        // Last-resort fallback: GitHub Releases API (never retried inside OkHttp loop to conserve quota).
        val cond = try {
            networkClient.getConditional(
                url = latestReleaseApiUrl,
                accept = "application/vnd.github+json",
                etag = existingCached?.etag.orEmpty(),
                lastModified = existingCached?.lastModified.orEmpty(),
                bypassCache = bypassCache,
                forge = ForgeType.GITHUB,
                maxRetries = 0,
            )
        } catch (err: Throwable) {
            if (err is CancellationException || err is NetworkClient.RateLimitException) throw err
            throw err
        }

        return when (cond) {
            is NetworkClient.ConditionalGetResult.NotModified -> {
                val base = existingCached
                    ?: throw InvalidReleaseMetadataException("304 Not Modified received without cached release metadata.")
                base.copy(
                    etag = cond.etag.ifBlank { base.etag },
                    lastModified = cond.lastModified.ifBlank { base.lastModified },
                ) to true
            }
            is NetworkClient.ConditionalGetResult.Body -> {
                val parsed = parseLatestRelease(cond.body)
                    ?: throw InvalidReleaseMetadataException(
                        lastError?.message ?: "No compatible Zenq-Store-latest.apk asset found in the latest GitHub release."
                    )
                parsed.copy(
                    etag = cond.etag,
                    lastModified = cond.lastModified,
                ) to false
            }
        }
    }

    suspend fun dismissUpdate(release: StoreReleaseInfo) {
        preferences.updateDismissedStoreUpdateKey(release.uniqueKey)
        val current = _status.value
        if (current is StoreUpdateCheckStatus.UpdateAvailable && current.release.uniqueKey == release.uniqueKey) {
            updateCheckStatus(current.copy(isDismissed = true))
        }
        notifier.cancelNotification()
    }

    fun resetDownloadState() {
        val current = _downloadState.value
        if (current is StoreDownloadState.Downloading || current is StoreDownloadState.Verifying) {
            return
        }
        updateDownloadState(StoreDownloadState.Idle)
    }

    fun cancelDownload() {
        cancelRequested.set(true)
        activeCall.getAndSet(null)?.cancel()
        val current = _downloadState.value
        if (current is StoreDownloadState.Downloading || current is StoreDownloadState.Verifying) {
            updateDownloadState(StoreDownloadState.Idle)
        }
        runCatching { partFile().delete() }
        runCatching { partMetaFile().delete() }
    }

    /**
     * Downloads and validates a release APK with single-flight coalescing, `VerifiedApkMeta`
     * instant reuse, HTTP Range resume, SHA-256 verification, and exponential backoff.
     */
    suspend fun downloadAndVerify(
        release: StoreReleaseInfo,
        expectedPackageName: String = BrandConfig.APPLICATION_ID,
        installedVersionCodeOverride: Long? = null,
        installedCertDigestsOverride: Set<String>? = null,
    ): StoreDownloadState = withContext(Dispatchers.IO) {
        initialize(installedVersionCodeOverride = installedVersionCodeOverride)

        val existingFlight = synchronized(downloadFlightLock) {
            if (activeDownloadKey == release.uniqueKey) inFlightDownload?.takeIf { it.isActive } else null
        }
        if (existingFlight != null) {
            return@withContext existingFlight.await()
        }

        val deferred = CompletableDeferred<StoreDownloadState>()
        val targetDeferred = synchronized(downloadFlightLock) {
            val race = if (activeDownloadKey == release.uniqueKey) inFlightDownload?.takeIf { it.isActive } else null
            if (race != null) {
                race
            } else {
                activeDownloadKey = release.uniqueKey
                inFlightDownload = deferred
                deferred
            }
        }
        if (targetDeferred !== deferred) {
            return@withContext targetDeferred.await()
        }

        try {
            val result = downloadMutex.withLock {
                executeDownloadAndVerify(
                    release = release,
                    expectedPackageName = expectedPackageName,
                    installedVersionCodeOverride = installedVersionCodeOverride,
                    installedCertDigestsOverride = installedCertDigestsOverride,
                )
            }
            deferred.complete(result)
            result
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            synchronized(downloadFlightLock) {
                if (inFlightDownload === deferred) {
                    inFlightDownload = null
                    activeDownloadKey = null
                }
            }
        }
    }

    private suspend fun executeDownloadAndVerify(
        release: StoreReleaseInfo,
        expectedPackageName: String,
        installedVersionCodeOverride: Long?,
        installedCertDigestsOverride: Set<String>?,
    ): StoreDownloadState {
        if (enforceTrustedHosts && !isTrustedDownloadUrl(release.downloadUrl)) {
            val failed = StoreDownloadState.Failed(
                message = "Blocked untrusted update download URL.",
                canRetry = false,
                release = release,
            )
            updateDownloadState(failed)
            return failed
        }

        val dir = updateDir().apply { mkdirs() }
        val targetFile = File(dir, SAFE_APK_FILE_NAME)
        val partialFile = partFile()
        val partialMetaFile = partMetaFile()
        val installedCode = installedVersionCodeOverride ?: installedVersionProvider().second

        if (release.versionCode != null && release.versionCode > 0L && installedCode >= release.versionCode) {
            val already = StoreDownloadState.Installed(release, installedCode)
            updateDownloadState(already)
            return already
        }

        // Fast-path reuse via VerifiedApkMeta: avoids redundant SHA-256 and PackageManager archive parsing!
        if (targetFile.exists() && targetFile.length() > 0L) {
            val meta = cachedVerifiedMeta ?: decodeVerifiedApkMeta(preferences.getVerifiedStoreApkMetaJson())
                ?.also { cachedVerifiedMeta = it }
            if (meta != null && isVerifiedMetaMatching(meta, release, targetFile, installedCode)) {
                val ready = StoreDownloadState.ReadyToInstall(targetFile.absolutePath, release)
                updateDownloadState(ready)
                return ready
            }

            // Secondary structural reuse if verified metadata wasn't persisted yet (e.g. legacy APK on disk)
            val sizeOk = release.sizeBytes <= 0L || targetFile.length() == release.sizeBytes
            val actualSha = if (sizeOk) computeSha256(targetFile) else ""
            val shaOk = sizeOk && (release.expectedSha256.isBlank() ||
                actualSha.equals(release.expectedSha256, ignoreCase = true))
            if (shaOk) {
                val cachedValidation = validator.validate(
                    apkFile = targetFile,
                    expectedPackageName = expectedPackageName,
                    installedVersionCode = installedCode,
                    installedCertDigestsOverride = installedCertDigestsOverride,
                )
                if (cachedValidation is StoreApkValidationResult.Valid) {
                    val versionOk = release.versionCode == null ||
                        cachedValidation.versionCode == release.versionCode
                    if (versionOk) {
                        saveVerifiedMeta(release, targetFile, actualSha, cachedValidation)
                        val ready = StoreDownloadState.ReadyToInstall(targetFile.absolutePath, release)
                        updateDownloadState(ready)
                        return ready
                    }
                }
            }
        }

        // Ensure sufficient storage (at least expected size + 16 MB safety headroom, or 25 MB fallback).
        val requiredBytes = if (release.sizeBytes > 0L) release.sizeBytes + 16L * 1024L * 1024L else 25L * 1024L * 1024L
        val availableBytes = runCatching {
            val stat = StatFs(dir.absolutePath)
            if (stat.totalBytes > 0L) stat.availableBytes else Long.MAX_VALUE
        }.getOrDefault(Long.MAX_VALUE)
        if (availableBytes < requiredBytes) {
            val failed = StoreDownloadState.Failed(
                message = "Insufficient storage space. Free up at least ${VersionUtils.formatBytes(requiredBytes)} and retry.",
                canRetry = true,
                release = release,
            )
            updateDownloadState(failed)
            return failed
        }

        // Only keep partial chunks if they belong to the exact same release; otherwise restart clean.
        val cachedPartKey = runCatching {
            if (partialMetaFile.exists()) partialMetaFile.readText().trim() else ""
        }.getOrDefault("")
        if (partialFile.exists() && cachedPartKey != release.uniqueKey) {
            partialFile.delete()
        }
        runCatching { partialMetaFile.writeText(release.uniqueKey) }

        cancelRequested.set(false)
        val maxRetries = 3
        var attempt = 0

        while (true) {
            var existingBytes = if (partialFile.exists()) partialFile.length() else 0L
            if (release.sizeBytes > 0L && existingBytes >= release.sizeBytes) {
                partialFile.delete()
                existingBytes = 0L
            }

            updateDownloadState(
                StoreDownloadState.Downloading(
                    downloadedBytes = existingBytes,
                    totalBytes = release.sizeBytes,
                    speedBytesPerSec = 0L,
                    progress = if (release.sizeBytes > 0L) (existingBytes.toFloat() / release.sizeBytes).coerceIn(0f, 1f) else 0f,
                )
            )

            try {
                val requestBuilder = Request.Builder()
                    .url(release.downloadUrl)
                    .header("User-Agent", BrandConfig.USER_AGENT)
                    .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    .header("Accept-Encoding", "identity")
                if (existingBytes > 0L) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                val call = networkClient.downloadClient.newCall(requestBuilder.build())
                activeCall.set(call)
                call.execute().use { response ->
                    val code = response.code
                    if (code == 416) {
                        partialFile.delete()
                        throw RetryFromScratchException()
                    }
                    if ((code == 429 || code == 502 || code == 503 || code == 504) && attempt < maxRetries) {
                        throw TransientDownloadException("Download server returned HTTP $code.")
                    }
                    if (!response.isSuccessful && code != 206) {
                        throw IllegalStateException("Download server returned HTTP $code.")
                    }

                    val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if (contentType.contains("text/html")) {
                        throw IllegalStateException("Download URL returned an HTML page instead of an APK.")
                    }

                    val isResumed = code == 206 && existingBytes > 0L
                    if (!isResumed) {
                        existingBytes = 0L
                    }

                    val body = response.body ?: throw IllegalStateException("Empty download response.")
                    val contentLength = body.contentLength()
                    val serverTotal = when {
                        isResumed -> parseContentRangeTotal(response.header("Content-Range"))
                            ?: if (contentLength > 0L) existingBytes + contentLength else release.sizeBytes
                        contentLength > 0L -> contentLength
                        else -> release.sizeBytes
                    }
                    val totalBytes = if (release.sizeBytes > 0L && serverTotal in 1 until release.sizeBytes) {
                        release.sizeBytes
                    } else {
                        serverTotal
                    }

                    var downloaded = existingBytes
                    val buffer = ByteArray(512 * 1024)
                    val inlineDigest = if (!isResumed) {
                        MessageDigest.getInstance("SHA-256")
                    } else null
                    val startTime = clockMs()
                    var lastEmit = 0L

                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partialFile, isResumed), 1024 * 1024).use { output ->
                            while (true) {
                                if (cancelRequested.get()) {
                                    partialFile.delete()
                                    partialMetaFile.delete()
                                    updateDownloadState(StoreDownloadState.Idle)
                                    return StoreDownloadState.Idle
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                inlineDigest?.update(buffer, 0, read)
                                downloaded += read

                                val now = clockMs()
                                if (lastEmit == 0L || now - lastEmit >= 150L) {
                                    lastEmit = now
                                    val elapsedSec = ((now - startTime) / 1000.0).coerceAtLeast(0.1)
                                    val speed = ((downloaded - existingBytes) / elapsedSec).toLong().coerceAtLeast(0L)
                                    val pct = if (totalBytes > 0L) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                                    updateDownloadState(
                                        StoreDownloadState.Downloading(
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = speed,
                                            progress = pct,
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (totalBytes > 0L && downloaded < totalBytes) {
                        throw TransientDownloadException(
                            "Download ended early (${VersionUtils.formatBytes(downloaded)} of ${VersionUtils.formatBytes(totalBytes)}). Tap Retry to resume."
                        )
                    }

                    if (cancelRequested.get()) {
                        partialFile.delete()
                        partialMetaFile.delete()
                        updateDownloadState(StoreDownloadState.Idle)
                        return StoreDownloadState.Idle
                    }

                    updateDownloadState(StoreDownloadState.Verifying)

                    val actualSha = inlineDigest?.digest()?.joinToString("") { "%02x".format(it) }
                        ?: computeSha256(partialFile)

                    if (release.expectedSha256.isNotBlank() &&
                        !actualSha.equals(release.expectedSha256, ignoreCase = true)
                    ) {
                        partialFile.delete()
                        partialMetaFile.delete()
                        val failed = StoreDownloadState.Failed(
                            message = "SHA-256 verification failed. The downloaded APK may be corrupted or tampered with.",
                            canRetry = true,
                            release = release,
                        )
                        updateDownloadState(failed)
                        return failed
                    }

                    // Verify APK integrity, package name, versionCode, and signing cert compatibility.
                    when (val validation = validator.validate(
                        apkFile = partialFile,
                        expectedPackageName = expectedPackageName,
                        installedVersionCode = installedCode,
                        installedCertDigestsOverride = installedCertDigestsOverride,
                    )) {
                        is StoreApkValidationResult.Invalid -> {
                            partialFile.delete()
                            partialMetaFile.delete()
                            val failed = StoreDownloadState.Failed(
                                message = validation.reason,
                                canRetry = false,
                                release = release,
                            )
                            updateDownloadState(failed)
                            return failed
                        }
                        is StoreApkValidationResult.Valid -> {
                            if (targetFile.exists()) targetFile.delete()
                            if (!partialFile.renameTo(targetFile)) {
                                partialFile.copyTo(targetFile, overwrite = true)
                                partialFile.delete()
                            }
                            partialMetaFile.delete()
                            saveVerifiedMeta(release, targetFile, actualSha, validation)
                            val ready = StoreDownloadState.ReadyToInstall(targetFile.absolutePath, release)
                            updateDownloadState(ready)
                            return ready
                        }
                    }
                }
            } catch (_: RetryFromScratchException) {
                if (attempt < maxRetries) {
                    attempt++
                    continue
                }
                val failed = StoreDownloadState.Failed(
                    message = "Download interrupted. Check your connection and try again.",
                    canRetry = true,
                    release = release,
                )
                updateDownloadState(failed)
                return failed
            } catch (e: TransientDownloadException) {
                if (cancelRequested.get()) {
                    partialFile.delete()
                    partialMetaFile.delete()
                    updateDownloadState(StoreDownloadState.Idle)
                    return StoreDownloadState.Idle
                }
                if (attempt < maxRetries) {
                    attempt++
                    delay(400L * (1 shl (attempt - 1)))
                    continue
                }
                val failed = StoreDownloadState.Failed(
                    message = e.message ?: "Download interrupted. Tap Retry to resume.",
                    canRetry = true,
                    release = release,
                )
                updateDownloadState(failed)
                return failed
            } catch (e: IOException) {
                if (cancelRequested.get()) {
                    partialFile.delete()
                    partialMetaFile.delete()
                    updateDownloadState(StoreDownloadState.Idle)
                    return StoreDownloadState.Idle
                }
                if (attempt < maxRetries) {
                    attempt++
                    delay(400L * (1 shl (attempt - 1)))
                    continue
                }
                val failed = StoreDownloadState.Failed(
                    message = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Download interrupted. Check your connection and try again.",
                    canRetry = true,
                    release = release,
                )
                updateDownloadState(failed)
                return failed
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (cancelRequested.get()) {
                    partialFile.delete()
                    partialMetaFile.delete()
                    updateDownloadState(StoreDownloadState.Idle)
                    return StoreDownloadState.Idle
                }
                val failed = StoreDownloadState.Failed(
                    message = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Download interrupted. Check your connection and try again.",
                    canRetry = true,
                    release = release,
                )
                updateDownloadState(failed)
                return failed
            } finally {
                activeCall.set(null)
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean = canRequestPackageInstallsProvider()

    fun openUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
    }

    /**
     * Initiates a single installation attempt for a verified self-update APK.
     * Enforces one active installer launch per attempt, persists pending install state
     * across process death/recreation, and skips unnecessary 35MB PackageInstaller.Session
     * staging copies when Android still requires user confirmation via the system installer.
     */
    suspend fun installUpdate(
        filePath: String,
        forceRetry: Boolean = false,
        targetRelease: StoreReleaseInfo? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        initialize()
        installMutex.withLock {
            val file = File(filePath)
            val release = resolveReleaseForInstall(targetRelease)
            if (!file.exists() || file.length() <= 0L) {
                val msg = "Update APK file not found on device. Please download again."
                preferences.updateVerifiedStoreApkMetaJson("")
                cachedVerifiedMeta = null
                preferences.updatePendingStoreInstallJson("")
                updateDownloadState(StoreDownloadState.Failed(message = msg, canRetry = true, release = release))
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val (instName, instCode) = installedVersionProvider()
            val targetCode = release?.versionCode ?: cachedVerifiedMeta?.versionCode ?: 0L
            if (targetCode > 0L && instCode >= targetCode) {
                cleanupCompletedUpdateFiles()
                preferences.updatePendingStoreInstallJson("")
                preferences.updateVerifiedStoreApkMetaJson("")
                cachedVerifiedMeta = null
                if (release != null) {
                    updateDownloadState(StoreDownloadState.Installed(release, instCode))
                } else {
                    updateDownloadState(StoreDownloadState.Idle)
                }
                updateCheckStatus(StoreUpdateCheckStatus.UpToDate(instName, instCode, clockMs(), isFromCache = false))
                return@withContext Result.success(Unit)
            }

            val curDl = _downloadState.value
            if (!forceRetry && curDl is StoreDownloadState.InstallerOpened && curDl.filePath == filePath) {
                return@withContext Result.success(Unit)
            }

            val existingPending = decodePendingStoreInstall(preferences.getPendingStoreInstallJson())
            if (!forceRetry &&
                existingPending != null &&
                existingPending.filePath == filePath &&
                existingPending.stage == StoreUpdateStage.INSTALLER_OPENED.name
            ) {
                val pendingState = StoreDownloadState.InstallationPending(
                    filePath = filePath,
                    release = release ?: existingPending.release,
                    message = "Waiting for Android installation confirmation.",
                    wasCancelled = false,
                )
                preferences.updatePendingStoreInstallJson(
                    encodePendingStoreInstall(existingPending.copy(stage = StoreUpdateStage.INSTALLATION_PENDING.name))
                )
                updateDownloadState(pendingState)
                return@withContext Result.success(Unit)
            }

            if (!canRequestPackageInstalls()) {
                val msg = "Permission required: Enable \"Install unknown apps\" for ZENQ STORE, then tap Retry Install."
                updateDownloadState(
                    StoreDownloadState.Failed(
                        message = msg,
                        canRetry = true,
                        cachedFilePath = filePath,
                        release = release,
                    )
                )
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val effectiveRelease = release ?: StoreReleaseInfo(
                tagName = "latest",
                versionName = "",
                versionCode = targetCode.takeIf { it > 0L },
                releaseName = BrandConfig.APP_NAME,
                releaseNotes = "",
                publishedAt = "",
                assetName = file.name,
                downloadUrl = BrandConfig.ZENQ_LATEST_APK_URL,
                sizeBytes = file.length(),
                expectedSha256 = cachedVerifiedMeta?.sha256.orEmpty(),
                htmlUrl = BrandConfig.ZENQ_LATEST_RELEASE_URL,
            )

            val pendingRecord = PendingStoreInstall(
                releaseKey = effectiveRelease.uniqueKey,
                targetVersionCode = targetCode,
                targetVersionName = effectiveRelease.displayVersion,
                filePath = filePath,
                stage = StoreUpdateStage.INSTALLER_OPENED.name,
                openedAt = clockMs(),
                release = effectiveRelease,
            )
            preferences.updatePendingStoreInstallJson(encodePendingStoreInstall(pendingRecord))
            updateDownloadState(StoreDownloadState.InstallerOpened(filePath, effectiveRelease))

            val launchResult = if (installerLauncher != null) {
                installerLauncher.invoke(file)
            } else {
                val installer = appInstaller
                if (installer != null && installer.canUpdateWithoutUserAction(BrandConfig.APPLICATION_ID)) {
                    runCatching {
                        installer.installFile(
                            filePath = filePath,
                            appName = BrandConfig.APP_NAME,
                            packageName = BrandConfig.APPLICATION_ID,
                        )
                    }
                } else {
                    val direct = launchInstallerInternal(file)
                    if (direct.isSuccess || installer == null) {
                        direct
                    } else {
                        runCatching {
                            installer.installFile(
                                filePath = filePath,
                                appName = BrandConfig.APP_NAME,
                                packageName = BrandConfig.APPLICATION_ID,
                            )
                        }
                    }
                }
            }

            launchResult.onFailure { err ->
                preferences.updatePendingStoreInstallJson(
                    encodePendingStoreInstall(pendingRecord.copy(stage = StoreUpdateStage.FAILED.name))
                )
                val msg = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to launch Android installer."
                updateDownloadState(
                    StoreDownloadState.Failed(
                        message = msg,
                        canRetry = true,
                        cachedFilePath = filePath,
                        release = effectiveRelease,
                    )
                )
            }
            launchResult
        }
    }

    /**
     * Marks a self-update attempt as cancelled by user without clearing the verified APK or
     * automatically relaunching the installer.
     */
    suspend fun notifyInstallCancelled() = withContext(Dispatchers.IO) {
        installMutex.withLock {
            val pending = decodePendingStoreInstall(preferences.getPendingStoreInstallJson())
            val release = resolveReleaseForInstall(pending?.release) ?: return@withContext
            val filePath = pending?.filePath?.takeIf { it.isNotBlank() }
                ?: (_downloadState.value as? StoreDownloadState.InstallerOpened)?.filePath
                ?: (_downloadState.value as? StoreDownloadState.ReadyToInstall)?.filePath
                ?: File(updateDir(), SAFE_APK_FILE_NAME).absolutePath

            if (pending != null) {
                preferences.updatePendingStoreInstallJson(
                    encodePendingStoreInstall(pending.copy(stage = StoreUpdateStage.INSTALLATION_PENDING.name))
                )
            }
            updateDownloadState(
                StoreDownloadState.InstallationPending(
                    filePath = filePath,
                    release = release,
                    message = "Installation cancelled.",
                    wasCancelled = true,
                )
            )
        }
    }

    /**
     * Called when MainActivity resumes from Android's package installer or permissions screen.
     * Verifies actual installed versionCode and never auto-reopens the installer on cancel.
     */
    suspend fun reconcileAfterReturn() = withContext(Dispatchers.IO) {
        initialize()
        installMutex.withLock {
            val (instName, instCode) = installedVersionProvider()
            val pending = decodePendingStoreInstall(preferences.getPendingStoreInstallJson())
            if (pending != null) {
                if (pending.targetVersionCode > 0L && instCode >= pending.targetVersionCode) {
                    cleanupCompletedUpdateFiles()
                    preferences.updatePendingStoreInstallJson("")
                    preferences.updateVerifiedStoreApkMetaJson("")
                    cachedVerifiedMeta = null
                    notifier.cancelNotification()
                    updateDownloadState(StoreDownloadState.Installed(pending.release, instCode))
                    updateCheckStatus(
                        StoreUpdateCheckStatus.UpToDate(
                            installedVersionName = instName,
                            installedVersionCode = instCode,
                            checkedAt = clockMs(),
                            isFromCache = false,
                        )
                    )
                    return@withContext
                }
            }

            val curDl = _downloadState.value
            if (curDl is StoreDownloadState.InstallerOpened) {
                if (pending != null) {
                    preferences.updatePendingStoreInstallJson(
                        encodePendingStoreInstall(pending.copy(stage = StoreUpdateStage.INSTALLATION_PENDING.name))
                    )
                }
                updateDownloadState(
                    StoreDownloadState.InstallationPending(
                        filePath = curDl.filePath,
                        release = curDl.release,
                        message = "Waiting for Android installation confirmation.",
                        wasCancelled = false,
                    )
                )
            } else if (curDl is StoreDownloadState.ReadyToInstall) {
                val targetCode = curDl.release.versionCode ?: 0L
                if (targetCode > 0L && instCode >= targetCode) {
                    cleanupCompletedUpdateFiles()
                    preferences.updatePendingStoreInstallJson("")
                    preferences.updateVerifiedStoreApkMetaJson("")
                    cachedVerifiedMeta = null
                    notifier.cancelNotification()
                    updateDownloadState(StoreDownloadState.Installed(curDl.release, instCode))
                    updateCheckStatus(
                        StoreUpdateCheckStatus.UpToDate(
                            installedVersionName = instName,
                            installedVersionCode = instCode,
                            checkedAt = clockMs(),
                            isFromCache = false,
                        )
                    )
                }
            }
        }
    }

    /**
     * Launches Android's official package installer via FileProvider content URI.
     * Never attempts silent installation or bypasses Android security restrictions.
     */
    fun launchInstaller(filePath: String): Result<Unit> {
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) {
            val msg = "Update APK file not found on device. Please download again."
            updateDownloadState(StoreDownloadState.Failed(message = msg, canRetry = true))
            return Result.failure(IllegalStateException(msg))
        }
        if (!canRequestPackageInstalls()) {
            val msg = "Permission required: Enable \"Install unknown apps\" for ZENQ STORE, then tap Retry Install."
            updateDownloadState(StoreDownloadState.Failed(message = msg, canRetry = true, cachedFilePath = filePath))
            return Result.failure(IllegalStateException(msg))
        }
        return launchInstallerInternal(file).onFailure { err ->
            val msg = err.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Unable to launch Android installer."
            updateDownloadState(StoreDownloadState.Failed(message = msg, canRetry = true, cachedFilePath = filePath))
        }
    }

    private fun launchInstallerInternal(file: File): Result<Unit> = runCatching {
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
    }

    private fun resolveReleaseForInstall(explicit: StoreReleaseInfo?): StoreReleaseInfo? {
        if (explicit != null) return explicit
        return when (val dl = _downloadState.value) {
            is StoreDownloadState.ReadyToInstall -> dl.release
            is StoreDownloadState.InstallerOpened -> dl.release
            is StoreDownloadState.InstallationPending -> dl.release
            is StoreDownloadState.Installed -> dl.release
            is StoreDownloadState.Failed -> dl.release
            else -> null
        } ?: (_status.value as? StoreUpdateCheckStatus.UpdateAvailable)?.release
            ?: cachedRelease
    }

    private suspend fun saveVerifiedMeta(
        release: StoreReleaseInfo,
        targetFile: File,
        sha256: String,
        validation: StoreApkValidationResult.Valid,
    ) {
        val meta = VerifiedApkMeta(
            releaseKey = release.uniqueKey,
            filePath = targetFile.absolutePath,
            fileSize = targetFile.length(),
            lastModifiedMs = targetFile.lastModified(),
            sha256 = sha256,
            versionCode = validation.versionCode,
            versionName = validation.versionName,
        )
        cachedVerifiedMeta = meta
        preferences.updateVerifiedStoreApkMetaJson(encodeVerifiedApkMeta(meta))
    }

    private fun isVerifiedMetaMatching(
        meta: VerifiedApkMeta,
        release: StoreReleaseInfo,
        targetFile: File,
        installedCode: Long,
    ): Boolean {
        if (meta.releaseKey != release.uniqueKey) return false
        if (!targetFile.exists() || targetFile.length() <= 0L) return false
        if (targetFile.absolutePath != meta.filePath) return false
        if (targetFile.length() != meta.fileSize) return false
        if (targetFile.lastModified() != meta.lastModifiedMs) return false
        if (release.sizeBytes > 0L && targetFile.length() != release.sizeBytes) return false
        if (release.expectedSha256.isNotBlank() && !meta.sha256.equals(release.expectedSha256, ignoreCase = true)) {
            return false
        }
        if (release.versionCode != null && release.versionCode > 0L && meta.versionCode != release.versionCode) {
            return false
        }
        if (meta.versionCode <= installedCode) return false
        return true
    }

    private fun cleanupCompletedUpdateFiles() {
        runCatching { File(updateDir(), SAFE_APK_FILE_NAME).delete() }
        runCatching { partFile().delete() }
        runCatching { partMetaFile().delete() }
    }

    internal suspend fun parseLatestRelease(rawJson: String): StoreReleaseInfo? {
        val obj = JSONObject(rawJson)
        val tagName = obj.optString("tag_name").trim()
        val releaseName = obj.optString("name").trim()
        val body = obj.optString("body").trim()
        val publishedAt = obj.optString("published_at").trim()
        val htmlUrl = obj.optString("html_url").ifBlank { BrandConfig.ZENQ_LATEST_RELEASE_URL }
        val assets = obj.optJSONArray("assets")

        var metadataAssetUrl = ""
        var bestApkName = ""
        var bestApkUrl = ""
        var bestApkSize = 0L
        var bestApkDigest = ""

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val dl = asset.optString("browser_download_url").trim()
                val size = asset.optLong("size", 0L)
                val digest = asset.optString("digest").trim()
                    .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                    .orEmpty()
                if (name.equals("release-info.json", ignoreCase = true) && dl.isNotBlank()) {
                    metadataAssetUrl = dl
                }
                if (name.lowercase(Locale.US).endsWith(".apk") && dl.isNotBlank()) {
                    if (name.equals(EXPECTED_ASSET_NAME, ignoreCase = true)) {
                        bestApkName = name
                        bestApkUrl = dl
                        bestApkSize = size
                        bestApkDigest = digest
                    } else if (bestApkUrl.isBlank()) {
                        bestApkName = name
                        bestApkUrl = dl
                        bestApkSize = size
                        bestApkDigest = digest
                    }
                }
            }
        }

        // Parse primary fields from releases/latest JSON first to skip redundant 2nd HTTP redirect
        // to release-info.json whenever versionCode, versionName, and SHA-256 are already present.
        val bodyVersionName = extractVersionName(releaseName, tagName)
        val bodyVersionCode = extractVersionCodeFromBody(body)
        val bodyOrDigestSha = bestApkDigest.ifBlank { extractSha256FromBody(body, bestApkName) }

        val needsReleaseInfoFetch = bestApkUrl.isBlank() ||
            bodyVersionCode == null ||
            bodyOrDigestSha.isBlank() ||
            bodyVersionName.isBlank()

        var metaObj: JSONObject? = null
        if (needsReleaseInfoFetch &&
            metadataAssetUrl.isNotBlank() &&
            (!enforceTrustedHosts || isTrustedDownloadUrl(metadataAssetUrl))
        ) {
            metaObj = runCatching {
                val metaRaw = fetchText(metadataAssetUrl, accept = "application/json", bypassCache = false)
                JSONObject(metaRaw)
            }.getOrNull()
        }

        // Prefer direct GitHub API browser_download_url when available to save an extra redirect hop.
        val metaDownloadUrl = metaObj?.optString("downloadUrl")?.takeIf { it.isNotBlank() }.orEmpty()
        val apkUrl = bestApkUrl.ifBlank { metaDownloadUrl }
        val apkName = bestApkName.ifBlank {
            metaObj?.optString("assetName")?.takeIf { it.isNotBlank() }.orEmpty()
        }
        if (apkUrl.isBlank()) return null

        val metaVersionName = metaObj?.optString("versionName")?.trim().orEmpty()
        val parsedVersionName = metaVersionName.ifBlank { bodyVersionName }
        val metaVersionCode = metaObj?.takeIf { it.has("versionCode") && !it.isNull("versionCode") }
            ?.optLong("versionCode", 0L)
            ?.takeIf { it > 0L }
        val parsedVersionCode = metaVersionCode ?: bodyVersionCode
        val parsedSize = metaObj?.optLong("sizeBytes", 0L)?.takeIf { it > 0L } ?: bestApkSize
        val parsedSha = metaObj?.optString("sha256")?.trim().orEmpty()
            .ifBlank { bodyOrDigestSha }
            .ifBlank { extractSha256FromBody(body, apkName) }
        val parsedNotes = metaObj?.optString("notes")?.trim().orEmpty()
            .ifBlank { extractCleanNotes(body) }
        val parsedPublished = metaObj?.optString("publishedAt")?.trim().orEmpty()
            .ifBlank { publishedAt }

        return StoreReleaseInfo(
            tagName = metaObj?.optString("tag")?.takeIf { it.isNotBlank() } ?: tagName,
            versionName = parsedVersionName,
            versionCode = parsedVersionCode,
            releaseName = metaObj?.optString("name")?.takeIf { it.isNotBlank() } ?: releaseName,
            releaseNotes = parsedNotes,
            publishedAt = parsedPublished,
            assetName = apkName.ifBlank { EXPECTED_ASSET_NAME },
            downloadUrl = apkUrl,
            sizeBytes = parsedSize,
            expectedSha256 = parsedSha,
            htmlUrl = htmlUrl,
        )
    }

    private fun fetchText(url: String, accept: String, bypassCache: Boolean): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", BrandConfig.USER_AGENT)
            .header("Accept", accept)
        if (bypassCache) {
            builder.header("Cache-Control", "no-cache")
        }
        networkClient.httpClient.newCall(builder.build()).execute().use { resp ->
            networkClient.recordRateLimit(ForgeType.GITHUB, resp)
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} from $url")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun updateDir(): File {
        val external = context.getExternalFilesDir(null)
        return File(external ?: context.filesDir, "store-updates")
    }

    private fun partFile(): File = File(updateDir(), "$SAFE_APK_FILE_NAME.part")

    private fun partMetaFile(): File = File(updateDir(), "$SAFE_APK_FILE_NAME.part.meta")

    private class InvalidReleaseMetadataException(message: String) : IllegalStateException(message)

    private class RetryFromScratchException : Exception()

    private class TransientDownloadException(message: String) : IOException(message)

    companion object {
        const val EXPECTED_ASSET_NAME = "Zenq-Store-latest.apk"
        const val SAFE_APK_FILE_NAME = "Zenq-Store-latest.apk"
        const val DEFAULT_LATEST_API_URL =
            "https://api.github.com/repos/${BrandConfig.ZENQ_GITHUB_REPO}/releases/latest"
        val DEFAULT_RELEASE_INFO_ENDPOINTS: List<String> = listOf(
            BrandConfig.ZENQ_RELEASE_INFO_RAW_URL,
            BrandConfig.ZENQ_RELEASE_INFO_ASSET_URL,
        )
        const val AUTO_CHECK_COOLDOWN_MS = 30 * 60 * 1000L
        const val ERROR_BACKOFF_MS = 2 * 60 * 1000L
        private const val METADATA_BRANCH_404_TTL_MS = 6 * 60 * 60 * 1000L
        private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 15 * 60 * 1000L
        private const val MIN_RATE_LIMIT_COOLDOWN_MS = 10 * 1000L
        private const val MAX_RATE_LIMIT_COOLDOWN_MS = 2 * 60 * 60 * 1000L
        private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

        fun formatRateLimitMessage(retryAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
            val remainingMs = (retryAtMs - nowMs).coerceAtLeast(0L)
            if (remainingMs <= 0L) {
                return "GitHub API rate limit reached. You can retry now."
            }
            val remainingMin = ((remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            val clockText = runCatching {
                java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(retryAtMs))
            }.getOrDefault("")
            return if (clockText.isNotBlank()) {
                "GitHub API rate limit reached. Retry available in ${remainingMin}m (around $clockText)."
            } else {
                "GitHub API rate limit reached. Retry available in ${remainingMin}m."
            }
        }

        internal fun parseReleaseInfoJson(
            rawJson: String,
            enforceTrustedHosts: Boolean = true,
        ): StoreReleaseInfo? {
            if (rawJson.isBlank()) return null
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val pkg = obj.optString("packageName").trim()
            if (pkg.isNotBlank() && !pkg.equals(BrandConfig.APPLICATION_ID, ignoreCase = true)) {
                return null
            }
            val downloadUrl = obj.optString("downloadUrl").trim()
            if (downloadUrl.isBlank()) return null
            if (enforceTrustedHosts && !isTrustedDownloadUrl(downloadUrl)) return null

            val versionName = obj.optString("versionName").trim()
            val versionCode = obj.takeIf { it.has("versionCode") && !it.isNull("versionCode") }
                ?.optLong("versionCode", 0L)
                ?.takeIf { it > 0L }
            if (versionName.isBlank() && versionCode == null) return null

            val sha256 = obj.optString("sha256").trim().lowercase(Locale.US)
            if (sha256.isNotBlank() && !SHA256_REGEX.matches(sha256)) return null

            val tag = obj.optString("tag").trim().ifBlank {
                if (versionName.isNotBlank()) "v$versionName" else "latest"
            }
            val assetName = obj.optString("assetName").trim().ifBlank { EXPECTED_ASSET_NAME }
            val name = obj.optString("name").trim().ifBlank { "${BrandConfig.APP_NAME} v$versionName" }
            val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
            val publishedAt = obj.optString("publishedAt").trim()
            val notes = obj.optString("notes").trim().take(1200)
            val htmlUrl = obj.optString("htmlUrl").trim().ifBlank { BrandConfig.ZENQ_LATEST_RELEASE_URL }

            return StoreReleaseInfo(
                tagName = tag,
                versionName = versionName,
                versionCode = versionCode,
                releaseName = name,
                releaseNotes = notes,
                publishedAt = publishedAt,
                assetName = assetName,
                downloadUrl = downloadUrl,
                sizeBytes = sizeBytes,
                expectedSha256 = sha256,
                htmlUrl = htmlUrl,
            )
        }

        /**
         * Primary comparison uses versionCode whenever provided by release metadata / body;
         * falls back to semantic versionName comparison otherwise.
         */
        fun isNewerRelease(
            installedVersionName: String,
            installedVersionCode: Long,
            release: StoreReleaseInfo,
        ): Boolean {
            val remoteCode = release.versionCode
            if (remoteCode != null && remoteCode > 0L) {
                return remoteCode > installedVersionCode
            }
            val remoteVer = release.displayVersion
            if (remoteVer.isBlank()) return false
            return VersionUtils.isUpdateAvailable(
                installedVersion = installedVersionName,
                latestVersion = remoteVer,
                allowDowngrade = false,
            )
        }

        fun isTrustedDownloadUrl(url: String): Boolean {
            val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
            val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "https") return false
            val host = parsed.host?.lowercase(Locale.US) ?: return false
            val path = parsed.path.orEmpty()
            val repoSlug = BrandConfig.ZENQ_GITHUB_REPO.lowercase(Locale.US)
            return when (host) {
                "github.com" -> path.lowercase(Locale.US).startsWith("/$repoSlug/")
                "api.github.com" -> path.lowercase(Locale.US).startsWith("/repos/$repoSlug/")
                "objects.githubusercontent.com",
                "release-assets.githubusercontent.com",
                "github-releases.githubusercontent.com" -> true
                else -> false
            }
        }

        internal fun encodeReleaseInfo(r: StoreReleaseInfo): String = JSONObject().apply {
            put("tagName", r.tagName)
            put("versionName", r.versionName)
            if (r.versionCode != null) put("versionCode", r.versionCode)
            put("releaseName", r.releaseName)
            put("releaseNotes", r.releaseNotes)
            put("publishedAt", r.publishedAt)
            put("assetName", r.assetName)
            put("downloadUrl", r.downloadUrl)
            put("sizeBytes", r.sizeBytes)
            put("expectedSha256", r.expectedSha256)
            put("htmlUrl", r.htmlUrl)
            put("etag", r.etag)
            put("lastModified", r.lastModified)
        }.toString()

        internal fun decodeReleaseInfo(raw: String): StoreReleaseInfo? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val dl = obj.optString("downloadUrl")
                if (dl.isBlank()) return@runCatching null
                StoreReleaseInfo(
                    tagName = obj.optString("tagName"),
                    versionName = obj.optString("versionName"),
                    versionCode = if (obj.has("versionCode") && !obj.isNull("versionCode")) obj.optLong("versionCode") else null,
                    releaseName = obj.optString("releaseName"),
                    releaseNotes = obj.optString("releaseNotes"),
                    publishedAt = obj.optString("publishedAt"),
                    assetName = obj.optString("assetName"),
                    downloadUrl = dl,
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    expectedSha256 = obj.optString("expectedSha256"),
                    htmlUrl = obj.optString("htmlUrl"),
                    etag = obj.optString("etag"),
                    lastModified = obj.optString("lastModified"),
                )
            }.getOrNull()
        }

        internal fun encodeVerifiedApkMeta(m: VerifiedApkMeta): String = JSONObject().apply {
            put("releaseKey", m.releaseKey)
            put("filePath", m.filePath)
            put("fileSize", m.fileSize)
            put("lastModifiedMs", m.lastModifiedMs)
            put("sha256", m.sha256)
            put("versionCode", m.versionCode)
            put("versionName", m.versionName)
        }.toString()

        internal fun decodeVerifiedApkMeta(raw: String): VerifiedApkMeta? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val fp = obj.optString("filePath")
                if (fp.isBlank()) return@runCatching null
                VerifiedApkMeta(
                    releaseKey = obj.optString("releaseKey"),
                    filePath = fp,
                    fileSize = obj.optLong("fileSize", 0L),
                    lastModifiedMs = obj.optLong("lastModifiedMs", 0L),
                    sha256 = obj.optString("sha256"),
                    versionCode = obj.optLong("versionCode", 0L),
                    versionName = obj.optString("versionName"),
                )
            }.getOrNull()
        }

        internal fun encodePendingStoreInstall(p: PendingStoreInstall): String = JSONObject().apply {
            put("releaseKey", p.releaseKey)
            put("targetVersionCode", p.targetVersionCode)
            put("targetVersionName", p.targetVersionName)
            put("filePath", p.filePath)
            put("stage", p.stage)
            put("openedAt", p.openedAt)
            put("release", encodeReleaseInfo(p.release))
        }.toString()

        internal fun decodePendingStoreInstall(raw: String): PendingStoreInstall? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val rel = decodeReleaseInfo(obj.optString("release")) ?: return@runCatching null
                PendingStoreInstall(
                    releaseKey = obj.optString("releaseKey"),
                    targetVersionCode = obj.optLong("targetVersionCode", 0L),
                    targetVersionName = obj.optString("targetVersionName"),
                    filePath = obj.optString("filePath"),
                    stage = obj.optString("stage"),
                    openedAt = obj.optLong("openedAt", 0L),
                    release = rel,
                )
            }.getOrNull()
        }

        internal fun extractVersionName(releaseName: String, tagName: String): String {
            val fromName = Regex("""v?(\d+\.\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)""")
                .find(releaseName)?.groupValues?.getOrNull(1)
            if (!fromName.isNullOrBlank()) return fromName
            if (!tagName.equals("latest", ignoreCase = true)) {
                return tagName.removePrefix("v").removePrefix("V")
            }
            return ""
        }

        internal fun extractVersionCodeFromBody(body: String): Long? {
            val match = Regex(
                """(?:\|\s*\*{0,2}Version Code\*{0,2}\s*\|\s*|Version Code\*{0,2}\s*[:=]\s*)`?(\d+)`?""",
                RegexOption.IGNORE_CASE,
            ).find(body) ?: return null
            return match.groupValues.getOrNull(1)?.toLongOrNull()
        }

        internal fun extractSha256FromBody(body: String, assetName: String): String {
            if (body.isBlank()) return ""
            if (assetName.isNotBlank()) {
                val escaped = Regex.escape(assetName)
                Regex("""\b([0-9a-fA-F]{64})\s+\*?$escaped\b""", RegexOption.IGNORE_CASE)
                    .find(body)?.groupValues?.getOrNull(1)?.let { return it.lowercase(Locale.US) }
            }
            Regex("""SHA-?256[^\n0-9a-fA-F]{0,20}([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)
                .find(body)?.groupValues?.getOrNull(1)?.let { return it.lowercase(Locale.US) }
            return ""
        }

        internal fun extractCleanNotes(body: String): String {
            return body.lines()
                .filterNot { line ->
                    line.trim().startsWith("|") ||
                        line.contains("SHA-256 Checksums", ignoreCase = true) ||
                        line.trim().startsWith("```") ||
                        line.contains("Latest Stable Link", ignoreCase = true)
                }
                .joinToString("\n")
                .trim()
                .take(1200)
        }

        private fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            return Regex("""bytes\s+\d+-\d+/(\d+)""").find(header)?.groupValues?.getOrNull(1)?.toLongOrNull()
        }

        private fun computeSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(512 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
