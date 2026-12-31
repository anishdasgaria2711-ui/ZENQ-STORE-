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
import com.example.domain.VersionUtils
import com.example.platform.AppInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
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
 * `release-info.json`, validates trusted URLs, downloads with Range resume & SHA-256 checks,
 * validates APK package/version/signing cert compatibility, and installs via fast
 * PackageInstaller sessions or Android's system installer fallback.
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
) {
    private val _status = MutableStateFlow<StoreUpdateCheckStatus>(StoreUpdateCheckStatus.Idle)
    val status: StateFlow<StoreUpdateCheckStatus> = _status.asStateFlow()

    private val _downloadState = MutableStateFlow<StoreDownloadState>(StoreDownloadState.Idle)
    val downloadState: StateFlow<StoreDownloadState> = _downloadState.asStateFlow()

    private val activeCall = AtomicReference<Call?>(null)
    private val cancelRequested = AtomicBoolean(false)
    private val downloadMutex = Mutex()

    val lastCheckAt = preferences.lastStoreUpdateCheckAt

    suspend fun checkForUpdate(
        notifyUser: Boolean = false,
        bypassCache: Boolean = false,
        installedVersionNameOverride: String? = null,
        installedVersionCodeOverride: Long? = null,
    ): StoreUpdateCheckStatus = withContext(Dispatchers.IO) {
        val installedName = installedVersionNameOverride ?: StoreApkValidator.getInstalledVersionName(context)
        val installedCode = installedVersionCodeOverride ?: StoreApkValidator.getInstalledVersionCode(context)

        if (!bypassCache) {
            val lastAt = preferences.getLastStoreUpdateCheckAt()
            val current = _status.value
            if (current !is StoreUpdateCheckStatus.Idle &&
                current !is StoreUpdateCheckStatus.Error &&
                System.currentTimeMillis() - lastAt < AUTO_CHECK_COOLDOWN_MS
            ) {
                return@withContext current
            }
        }

        _status.value = StoreUpdateCheckStatus.Checking
        val checkedAt = System.currentTimeMillis()

        val result = runCatching {
            val releaseJson = fetchText(
                url = latestReleaseApiUrl,
                accept = "application/vnd.github+json",
                bypassCache = bypassCache,
            )
            val parsed = parseLatestRelease(releaseJson)
                ?: throw IllegalStateException("No compatible Zenq-Store-latest.apk asset found in the latest GitHub release.")
            parsed
        }

        result.fold(
            onSuccess = { release ->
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
                    )
                    _status.value = newStatus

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
                    val upToDate = StoreUpdateCheckStatus.UpToDate(
                        installedVersionName = installedName,
                        installedVersionCode = installedCode,
                        checkedAt = checkedAt,
                    )
                    _status.value = upToDate
                    upToDate
                }
            },
            onFailure = { err ->
                if (err is CancellationException) throw err
                val friendly = when {
                    err.message?.contains("404") == true ->
                        "No published GitHub release found yet. Check back after the first release build completes."
                    err.message?.contains("403") == true || err.message?.contains("429") == true ->
                        "GitHub API rate limit reached. Please try again in a few minutes."
                    else -> "Unable to check for updates. Please try again."
                }
                val errStatus = StoreUpdateCheckStatus.Error(message = friendly, checkedAt = checkedAt)
                _status.value = errStatus
                errStatus
            }
        )
    }

    suspend fun dismissUpdate(release: StoreReleaseInfo) {
        preferences.updateDismissedStoreUpdateKey(release.uniqueKey)
        val current = _status.value
        if (current is StoreUpdateCheckStatus.UpdateAvailable && current.release.uniqueKey == release.uniqueKey) {
            _status.value = current.copy(isDismissed = true)
        }
        notifier.cancelNotification()
    }

    fun resetDownloadState() {
        val current = _downloadState.value
        if (current is StoreDownloadState.Downloading || current is StoreDownloadState.Verifying) {
            return
        }
        _downloadState.value = StoreDownloadState.Idle
    }

    fun cancelDownload() {
        cancelRequested.set(true)
        activeCall.getAndSet(null)?.cancel()
        val current = _downloadState.value
        if (current is StoreDownloadState.Downloading || current is StoreDownloadState.Verifying) {
            _downloadState.value = StoreDownloadState.Idle
        }
        runCatching { partFile().delete() }
        runCatching { partMetaFile().delete() }
    }

    suspend fun downloadAndVerify(
        release: StoreReleaseInfo,
        expectedPackageName: String = BrandConfig.APPLICATION_ID,
        installedVersionCodeOverride: Long? = null,
        installedCertDigestsOverride: Set<String>? = null,
    ): StoreDownloadState = withContext(Dispatchers.IO) {
        if (!downloadMutex.tryLock()) {
            return@withContext _downloadState.value
        }
        try {
            if (enforceTrustedHosts && !isTrustedDownloadUrl(release.downloadUrl)) {
                val failed = StoreDownloadState.Failed(
                    message = "Blocked untrusted update download URL.",
                    canRetry = false,
                )
                _downloadState.value = failed
                return@withContext failed
            }

            val dir = updateDir().apply { mkdirs() }
            val targetFile = File(dir, SAFE_APK_FILE_NAME)
            val partialFile = partFile()
            val partialMetaFile = partMetaFile()
            val installedCode = installedVersionCodeOverride ?: StoreApkValidator.getInstalledVersionCode(context)

            // Reuse an already-downloaded, verified APK matching this release so repeated taps install immediately.
            if (targetFile.exists() && targetFile.length() > 0L) {
                val sizeOk = release.sizeBytes <= 0L || targetFile.length() == release.sizeBytes
                val shaOk = release.expectedSha256.isBlank() ||
                    computeSha256(targetFile).equals(release.expectedSha256, ignoreCase = true)
                if (sizeOk && shaOk) {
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
                            val ready = StoreDownloadState.ReadyToInstall(targetFile.absolutePath, release)
                            _downloadState.value = ready
                            return@withContext ready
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
                )
                _downloadState.value = failed
                return@withContext failed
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
            val maxRetries = 2
            var attempt = 0

            while (true) {
                var existingBytes = if (partialFile.exists()) partialFile.length() else 0L
                if (release.sizeBytes > 0L && existingBytes >= release.sizeBytes) {
                    partialFile.delete()
                    existingBytes = 0L
                }

                _downloadState.value = StoreDownloadState.Downloading(
                    downloadedBytes = existingBytes,
                    totalBytes = release.sizeBytes,
                    speedBytesPerSec = 0L,
                    progress = if (release.sizeBytes > 0L) (existingBytes.toFloat() / release.sizeBytes).coerceIn(0f, 1f) else 0f,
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
                        val inlineDigest = if (!isResumed && release.expectedSha256.isNotBlank()) {
                            MessageDigest.getInstance("SHA-256")
                        } else null
                        val startTime = System.currentTimeMillis()
                        var lastEmit = 0L

                        body.byteStream().use { input ->
                            BufferedOutputStream(FileOutputStream(partialFile, isResumed), 1024 * 1024).use { output ->
                                while (true) {
                                    if (cancelRequested.get()) {
                                        partialFile.delete()
                                        partialMetaFile.delete()
                                        _downloadState.value = StoreDownloadState.Idle
                                        return@withContext StoreDownloadState.Idle
                                    }
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    inlineDigest?.update(buffer, 0, read)
                                    downloaded += read

                                    val now = System.currentTimeMillis()
                                    if (lastEmit == 0L || now - lastEmit >= 120L) {
                                        lastEmit = now
                                        val elapsedSec = ((now - startTime) / 1000.0).coerceAtLeast(0.1)
                                        val speed = ((downloaded - existingBytes) / elapsedSec).toLong().coerceAtLeast(0L)
                                        val pct = if (totalBytes > 0L) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                                        _downloadState.value = StoreDownloadState.Downloading(
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = speed,
                                            progress = pct,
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
                            _downloadState.value = StoreDownloadState.Idle
                            return@withContext StoreDownloadState.Idle
                        }

                        _downloadState.value = StoreDownloadState.Verifying

                        // Optional SHA-256 verification when published in release-info.json / release notes.
                        if (release.expectedSha256.isNotBlank()) {
                            val actualSha = inlineDigest?.digest()?.joinToString("") { "%02x".format(it) }
                                ?: computeSha256(partialFile)
                            if (!actualSha.equals(release.expectedSha256, ignoreCase = true)) {
                                partialFile.delete()
                                partialMetaFile.delete()
                                val failed = StoreDownloadState.Failed(
                                    message = "SHA-256 verification failed. The downloaded APK may be corrupted or tampered with.",
                                    canRetry = true,
                                )
                                _downloadState.value = failed
                                return@withContext failed
                            }
                        }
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
                            )
                            _downloadState.value = failed
                            return@withContext failed
                        }
                        is StoreApkValidationResult.Valid -> {
                            if (targetFile.exists()) targetFile.delete()
                            if (!partialFile.renameTo(targetFile)) {
                                partialFile.copyTo(targetFile, overwrite = true)
                                partialFile.delete()
                            }
                            partialMetaFile.delete()
                            val ready = StoreDownloadState.ReadyToInstall(targetFile.absolutePath, release)
                            _downloadState.value = ready
                            return@withContext ready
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
                    )
                    _downloadState.value = failed
                    return@withContext failed
                } catch (e: TransientDownloadException) {
                    if (cancelRequested.get()) {
                        partialFile.delete()
                        partialMetaFile.delete()
                        _downloadState.value = StoreDownloadState.Idle
                        return@withContext StoreDownloadState.Idle
                    }
                    if (attempt < maxRetries) {
                        attempt++
                        delay(250L * attempt)
                        continue
                    }
                    val failed = StoreDownloadState.Failed(
                        message = e.message ?: "Download interrupted. Tap Retry to resume.",
                        canRetry = true,
                    )
                    _downloadState.value = failed
                    return@withContext failed
                } catch (e: IOException) {
                    if (cancelRequested.get()) {
                        partialFile.delete()
                        partialMetaFile.delete()
                        _downloadState.value = StoreDownloadState.Idle
                        return@withContext StoreDownloadState.Idle
                    }
                    if (attempt < maxRetries) {
                        attempt++
                        delay(250L * attempt)
                        continue
                    }
                    val failed = StoreDownloadState.Failed(
                        message = e.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Download interrupted. Check your connection and try again.",
                        canRetry = true,
                    )
                    _downloadState.value = failed
                    return@withContext failed
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (cancelRequested.get()) {
                        partialFile.delete()
                        partialMetaFile.delete()
                        _downloadState.value = StoreDownloadState.Idle
                        return@withContext StoreDownloadState.Idle
                    }
                    val failed = StoreDownloadState.Failed(
                        message = e.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Download interrupted. Check your connection and try again.",
                        canRetry = true,
                    )
                    _downloadState.value = failed
                    return@withContext failed
                } finally {
                    activeCall.set(null)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            _downloadState.value
        } finally {
            downloadMutex.unlock()
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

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
     * Installs a verified self-update APK using fast PackageInstaller sessions when available
     * (enabling USER_ACTION_NOT_REQUIRED on Android 12+ updates owned by ZENQ STORE and instant
     * pre-staged prompts otherwise), with FileProvider ACTION_VIEW as immediate fallback.
     */
    suspend fun installUpdate(filePath: String): Result<Unit> {
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) {
            val msg = "Update APK file not found on device. Please download again."
            _downloadState.value = StoreDownloadState.Failed(message = msg, canRetry = true)
            return Result.failure(IllegalStateException(msg))
        }
        if (!canRequestPackageInstalls()) {
            val msg = "Permission required: Enable \"Install unknown apps\" for ZENQ STORE, then tap Retry Install."
            _downloadState.value = StoreDownloadState.Failed(message = msg, canRetry = true)
            return Result.failure(IllegalStateException(msg))
        }
        val installer = appInstaller
        if (installer != null) {
            val staged = runCatching {
                installer.installFile(
                    filePath = filePath,
                    appName = BrandConfig.APP_NAME,
                    packageName = BrandConfig.APPLICATION_ID,
                )
            }
            if (staged.isSuccess) return Result.success(Unit)
        }
        return launchInstaller(filePath)
    }

    /**
     * Launches Android's official package installer via FileProvider content URI.
     * Never attempts silent installation or bypasses Android security restrictions.
     */
    fun launchInstaller(filePath: String): Result<Unit> {
        val file = File(filePath)
        if (!file.exists() || file.length() <= 0L) {
            val msg = "Update APK file not found on device. Please download again."
            _downloadState.value = StoreDownloadState.Failed(message = msg, canRetry = true)
            return Result.failure(IllegalStateException(msg))
        }
        if (!canRequestPackageInstalls()) {
            val msg = "Permission required: Enable \"Install unknown apps\" for ZENQ STORE, then tap Retry Install."
            _downloadState.value = StoreDownloadState.Failed(message = msg, canRetry = true)
            return Result.failure(IllegalStateException(msg))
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
        }.onFailure { err ->
            val msg = err.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Unable to launch Android installer."
            _downloadState.value = StoreDownloadState.Failed(message = msg, canRetry = true)
        }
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
                val metaRaw = fetchText(metadataAssetUrl, accept = "application/json", bypassCache = true)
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
            networkClient.recordRateLimit(com.example.domain.ForgeType.GITHUB, resp)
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

    private class RetryFromScratchException : Exception()

    private class TransientDownloadException(message: String) : IOException(message)

    companion object {
        const val EXPECTED_ASSET_NAME = "Zenq-Store-latest.apk"
        const val SAFE_APK_FILE_NAME = "Zenq-Store-latest.apk"
        const val DEFAULT_LATEST_API_URL =
            "https://api.github.com/repos/${BrandConfig.ZENQ_GITHUB_REPO}/releases/latest"
        private const val AUTO_CHECK_COOLDOWN_MS = 60 * 1000L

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

