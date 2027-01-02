package com.example.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.store.StoreId
import com.example.core.store.StoreSourceIds
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadProvenanceDao
import com.example.data.local.DownloadRecordEntity
import com.example.data.network.NetworkClient
import com.example.domain.DownloadStatus
import com.example.domain.DownloadTask
import com.example.domain.VersionUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

class DownloadEngine(
    private val context: Context,
    private val networkClient: NetworkClient,
    private val downloadDao: DownloadDao,
    private val downloadProvenanceDao: DownloadProvenanceDao? = null,
    private val onDownloadCompleted: suspend (DownloadTask) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val taskLock = Any()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val controlActions = ConcurrentHashMap<String, DownloadStatus>()
    private val expectedSignerByTaskId = ConcurrentHashMap<String, String>()
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    @Volatile
    private var maxConcurrent = 3

    @Volatile
    private var wifiOnly = false

    @Volatile
    private var semaphore = Semaphore(3)

    @Volatile
    private var foregroundServiceActive = false

    private val downloadDir: File by lazy {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    init {
        scope.launch {
            try {
                val saved = downloadDao.observeAll().first().map { it.toDomain() }
                // Reset any previously interrupted DOWNLOADING/QUEUED tasks cleanly to PAUSED on restart
                val restored = saved.map { task ->
                    if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                        val target = File(task.filePath)
                        val staging = partFileFor(target)
                        val diskBytes = when {
                            staging.exists() -> staging.length()
                            target.exists() -> target.length()
                            else -> task.downloadedBytes
                        }
                        val fixed = task.copy(
                            status = DownloadStatus.PAUSED,
                            downloadedBytes = diskBytes,
                            speedBytesPerSec = 0L,
                            errorMessage = "Paused after app restart. Tap resume to continue.",
                        )
                        downloadDao.upsert(fixed.toEntity())
                        persistProvenance(fixed)
                        fixed
                    } else task
                }
                synchronized(taskLock) {
                    val existingIds = _tasks.value.mapTo(mutableSetOf()) { it.id }
                    _tasks.value = _tasks.value + restored.filter { it.id !in existingIds }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                android.util.Log.w("DownloadEngine", "Failed to restore saved downloads on startup", e)
            }
        }
    }

    fun updateLimits(concurrentLimit: Int, wifiOnlyEnabled: Boolean) {
        val safeLimit = concurrentLimit.coerceIn(1, 4)
        if (safeLimit != maxConcurrent) {
            maxConcurrent = safeLimit
            semaphore = Semaphore(safeLimit)
        }
        wifiOnly = wifiOnlyEnabled
    }

    fun enqueue(
        appId: String,
        appName: String,
        packageName: String,
        version: String,
        url: String,
        fileName: String,
        expectedSize: Long = 0L,
        iconUrl: String = "",
        expectedSha256: String = "",
        storeId: String = StoreId.COMMUNITY_HUB.name,
        sourceId: String = StoreSourceIds.ORION_DATA,
        releaseKey: String = "",
        expectedSignerSha256: String = "",
        versionCode: Long = 0L,
    ): DownloadTask {
        val computedReleaseKey = releaseKey.ifBlank {
            buildReleaseKey(storeId, sourceId, packageName.ifBlank { appId }, version, url)
        }
        val task = synchronized(taskLock) {
            val existing = _tasks.value.firstOrNull { task ->
                val isRunning = task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.DOWNLOADING
                if (isRunning) {
                    val sameVersion = version.isBlank() || task.version.isBlank() || task.version == version
                    (task.releaseKey.isNotBlank() && task.releaseKey == computedReleaseKey) ||
                        task.url == url ||
                        (appId.isNotBlank() && task.appId == appId && sameVersion) ||
                        (packageName.isNotBlank() && task.packageName == packageName && sameVersion)
                } else if (task.status == DownloadStatus.COMPLETED) {
                    val file = File(task.filePath)
                    val versionMatch = version.isBlank() || task.version == version
                    val shaMatch = expectedSha256.isBlank() || task.expectedSha256.isBlank() ||
                        task.expectedSha256.equals(expectedSha256, ignoreCase = true)
                    file.exists() && file.length() > 0L && task.url == url && versionMatch && shaMatch
                } else false
            }
            if (existing != null) return@synchronized existing

            val safeFileName = fileName.replace(Regex("[^A-Za-z0-9._\\-]"), "_").ifBlank { "${appId}.apk" }
            val targetFile = File(downloadDir, "${System.currentTimeMillis()}_$safeFileName")
            val newTask = DownloadTask(
                id = UUID.randomUUID().toString(),
                appId = appId,
                appName = appName,
                packageName = packageName,
                version = version,
                url = url,
                fileName = safeFileName,
                filePath = targetFile.absolutePath,
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                totalBytes = expectedSize,
                expectedSha256 = expectedSha256.trim().lowercase(),
                iconUrl = iconUrl,
                storeId = storeId,
                sourceId = sourceId,
                releaseKey = computedReleaseKey,
                versionCode = versionCode,
            )
            controlActions.remove(newTask.id)
            replaceTaskLocked(newTask)
            newTask
        }

        // If an existing task was returned, we don't start a duplicate job
        if (expectedSignerSha256.isNotBlank()) {
            expectedSignerByTaskId[task.id] = expectedSignerSha256.trim().lowercase()
        }
        if (task.status == DownloadStatus.QUEUED && !activeJobs.containsKey(task.id)) {
            scope.launch {
                runCatching { downloadDao.upsert(task.toEntity()) }
                persistProvenance(task)
            }
            startJob(task.id)
        }
        return task
    }

    fun pause(taskId: String) {
        val shouldAbort = synchronized(taskLock) {
            val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
            if (task.status != DownloadStatus.DOWNLOADING && task.status != DownloadStatus.QUEUED) {
                return
            }
            controlActions[taskId] = DownloadStatus.PAUSED
            val target = File(task.filePath)
            val staging = partFileFor(target)
            val bytesOnDisk = when {
                staging.exists() -> staging.length()
                target.exists() -> target.length()
                else -> task.downloadedBytes
            }
            val updated = task.copy(
                status = DownloadStatus.PAUSED,
                downloadedBytes = maxOf(task.downloadedBytes, bytesOnDisk),
                speedBytesPerSec = 0L,
                errorMessage = null,
            )
            replaceTaskLocked(updated)
            updated
        }
        scope.launch {
            runCatching { downloadDao.upsert(shouldAbort.toEntity()) }
            persistProvenance(shouldAbort)
        }
        activeCalls.remove(taskId)?.cancel()
        activeJobs.remove(taskId)?.cancel()
        refreshNotification()
    }

    fun resume(taskId: String) {
        val queuedTask = synchronized(taskLock) {
            val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
            if (task.status != DownloadStatus.PAUSED &&
                task.status != DownloadStatus.FAILED &&
                task.status != DownloadStatus.CANCELLED
            ) {
                return
            }
            controlActions.remove(taskId)
            val updated = task.copy(
                status = DownloadStatus.QUEUED,
                errorMessage = null,
                speedBytesPerSec = 0L,
            )
            replaceTaskLocked(updated)
            updated
        }
        scope.launch { runCatching { downloadDao.upsert(queuedTask.toEntity()) } }
        startJob(taskId)
    }

    fun cancel(taskId: String) {
        val cancelledTask = synchronized(taskLock) {
            val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
            controlActions[taskId] = DownloadStatus.CANCELLED
            val updated = task.copy(
                status = DownloadStatus.CANCELLED,
                speedBytesPerSec = 0L,
                downloadedBytes = 0L,
                errorMessage = null,
            )
            replaceTaskLocked(updated)
            updated
        }
        scope.launch {
            runCatching { downloadDao.upsert(cancelledTask.toEntity()) }
            persistProvenance(cancelledTask)
        }
        activeCalls.remove(taskId)?.cancel()
        activeJobs.remove(taskId)?.cancel()
        runCatching {
            val target = File(cancelledTask.filePath)
            partFileFor(target).delete()
            target.delete()
        }
        refreshNotification()
    }

    fun remove(taskId: String) {
        controlActions[taskId] = DownloadStatus.CANCELLED
        activeCalls.remove(taskId)?.cancel()
        activeJobs.remove(taskId)?.cancel()
        val task = synchronized(taskLock) {
            val found = _tasks.value.firstOrNull { it.id == taskId }
            _tasks.value = _tasks.value.filterNot { it.id == taskId }
            found
        }
        if (task != null) {
            runCatching {
                val target = File(task.filePath)
                partFileFor(target).delete()
                target.delete()
            }
        }
        scope.launch {
            runCatching { downloadDao.delete(taskId) }
            runCatching { downloadProvenanceDao?.deleteById(taskId) }
        }
        refreshNotification()
    }

    fun clearHistory() {
        val keep = _tasks.value.filter {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED
        }
        _tasks.value = keep
        scope.launch { runCatching { downloadDao.clearHistory() } }
    }

    fun shutdown() {
        activeCalls.values.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        activeJobs.clear()
        scope.cancel()
    }

    fun totalDownloadedSizeBytes(): Long {
        return downloadDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearDownloadedFiles() {
        downloadDir.listFiles()?.forEach { f ->
            val inUse = _tasks.value.any {
                (it.filePath == f.absolutePath || "${it.filePath}.part" == f.absolutePath) &&
                    it.status == DownloadStatus.DOWNLOADING
            }
            if (!inUse) runCatching { f.delete() }
        }
        clearHistory()
    }

    private fun startJob(taskId: String) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            try {
                semaphore.withPermit {
                    val requestedAction = controlActions[taskId]
                    val initial = _tasks.value.firstOrNull { it.id == taskId } ?: return@withPermit
                    if (requestedAction == DownloadStatus.PAUSED ||
                        requestedAction == DownloadStatus.CANCELLED ||
                        initial.status != DownloadStatus.QUEUED
                    ) {
                        return@withPermit
                    }
                    if (wifiOnly && !isOnUnmeteredNetwork()) {
                        upsertTask(
                            initial.copy(
                                status = DownloadStatus.PAUSED,
                                errorMessage = "Waiting for Wi-Fi (enabled in Settings).",
                                speedBytesPerSec = 0L,
                            )
                        )
                        return@withPermit
                    }
                    executeDownload(initial)
                }
            } finally {
                if (myJob != null) {
                    activeJobs.remove(taskId, myJob)
                } else {
                    activeJobs.remove(taskId)
                }
                activeCalls.remove(taskId)
                refreshNotification()
            }
        }
        val previous = activeJobs.putIfAbsent(taskId, job)
        if (previous != null && previous.isActive) {
            job.cancel()
            return
        }
        if (previous != null) {
            activeJobs[taskId] = job
        }
        job.start()
        refreshNotification()
    }

    private suspend fun executeDownload(initial: DownloadTask) {
        val targetFile = File(initial.filePath)
        targetFile.parentFile?.mkdirs()
        val file = partFileFor(targetFile)
        // Seamlessly migrate any legacy pre-atomic partial file into .part staging
        if (!file.exists() && targetFile.exists() && initial.status != DownloadStatus.COMPLETED) {
            runCatching { targetFile.renameTo(file) }
        }
        var existingBytes = if (file.exists()) file.length() else 0L

        if (controlActions[initial.id] != null) return
        upsertTask(initial.copy(status = DownloadStatus.DOWNLOADING, downloadedBytes = existingBytes, errorMessage = null))
        refreshNotification()

        val urlsToTry = generateDownloadUrls(initial.url)
        if (urlsToTry.isEmpty()) {
            upsertTask(
                initial.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Invalid or missing download URL for ${initial.appName}.",
                )
            )
            return
        }

        var success = false
        var lastException: Exception? = null
        var lastNotifTime = 0L

        try {
            urlLoop@ for ((urlIdx, rawUrl) in urlsToTry.withIndex()) {
                if (!coroutineContext.isActive || controlActions[initial.id] != null) break
                val isPrimary = (urlIdx == 0)
                if (!isPrimary) {
                    existingBytes = 0L
                    runCatching { file.delete() }
                }

                var attempt = 0
                val maxAttempts = 2
                var resetRangeOnce = false

                while (attempt <= maxAttempts) {
                    if (!coroutineContext.isActive || controlActions[initial.id] != null) break@urlLoop
                    val currentRangeBytes = if (file.exists()) file.length() else 0L
                    existingBytes = currentRangeBytes

                    val reqBuilder = Request.Builder()
                        .url(rawUrl)
                        .get()
                        .header("Accept", "application/octet-stream, application/vnd.android.package-archive, */*")
                        // Request uncompressed identity stream so servers expose real Content-Length for exact progress
                        .header("Accept-Encoding", "identity")
                    if (currentRangeBytes > 0L) {
                        reqBuilder.header("Range", "bytes=$currentRangeBytes-")
                    }

                    val call = try {
                        networkClient.downloadClient.newCall(reqBuilder.build())
                    } catch (e: Exception) {
                        lastException = IOException("Invalid download URL: ${e.localizedMessage ?: rawUrl}")
                        break // try next URL variant
                    }
                    activeCalls[initial.id] = call
                    if (controlActions[initial.id] != null || !coroutineContext.isActive) {
                        activeCalls.remove(initial.id, call)
                        break@urlLoop
                    }

                    try {
                        call.execute().use { response ->
                            coroutineContext.ensureActive()
                            if (controlActions[initial.id] != null) return

                            val code = response.code
                            // If partial file on disk exceeds or mismatches server length, reset and restart from 0
                            if (code == 416 && currentRangeBytes > 0L && !resetRangeOnce) {
                                resetRangeOnce = true
                                existingBytes = 0L
                                runCatching { file.delete() }
                                activeCalls.remove(initial.id, call)
                                continue
                            }

                            if (code == 429 || code == 502 || code == 503 || code == 504) {
                                lastException = IOException(
                                    if (code == 429) "Server rate limit reached (HTTP 429). Please retry in a moment."
                                    else "Server temporarily unavailable (HTTP $code)."
                                )
                                activeCalls.remove(initial.id, call)
                                if (attempt < maxAttempts) {
                                    attempt++
                                    kotlinx.coroutines.delay(350L * (1 shl (attempt - 1)))
                                    continue
                                }
                                break
                            }

                            if (code == 404 || code == 403 || code == 500) {
                                val reason = when (code) {
                                    403 -> if (response.header("X-RateLimit-Remaining") == "0") {
                                        "GitHub rate limit reached (HTTP 403). Try again later."
                                    } else {
                                        "Download blocked or forbidden (HTTP 403)."
                                    }
                                    404 -> "Release asset not found (HTTP 404). Refresh the app page and try again."
                                    else -> "Upstream server error (HTTP $code)."
                                }
                                if (lastException == null || isPrimary) {
                                    lastException = IOException(reason)
                                }
                                activeCalls.remove(initial.id, call)
                                break // try next real URL candidate (if any)
                            }

                            val isResumeAccepted = code == 206 && currentRangeBytes > 0L
                            if (!response.isSuccessful && code != 206) {
                                throw IOException("Download failed with HTTP $code")
                            }
                            if (!isResumeAccepted && currentRangeBytes > 0L) {
                                existingBytes = 0L
                            }

                            val body = response.body ?: throw IOException("Empty response body")
                            val contentType = response.header("Content-Type").orEmpty().lowercase()
                            val isArchiveExpected = initial.fileName.lowercase().let {
                                it.endsWith(".apk") || it.endsWith(".apks") || it.endsWith(".xapk") || it.endsWith(".apkm") || it.endsWith(".zip")
                            }
                            if (isArchiveExpected && contentType.startsWith("text/html")) {
                                throw IOException("Server returned a web page instead of an APK file.")
                            }

                            val contentRangeTotal = parseTotalFromContentRange(response.header("Content-Range"))
                            val headerContentLen = response.header("Content-Length")?.toLongOrNull() ?: -1L
                            val contentLen = body.contentLength().takeIf { it > 0L } ?: headerContentLen
                            val totalBytes = when {
                                contentRangeTotal > 0L -> contentRangeTotal
                                isResumeAccepted && contentLen > 0L -> existingBytes + contentLen
                                contentLen > 0L -> contentLen
                                initial.totalBytes > 0L -> initial.totalBytes
                                else -> -1L
                            }

                            var downloaded = existingBytes
                            var lastEmitTime = System.currentTimeMillis()
                            var lastEmitBytes = downloaded
                            var lastSpeed = 0L
                            var emittedFirstChunk = false
                            val inlineDigest = if (!isResumeAccepted) MessageDigest.getInstance("SHA-256") else null
                            var streamTaskSnapshot = _tasks.value.firstOrNull { it.id == initial.id }
                                ?: initial.copy(status = DownloadStatus.DOWNLOADING)

                            body.byteStream().use { input ->
                                BufferedOutputStream(FileOutputStream(file, isResumeAccepted), 1024 * 1024).use { output ->
                                    val buffer = ByteArray(512 * 1024)
                                    while (coroutineContext.isActive && controlActions[initial.id] == null) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        if (!coroutineContext.isActive || controlActions[initial.id] != null) break
                                        output.write(buffer, 0, read)
                                        inlineDigest?.update(buffer, 0, read)
                                        downloaded += read

                                        val now = System.currentTimeMillis()
                                        if (!emittedFirstChunk || now - lastEmitTime >= 200L) {
                                            emittedFirstChunk = true
                                            val elapsed = (now - lastEmitTime).coerceAtLeast(1L)
                                            if (elapsed >= 80L) {
                                                lastSpeed = ((downloaded - lastEmitBytes) * 1000L) / elapsed
                                            }
                                            lastEmitTime = now
                                            lastEmitBytes = downloaded
                                            if (controlActions[initial.id] != null) break
                                            streamTaskSnapshot = streamTaskSnapshot.copy(
                                                status = DownloadStatus.DOWNLOADING,
                                                downloadedBytes = downloaded,
                                                totalBytes = if (totalBytes > 0L) maxOf(totalBytes, downloaded) else 0L,
                                                speedBytesPerSec = lastSpeed,
                                            )
                                            upsertTask(
                                                streamTaskSnapshot,
                                                persistToDb = false,
                                            )
                                            if (now - lastNotifTime >= 750L) {
                                                lastNotifTime = now
                                                refreshNotification()
                                            }
                                        }
                                    }
                                    output.flush()
                                }
                            }

                            val requestedAction = controlActions[initial.id]
                            val latestStatus = _tasks.value.firstOrNull { it.id == initial.id }?.status
                            if (requestedAction == DownloadStatus.CANCELLED || latestStatus == DownloadStatus.CANCELLED) {
                                runCatching { file.delete() }
                                return
                            }
                            if (requestedAction == DownloadStatus.PAUSED || latestStatus == DownloadStatus.PAUSED || !coroutineContext.isActive) {
                                val current = _tasks.value.firstOrNull { it.id == initial.id } ?: initial
                                val finalLen = file.takeIf { it.exists() }?.length() ?: downloaded
                                upsertTask(
                                    current.copy(
                                        status = DownloadStatus.PAUSED,
                                        downloadedBytes = finalLen,
                                        totalBytes = if (totalBytes > 0L) totalBytes else current.totalBytes,
                                        speedBytesPerSec = 0L,
                                        errorMessage = null,
                                    ),
                                    allowOverrideControl = true,
                                )
                                return
                            }

                            // Guard against silently saving a truncated stream as COMPLETED
                            val expectedStreamBytes = when {
                                isResumeAccepted && contentRangeTotal > 0L -> contentRangeTotal
                                contentLen > 0L && !isResumeAccepted -> contentLen
                                else -> -1L
                            }
                            if (expectedStreamBytes > 0L && downloaded < expectedStreamBytes) {
                                throw IOException(
                                    "Connection interrupted (${VersionUtils.formatBytes(downloaded)} / ${VersionUtils.formatBytes(expectedStreamBytes)}). Retrying…"
                                )
                            }

                            if (downloaded < 256L) {
                                throw IOException("Downloaded file is unexpectedly tiny ($downloaded B).")
                            }
                            if (!hasZipMagicBytes(file) && isArchiveExpected) {
                                runCatching { file.delete() }
                                throw IOException("File failed integrity check (not a valid APK/archive).")
                            }

                            // Emit 100% progress right before SHA-256 verification so UI never stalls at 97%
                            val finalFileSize = file.length()
                            _tasks.value.firstOrNull { it.id == initial.id }?.let { cur ->
                                if (controlActions[initial.id] == null) {
                                    upsertTask(
                                        cur.copy(
                                            status = DownloadStatus.DOWNLOADING,
                                            downloadedBytes = finalFileSize,
                                            totalBytes = finalFileSize,
                                            speedBytesPerSec = 0L,
                                        ),
                                        persistToDb = false,
                                    )
                                }
                            }

                            val sha256 = inlineDigest?.digest()?.joinToString("") { "%02x".format(it) }
                                ?: computeSha256(file)
                            val resolvedUrl = response.request.url.toString()
                            val resolvedHost = DownloadSourceVerification.extractHost(resolvedUrl)
                            val isLoopback = resolvedHost == "127.0.0.1" || resolvedHost == "localhost"
                            val postVerification = DownloadSourceVerification.verifyPostDownload(
                                file = file,
                                sourceId = initial.sourceId,
                                finalResolvedUrl = resolvedUrl,
                                expectedPackageName = initial.packageName,
                                expectedSha256 = initial.expectedSha256,
                                actualSha256 = sha256,
                                expectedSignerSha256 = expectedSignerByTaskId[initial.id].orEmpty(),
                                allowCleartextForTests = isLoopback,
                            )
                            if (!postVerification.canInstall) {
                                runCatching { file.delete() }
                                throw IOException(postVerification.detail)
                            }
                            if (controlActions[initial.id] != null) return
                            // Atomically promote verified .part file to final target path
                            if (!promoteAtomically(file, targetFile)) {
                                throw IOException("Failed to finalize downloaded file on storage.")
                            }
                            val promotedSize = targetFile.length()
                            val completed = (_tasks.value.firstOrNull { it.id == initial.id } ?: initial).copy(
                                status = DownloadStatus.COMPLETED,
                                downloadedBytes = promotedSize,
                                totalBytes = promotedSize,
                                speedBytesPerSec = 0L,
                                sha256 = sha256,
                                errorMessage = null,
                            )
                            upsertTask(completed)
                            onDownloadCompleted(completed)
                            success = true
                            break@urlLoop
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (controlActions[initial.id] != null) throw CancellationException("User interrupted download")
                        lastException = e
                        val msg = e.message.orEmpty()
                        val isFatal = msg.contains("SHA-256", ignoreCase = true) ||
                            msg.contains("tiny", ignoreCase = true) ||
                            msg.contains("integrity", ignoreCase = true) ||
                            msg.contains("web page", ignoreCase = true) ||
                            msg.contains("untrusted", ignoreCase = true) ||
                            msg.contains("insecure", ignoreCase = true) ||
                            msg.contains("mismatch", ignoreCase = true)
                        if (isFatal) {
                            throw e
                        }
                        activeCalls.remove(initial.id)
                        if (attempt < maxAttempts) {
                            attempt++
                            kotlinx.coroutines.delay(350L * (1 shl (attempt - 1)))
                            continue
                        }
                        break
                    } finally {
                        activeCalls.remove(initial.id)
                    }
                }
            }

            if (!success) {
                throw lastException ?: IOException("Download failed. Please check your connection and retry.")
            }
        } catch (e: CancellationException) {
            handleInterruptedState(initial.id, file)
            throw e
        } catch (e: Exception) {
            if (handleInterruptedState(initial.id, file)) {
                return
            }
            val current = _tasks.value.firstOrNull { it.id == initial.id } ?: initial
            upsertTask(
                current.copy(
                    status = DownloadStatus.FAILED,
                    downloadedBytes = if (file.exists()) file.length() else current.downloadedBytes,
                    speedBytesPerSec = 0L,
                    errorMessage = e.localizedMessage ?: "Download failed",
                )
            )
        }
    }

    private fun parseTotalFromContentRange(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val totalPart = header.substringAfterLast('/', "").trim()
        return if (totalPart == "*" || totalPart.isEmpty()) -1L else totalPart.toLongOrNull() ?: -1L
    }

    private fun sanitizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.replace(" ", "%20").replace("[", "%5B").replace("]", "%5D")
    }

    private fun generateDownloadUrls(originalUrl: String): List<String> {
        val clean = sanitizeUrl(originalUrl)
        if (clean.isBlank() || (!clean.startsWith("http://") && !clean.startsWith("https://"))) {
            return emptyList()
        }
        val list = mutableListOf<String>()
        // Android blocks cleartext HTTP by default; attempt HTTPS first if source used http://
        if (clean.startsWith("http://")) {
            list.add("https://" + clean.removePrefix("http://"))
        }
        list.add(clean)

        val latestTagRegex = Regex("^https://github\\.com/([^/]+)/([^/]+)/releases/download/latest/(.+)$")
        latestTagRegex.find(clean)?.let { m ->
            val (owner, repo, filename) = m.destructured
            list.add("https://github.com/$owner/$repo/releases/latest/download/$filename")
        }
        val latestRedirectRegex = Regex("^https://github\\.com/([^/]+)/([^/]+)/releases/latest/download/(.+)$")
        latestRedirectRegex.find(clean)?.let { m ->
            val (owner, repo, filename) = m.destructured
            list.add("https://github.com/$owner/$repo/releases/download/latest/$filename")
        }
        return list.distinct()
    }

    private fun handleInterruptedState(taskId: String, file: File): Boolean {
        val action = controlActions[taskId]
        val current = _tasks.value.firstOrNull { it.id == taskId }
        return when {
            action == DownloadStatus.CANCELLED || current?.status == DownloadStatus.CANCELLED -> {
                runCatching { file.delete() }
                if (current != null) {
                    upsertTask(
                        current.copy(
                            status = DownloadStatus.CANCELLED,
                            downloadedBytes = 0L,
                            speedBytesPerSec = 0L,
                            errorMessage = null,
                        ),
                        allowOverrideControl = true,
                    )
                }
                true
            }
            action == DownloadStatus.PAUSED || current?.status == DownloadStatus.PAUSED -> {
                val finalLen = file.takeIf { it.exists() }?.length() ?: (current?.downloadedBytes ?: 0L)
                if (current != null) {
                    upsertTask(
                        current.copy(
                            status = DownloadStatus.PAUSED,
                            downloadedBytes = maxOf(current.downloadedBytes, finalLen),
                            speedBytesPerSec = 0L,
                            errorMessage = null,
                        ),
                        allowOverrideControl = true,
                    )
                }
                true
            }
            else -> false
        }
    }

    private fun refreshNotification() {
        val active = _tasks.value.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
        if (active.isEmpty()) {
            if (foregroundServiceActive) {
                foregroundServiceActive = false
                DownloadForegroundService.stop(context)
            }
            return
        }
        foregroundServiceActive = true
        val lead = active.first()
        val pct = if (lead.totalBytes > 0L) (lead.progress * 100).toInt() else -1
        val sub = buildString {
            if (lead.totalBytes > 0L) {
                append("${VersionUtils.formatBytes(lead.downloadedBytes)} / ${VersionUtils.formatBytes(lead.totalBytes)}")
            } else {
                append(VersionUtils.formatBytes(lead.downloadedBytes))
            }
            if (lead.speedBytesPerSec > 0L) {
                append(" • ${VersionUtils.formatSpeed(lead.speedBytesPerSec)}")
            }
        }
        DownloadForegroundService.updateNotification(context, lead.appName, sub, pct, active.size)
    }

    private fun hasZipMagicBytes(file: File): Boolean {
        return runCatching {
            file.inputStream().use { ins ->
                val b = ByteArray(2)
                ins.read(b) == 2 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun canAutoDownloadNow(): Boolean = !wifiOnly || isOnUnmeteredNetwork()

    private fun isOnUnmeteredNetwork(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun replaceTaskLocked(task: DownloadTask) {
        val current = _tasks.value.toMutableList()
        val idx = current.indexOfFirst { it.id == task.id }
        if (idx >= 0) current[idx] = task else current.add(0, task)
        _tasks.value = current
    }

    private fun upsertTask(
        task: DownloadTask,
        persistToDb: Boolean = true,
        allowOverrideControl: Boolean = false,
    ) {
        synchronized(taskLock) {
            val control = controlActions[task.id]
            if (!allowOverrideControl &&
                (control == DownloadStatus.PAUSED || control == DownloadStatus.CANCELLED) &&
                task.status != control
            ) {
                return
            }
            replaceTaskLocked(task)
        }
        if (persistToDb) {
            scope.launch {
                runCatching { downloadDao.upsert(task.toEntity()) }
                persistProvenance(task)
            }
        }
    }

    private suspend fun persistProvenance(task: DownloadTask) {
        val dao = downloadProvenanceDao ?: return
        val key = task.releaseKey.ifBlank {
            buildReleaseKey(task.storeId, task.sourceId, task.packageName.ifBlank { task.appId }, task.version, task.url)
        }
        runCatching {
            dao.upsert(
                DownloadEntity(
                    id = task.id,
                    releaseKey = key,
                    storeId = task.storeId,
                    sourceId = task.sourceId,
                    appId = task.appId,
                    appName = task.appName,
                    packageName = task.packageName,
                    version = task.version,
                    url = task.url,
                    fileName = task.fileName,
                    filePath = task.filePath,
                    status = task.status.name,
                    downloadedBytes = task.downloadedBytes,
                    totalBytes = task.totalBytes,
                    sha256 = task.sha256,
                    expectedSha256 = task.expectedSha256,
                    errorMessage = task.errorMessage,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun partFileFor(targetFile: File): File = File("${targetFile.absolutePath}.part")

    companion object {
        fun buildReleaseKey(
            storeId: String,
            sourceId: String,
            identity: String,
            version: String,
            url: String,
        ): String {
            val cleanId = identity.trim().lowercase().ifBlank { url.trim().lowercase() }
            val cleanVer = version.trim().lowercase()
            return "$storeId|$sourceId|$cleanId|$cleanVer"
        }

        /**
         * Promotes a verified staging `.part` file to its final destination atomically where
         * supported, falling back to safe copy + delete only across filesystem boundaries.
         */
        fun promoteAtomically(partFile: File, targetFile: File): Boolean {
            if (!partFile.exists()) return targetFile.exists() && targetFile.length() > 0L
            targetFile.parentFile?.mkdirs()
            if (targetFile.exists()) {
                runCatching { targetFile.delete() }
            }
            if (partFile.renameTo(targetFile)) return true
            return runCatching {
                partFile.inputStream().use { ins ->
                    BufferedOutputStream(FileOutputStream(targetFile), 256 * 1024).use { out ->
                        ins.copyTo(out)
                        out.flush()
                    }
                }
                partFile.delete()
                targetFile.exists() && targetFile.length() > 0L
            }.getOrDefault(false)
        }
    }

    private fun DownloadTask.toEntity() = DownloadRecordEntity(
        id = id,
        appId = appId,
        appName = appName,
        packageName = packageName,
        version = version,
        url = url,
        fileName = fileName,
        filePath = filePath,
        status = status.name,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        sha256 = sha256,
        expectedSha256 = expectedSha256,
        errorMessage = errorMessage,
        iconUrl = iconUrl,
        timestamp = timestamp,
        versionCode = versionCode,
    )

    private fun DownloadRecordEntity.toDomain() = DownloadTask(
        id = id,
        appId = appId,
        appName = appName,
        packageName = packageName,
        version = version,
        url = url,
        fileName = fileName,
        filePath = filePath,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.FAILED),
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        sha256 = sha256,
        expectedSha256 = expectedSha256,
        errorMessage = errorMessage,
        iconUrl = iconUrl,
        timestamp = timestamp,
        versionCode = versionCode,
    )
}
