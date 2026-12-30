package com.example.platform

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.branding.BrandConfig
import com.example.data.local.ScanResultDao
import com.example.data.local.ScanResultEntity
import com.example.data.network.NetworkClient
import com.example.domain.InstalledAppInfo
import com.example.domain.SecurityFinding
import com.example.domain.SecurityVerdict
import com.example.domain.SentinelScanReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID

class SentinelScanner(
    private val context: Context,
    private val networkClient: NetworkClient,
    private val scanResultDao: ScanResultDao,
) {
    val history: Flow<List<SentinelScanReport>> = scanResultDao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    private val highRiskPermissions = mapOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Can read screen content and automate UI actions",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Can initiate installation of other APK files",
        "android.permission.SYSTEM_ALERT_WINDOW" to "Can draw overlays over other apps",
        "android.permission.READ_SMS" to "Can read incoming SMS messages and OTP codes",
        "android.permission.RECEIVE_SMS" to "Can intercept incoming SMS messages",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "Has broad access to device storage files",
        "android.permission.READ_CALL_LOG" to "Can access phone call history",
        "android.permission.RECORD_AUDIO" to "Can record audio via the microphone",
        "android.permission.CAMERA" to "Can capture photos and video",
        "android.permission.ACCESS_FINE_LOCATION" to "Can access precise GPS location",
        "android.permission.READ_CONTACTS" to "Can read stored contacts",
    )

    suspend fun scanInstalledApp(
        app: InstalledAppInfo,
        virusTotalApiKey: String,
    ): SentinelScanReport = withContext(Dispatchers.IO) {
        val report = inspectApkFile(
            file = File(app.sourceDir),
            fallbackName = app.appName,
            fallbackPackage = app.packageName,
            fallbackVersion = app.versionName,
            virusTotalApiKey = virusTotalApiKey,
        )
        scanResultDao.insert(report.toEntity())
        report
    }

    suspend fun scanPickedUri(
        uri: Uri,
        displayName: String,
        virusTotalApiKey: String,
    ): Result<SentinelScanReport> = withContext(Dispatchers.IO) {
        val temp = File(context.cacheDir, "sentinel_scan_${System.currentTimeMillis()}.apk")
        try {
            val ins = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file."))
            ins.use { input ->
                FileOutputStream(temp).use { out -> input.copyTo(out) }
            }
            val report = inspectApkFile(
                file = temp,
                fallbackName = displayName,
                fallbackPackage = "external.apk",
                fallbackVersion = "",
                virusTotalApiKey = virusTotalApiKey,
            ).copy(filePath = uri.toString())
            scanResultDao.insert(report.toEntity())
            Result.success(report)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { temp.delete() }
        }
    }

    suspend fun deleteReport(id: String) = scanResultDao.delete(id)
    suspend fun clearHistory() = scanResultDao.clearAll()

    private suspend fun inspectApkFile(
        file: File,
        fallbackName: String,
        fallbackPackage: String,
        fallbackVersion: String,
        virusTotalApiKey: String,
    ): SentinelScanReport {
        val exists = file.exists() && file.canRead()
        val sha256 = if (exists) hashFile(file, "SHA-256") else ""
        val sha1 = if (exists) hashFile(file, "SHA-1") else ""

        val pm = context.packageManager
        val archiveFlags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
            else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

        val pkgInfo = if (exists) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(archiveFlags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(file.absolutePath, archiveFlags)
                }
            }.getOrNull()
        } else null

        val targetName = pkgInfo?.applicationInfo?.let {
            it.sourceDir = file.absolutePath
            it.publicSourceDir = file.absolutePath
            runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
        }?.ifBlank { fallbackName } ?: fallbackName

        val packageName = pkgInfo?.packageName ?: fallbackPackage
        val version = pkgInfo?.versionName ?: fallbackVersion
        val perms = pkgInfo?.requestedPermissions?.toList().orEmpty()

        val (certSha256, certSubject) = extractSignatureInfo(pkgInfo)
        val findings = mutableListOf<SecurityFinding>()
        var score = 0

        if (!exists) {
            findings.add(SecurityFinding("APK unreadable", "Could not access underlying APK bytes.", SecurityVerdict.UNKNOWN))
        }
        if (certSha256.isBlank() && exists) {
            findings.add(SecurityFinding("Certificate unavailable", "Signing certificate could not be parsed.", SecurityVerdict.UNKNOWN))
            score += 15
        } else if (certSubject.contains("CN=Android Debug", ignoreCase = true)) {
            findings.add(SecurityFinding("Debug signing key", "Signed with standard Android Debug certificate.", SecurityVerdict.WARNING))
            score += 30
        } else if (certSha256.isNotBlank()) {
            findings.add(SecurityFinding("Certificate verified", "X.509 signing certificate parsed cleanly.", SecurityVerdict.CLEAN))
        }

        val flaggedPerms = perms.filter { it in highRiskPermissions }
        flaggedPerms.forEach { perm ->
            val short = perm.substringAfterLast('.')
            findings.add(
                SecurityFinding(
                    title = "Sensitive permission: $short",
                    detail = highRiskPermissions[perm].orEmpty(),
                    severity = SecurityVerdict.INFO,
                )
            )
            score += if (perm in setOf(
                    "android.permission.BIND_ACCESSIBILITY_SERVICE",
                    "android.permission.READ_SMS",
                    "android.permission.RECEIVE_SMS",
                )
            ) 18 else 8
        }

        // Optional real VirusTotal v3 hash lookup (never uses hardcoded keys)
        var vtSummary: String? = null
        if (virusTotalApiKey.isNotBlank() && sha256.isNotBlank()) {
            vtSummary = queryVirusTotal(sha256, virusTotalApiKey)
            if (vtSummary.contains("malicious", ignoreCase = true)) {
                val malCount = Regex("""(\d+)\s+malicious""").find(vtSummary)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (malCount > 0) {
                    score += (malCount * 15).coerceAtMost(60)
                    findings.add(SecurityFinding("VirusTotal detection", vtSummary, SecurityVerdict.WARNING))
                }
            }
        } else {
            vtSummary = "Local inspection only (add VirusTotal key in Settings for cloud hash lookup)."
        }

        val verdict = when {
            !exists -> SecurityVerdict.UNKNOWN
            score >= 45 -> SecurityVerdict.WARNING
            flaggedPerms.isNotEmpty() || score >= 15 -> SecurityVerdict.INFO
            else -> SecurityVerdict.CLEAN
        }

        return SentinelScanReport(
            id = UUID.randomUUID().toString(),
            targetName = targetName,
            packageName = packageName,
            version = version,
            filePath = file.absolutePath,
            sha256 = sha256,
            sha1 = sha1,
            certSha256 = certSha256,
            certSubject = certSubject,
            verdict = verdict,
            riskScore = score.coerceIn(0, 100),
            permissionCount = perms.size,
            suspiciousPermissions = flaggedPerms,
            findings = findings,
            virusTotalSummary = vtSummary,
        )
    }

    private suspend fun queryVirusTotal(sha256: String, apiKey: String): String {
        return try {
            val raw = networkClient.getString(
                url = BrandConfig.VIRUSTOTAL_FILE_API + sha256,
                headers = mapOf("x-apikey" to apiKey),
                maxRetries = 0,
            )
            val stats = JSONObject(raw)
                .optJSONObject("data")
                ?.optJSONObject("attributes")
                ?.optJSONObject("last_analysis_stats")
            if (stats != null) {
                val mal = stats.optInt("malicious", 0)
                val susp = stats.optInt("suspicious", 0)
                val harmless = stats.optInt("harmless", 0) + stats.optInt("undetected", 0)
                "VirusTotal: $mal malicious, $susp suspicious, $harmless clean/undetected."
            } else {
                "VirusTotal returned no analysis statistics for this hash."
            }
        } catch (e: Exception) {
            "VirusTotal lookup unavailable: ${e.message?.take(80)}"
        }
    }

    private fun extractSignatureInfo(pkgInfo: android.content.pm.PackageInfo?): Pair<String, String> {
        if (pkgInfo == null) return "" to ""
        return runCatching {
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pkgInfo.signingInfo
                val sigs = if (info?.hasMultipleSigners() == true) info.apkContentsSigners else info?.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return "" to ""

            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
            val subject = cert?.subjectX500Principal?.name.orEmpty()
            sha to subject
        }.getOrDefault("" to "")
    }

    private fun hashFile(file: File, algo: String): String {
        val md = MessageDigest.getInstance(algo)
        file.inputStream().use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun SentinelScanReport.toEntity(): ScanResultEntity {
        val arr = JSONArray()
        findings.forEach { f ->
            arr.put(JSONObject().put("t", f.title).put("d", f.detail).put("s", f.severity.name))
        }
        return ScanResultEntity(
            id = id,
            targetName = targetName,
            packageName = packageName,
            version = version,
            filePath = filePath,
            sha256 = sha256,
            sha1 = sha1,
            certSha256 = certSha256,
            certSubject = certSubject,
            verdict = verdict.name,
            riskScore = riskScore,
            permissionCount = permissionCount,
            suspiciousPermissionsJoined = suspiciousPermissions.joinToString("\n"),
            findingsJson = arr.toString(),
            virusTotalSummary = virusTotalSummary,
            scannedAt = scannedAt,
        )
    }

    private fun ScanResultEntity.toDomain(): SentinelScanReport {
        val findings = runCatching {
            val arr = JSONArray(findingsJson)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                SecurityFinding(
                    title = o.optString("t"),
                    detail = o.optString("d"),
                    severity = runCatching { SecurityVerdict.valueOf(o.optString("s")) }.getOrDefault(SecurityVerdict.INFO),
                )
            }
        }.getOrDefault(emptyList())
        return SentinelScanReport(
            id = id,
            targetName = targetName,
            packageName = packageName,
            version = version,
            filePath = filePath,
            sha256 = sha256,
            sha1 = sha1,
            certSha256 = certSha256,
            certSubject = certSubject,
            verdict = runCatching { SecurityVerdict.valueOf(verdict) }.getOrDefault(SecurityVerdict.UNKNOWN),
            riskScore = riskScore,
            permissionCount = permissionCount,
            suspiciousPermissions = suspiciousPermissionsJoined.split('\n').filter { it.isNotBlank() },
            findings = findings,
            virusTotalSummary = virusTotalSummary,
            scannedAt = scannedAt,
        )
    }
}
