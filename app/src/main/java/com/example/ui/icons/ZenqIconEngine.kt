package com.example.ui.icons

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.branding.BrandConfig
import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Single root-level retry epoch incremented when internet connectivity is restored. */
val LocalNetworkRetryEpoch = staticCompositionLocalOf { 0 }

/**
 * Pure, testable icon URL resolver, normalizer, fallback chain builder, and Coil engine
 * powering all 2,424+ Orion-Data applications across ZENQ STORE.
 *
 * Fixes real upstream catalogue issues discovered in live audit:
 *  - Wikimedia SVG 403 Forbidden (missing descriptive User-Agent header — e.g. YouTube Morphe, YT Music Morphe)
 *  - Inline `data:image/<type>;base64,...` URIs previously stripped (e.g. Process Tamer, Nxsha)
 *  - Insecure `http://` URLs blocked by Android cleartext policy (e.g. GIMP, DNSNet)
 *  - GitHub `/blob/` HTML page URLs without `?raw=true` (e.g. Petal Browser, Wavr)
 *  - GitHub `/raw/` and `/blob/...?raw=true` redirect hops (47 apps including Mihon, SD Maid SE, Organic Maps)
 *  - APKMirror resize PHP proxy endpoints (`ap_resize.php?src=...` — DarQ, Librepods, UTag)
 *  - Transient HTTP errors / HTML error bodies that must never be cached as successful icons
 */
object ZenqIconEngine {

    val IMAGE_USER_AGENT: String
        get() = "ZENQ-STORE/${BrandConfig.VERSION_NAME} (Android; ${BrandConfig.UPSTREAM_REPO_URL})"

    private const val IMAGE_ACCEPT =
        "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8"

    private val HTTPS_CAPABLE_HOSTS = setOf(
        "upload.wikimedia.org",
        "commons.wikimedia.org",
        "f-droid.org",
        "raw.githubusercontent.com",
        "github.com",
        "avatars.githubusercontent.com",
        "codeberg.org",
        "gitlab.com",
        "apt.izzysoft.de",
        "cdn.jsdelivr.net",
        "raw.githack.com",
        "play-lh.googleusercontent.com",
        "i.ibb.co",
        "i.postimg.cc",
    )

    private val GH_BLOB_REGEX = Regex(
        """^https?://github\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^?#]+)(?:\?[^#]*)?(?:#.*)?$""",
        RegexOption.IGNORE_CASE,
    )

    private val RAW_GH_REGEX = Regex(
        """^https?://raw\.githubusercontent\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.+)$""",
        RegexOption.IGNORE_CASE,
    )

    private val APKMIRROR_RESIZE_REGEX = Regex(
        """[?&]src=([^&]+)""",
        RegexOption.IGNORE_CASE,
    )

    private val WIKIMEDIA_THUMB_REGEX = Regex(
        """^(https?://upload\.wikimedia\.org/wikipedia/[^/]+)/thumb/([^/]+/[^/]+/[^/]+)/[^/?#]+$""",
        RegexOption.IGNORE_CASE,
    )

    /** Lightweight session tracker of failed URLs so UI never caches broken states permanently. */
    private val failedUrls = ConcurrentHashMap.newKeySet<String>()

    fun recordFailure(url: String) {
        if (url.isNotBlank()) failedUrls.add(url)
    }

    fun recordSuccess(url: String) {
        if (url.isNotBlank()) failedUrls.remove(url)
    }

    fun failedCount(): Int = failedUrls.size

    fun clearFailures() = failedUrls.clear()

    /**
     * Validates an icon URL string, preserving `http://`, `https://`, AND valid `data:image/...;base64,...` URIs.
     */
    fun sanitizeIconUrl(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (isDataImageUri(trimmed)) return trimmed
        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            // Reject malformed URLs containing whitespace or no host
            val afterScheme = trimmed.substringAfter("://")
            val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            if (host.isBlank() || host.contains(' ') || !host.contains('.')) return ""
            return trimmed
        }
        return ""
    }

    fun isDataImageUri(url: String): Boolean =
        url.startsWith("data:image/", ignoreCase = true) && url.contains(";base64,", ignoreCase = true)

    fun isSvgLike(url: String): Boolean {
        if (url.isBlank()) return false
        val lower = url.lowercase(Locale.US)
        if (lower.startsWith("data:image/svg+xml")) return true
        val path = lower.substringBefore('?').substringBefore('#')
        return path.endsWith(".svg") || path.endsWith(".svgz")
    }

    fun isIcoLike(url: String): Boolean {
        val path = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return path.endsWith(".ico")
    }

    /**
     * Normalizes known problematic URL shapes directly to their canonical HTTPS asset URLs:
     * - Upgrades known HTTPS-capable `http://` hosts to `https://`
     * - Converts GitHub `/blob/` and `/raw/` URLs to `raw.githubusercontent.com`
     */
    fun normalizeIconUrl(rawUrl: String): String {
        val clean = sanitizeIconUrl(rawUrl)
        if (clean.isEmpty() || isDataImageUri(clean)) return clean

        var result = clean
        // Upgrade known HTTPS hosts blocked by Android cleartext policy
        if (result.startsWith("http://", ignoreCase = true)) {
            val host = result.substringAfter("://").substringBefore('/').substringBefore('?').lowercase(Locale.US)
            if (host in HTTPS_CAPABLE_HOSTS) {
                result = "https://" + result.substring(7)
            }
        }

        // Convert github.com/owner/repo/blob|raw/branch/path -> raw.githubusercontent.com/owner/repo/branch/path
        GH_BLOB_REGEX.find(result)?.let { match ->
            val (owner, repo, rest) = match.destructured
            val normalizedRest = rest.removePrefix("refs/heads/")
            return "https://raw.githubusercontent.com/$owner/$repo/$normalizedRest"
        }

        return result
    }

    /** Extracts the direct upstream `src` URL from an APKMirror resize PHP proxy URL. */
    fun extractApkMirrorSrc(url: String): String? {
        if (!url.contains("ap_resize.php", ignoreCase = true)) return null
        val encoded = APKMIRROR_RESIZE_REGEX.find(url)?.groupValues?.getOrNull(1) ?: return null
        val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: return null
        return sanitizeIconUrl(decoded).takeIf { it.isNotEmpty() }
    }

    /** Extracts the GitHub owner login from a repo slug (`owner/repo`) or `github.com` URL. */
    fun extractGithubOwner(githubRepo: String, repoUrl: String): String? {
        val fromSlug = githubRepo.trim().trim('/').substringBefore('/').takeIf {
            it.isNotBlank() && '/' in githubRepo.trim().trim('/')
        }
        if (fromSlug != null) return fromSlug
        val lower = repoUrl.lowercase(Locale.US)
        if ("github.com/" in lower) {
            val idx = lower.indexOf("github.com/") + "github.com/".length
            val owner = repoUrl.substring(idx).substringBefore('/').substringBefore('?').trim()
            if (owner.isNotBlank()) return owner
        }
        return null
    }

    /**
     * Converts a Wikimedia `/thumb/.../1200px-...png` URL (which fails with HTTP 400 on
     * non-standard thumbnail widths) back to its original un-thumbed SVG/PNG asset URL.
     */
    fun extractWikimediaOriginal(url: String): String? {
        val m = WIKIMEDIA_THUMB_REGEX.find(url.substringBefore('?').substringBefore('#')) ?: return null
        val (base, path) = m.destructured
        return "$base/$path"
    }

    /**
     * Builds an ordered, deduplicated chain of verified upstream icon URLs for any app:
     *  1. Normalized primary URL (GitHub raw normalized, HTTPS upgraded)
     *  2. Un-thumbed Wikimedia original URL (fixes HTTP 400 on non-standard Wikimedia /thumb/ widths)
     *  3. Original raw URL (if different from normalized)
     *  4. Verified mirror hosts (`raw.githack.com`, `cdn.jsdelivr.net/gh/...`) for GitHub raw assets
     *  5. Decoded direct image URL if primary was an APKMirror PHP resize proxy
     *  6. Official GitHub organization/developer avatar when repo metadata is available
     */
    fun buildCandidateChain(
        primaryIconUrl: String,
        repoUrl: String = "",
        githubRepo: String = "",
        gitlabRepo: String = "",
        codebergRepo: String = "",
    ): List<String> {
        val out = LinkedHashSet<String>()
        val sanitized = sanitizeIconUrl(primaryIconUrl)
        val normalized = normalizeIconUrl(primaryIconUrl)

        if (isDataImageUri(sanitized)) {
            out.add(sanitized)
            return out.toList()
        }

        // For APKMirror resize PHP endpoints, prefer direct image first if extractable
        val directProxySrc = extractApkMirrorSrc(normalized)
        if (directProxySrc != null) out.add(directProxySrc)

        // For Wikimedia /thumb/ URLs with custom pixel sizes that return HTTP 400, prefer original vector/source first
        val wikimediaOrig = extractWikimediaOriginal(normalized)
        if (wikimediaOrig != null) out.add(wikimediaOrig)

        if (normalized.isNotEmpty()) out.add(normalized)
        if (sanitized.isNotEmpty() && sanitized != normalized) out.add(sanitized)

        // Add verified raw mirrors when served from raw.githubusercontent.com
        val rawSource = listOf(normalized, sanitized).firstOrNull { RAW_GH_REGEX.matches(it) }
        if (rawSource != null) {
            RAW_GH_REGEX.find(rawSource)?.let { m ->
                val (owner, repo, branch, path) = m.destructured
                out.add("https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path")
                out.add("https://raw.githack.com/$owner/$repo/$branch/$path")
            }
        }

        // Last verified upstream artwork: real GitHub repository owner avatar
        val ghOwner = extractGithubOwner(githubRepo, repoUrl)
        if (!ghOwner.isNullOrBlank()) {
            out.add("https://github.com/$ghOwner.png?size=256")
        } else if (gitlabRepo.contains('/')) {
            // Leave out speculative GitLab avatar guesses; rely on primary or clean initials fallback
        } else if (codebergRepo.contains('/')) {
            // Same: avoid speculative URLs that 404
        }

        return out.toList()
    }

    /**
     * Safely decodes an inline `data:image/...;base64,...` URI into raw image bytes.
     * Uses pure JDK Base64 fallback if Android's Base64 is unavailable (JVM unit tests).
     */
    fun decodeDataUri(dataUri: String): ByteArray? {
        if (!isDataImageUri(dataUri)) return null
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx < 0 || commaIdx >= dataUri.lastIndex) return null
        val base64Part = dataUri.substring(commaIdx + 1).replace("\\s+".toRegex(), "")
        return runCatching {
            Base64.decode(base64Part, Base64.DEFAULT)
        }.getOrElse {
            runCatching { java.util.Base64.getDecoder().decode(base64Part) }.getOrNull()
        }
    }

    /** Computes crisp 1-2 character fallback initials from an application name. */
    fun computeInitials(appName: String): String {
        val cleaned = appName.trim()
        if (cleaned.isEmpty()) return "Z"
        val words = cleaned.split(Regex("[\\s._\\-/]+")).filter { it.isNotBlank() }
        return when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase(Locale.US)
            cleaned.length >= 2 -> cleaned.take(2).uppercase(Locale.US)
            else -> cleaned.uppercase(Locale.US)
        }
    }

    data class CategoryIconPalette(
        val top: Color,
        val bottom: Color,
        val content: Color,
    )

    /** Tasteful deterministic category-specific styling for fallback monogram icons. */
    fun categoryPalette(category: String): CategoryIconPalette = when (category.trim().lowercase(Locale.US)) {
        "media", "streaming", "tv" -> CategoryIconPalette(
            Color(0xFF4C1D95), Color(0xFF1E1B4B), Color(0xFFE9D5FF),
        )
        "music" -> CategoryIconPalette(
            Color(0xFF831843), Color(0xFF31102F), Color(0xFFFBCFE8),
        )
        "games", "game" -> CategoryIconPalette(
            Color(0xFF065F46), Color(0xFF062C22), Color(0xFFA7F3D0),
        )
        "anime", "reading", "news" -> CategoryIconPalette(
            Color(0xFF9A3412), Color(0xFF431407), Color(0xFFFED7AA),
        )
        "privacy", "security" -> CategoryIconPalette(
            Color(0xFF155E75), Color(0xFF083344), Color(0xFFA5F3FC),
        )
        "development", "developer" -> CategoryIconPalette(
            Color(0xFF3730A3), Color(0xFF1E1B4B), Color(0xFFC7D2FE),
        )
        "browsers", "browser" -> CategoryIconPalette(
            Color(0xFF1D4ED8), Color(0xFF172554), Color(0xFFBFDBFE),
        )
        "social" -> CategoryIconPalette(
            Color(0xFF0F766E), Color(0xFF134E4A), Color(0xFF99F6E4),
        )
        "customization" -> CategoryIconPalette(
            Color(0xFF6B21A8), Color(0xFF3B0764), Color(0xFFD8B4FE),
        )
        "productivity" -> CategoryIconPalette(
            Color(0xFF1E40AF), Color(0xFF1E293B), Color(0xFFDBEAFE),
        )
        "health" -> CategoryIconPalette(
            Color(0xFF166534), Color(0xFF14532D), Color(0xFFBBF7D0),
        )
        "education", "educational" -> CategoryIconPalette(
            Color(0xFF92400E), Color(0xFF451A03), Color(0xFFFDE68A),
        )
        else -> CategoryIconPalette(
            Color(0xFF312E81), Color(0xFF171923), Color(0xFFC7D2FE),
        )
    }

    /**
     * OkHttp interceptor that:
     *  1. Sends a descriptive User-Agent & Accept header (fixes Wikimedia 403 on SVG icons!).
     *  2. Retries transient network errors and 429/502/503/504 up to 2 times.
     *  3. Marks non-2xx and HTML responses `Cache-Control: no-store` so failures are never cached.
     */
    class IconHttpInterceptor(private val maxRetries: Int = 2) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val req = original.newBuilder()
                .header("User-Agent", IMAGE_USER_AGENT)
                .header("Accept", IMAGE_ACCEPT)
                .build()

            var attempt = 0
            var lastIo: IOException? = null
            while (attempt <= maxRetries) {
                try {
                    val response = chain.proceed(req)
                    val code = response.code
                    val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                    val isHtmlBody = contentType.contains("text/html") || contentType.contains("application/xhtml")
                    val isRetryable = code == 429 || code == 502 || code == 503 || code == 504

                    if (isRetryable && attempt < maxRetries) {
                        response.close()
                        val waitMs = (250L * (attempt + 1)).coerceAtMost(1200L)
                        try { Thread.sleep(waitMs) } catch (_: InterruptedException) { break }
                        attempt++
                        continue
                    }

                    // Never allow failed HTTP codes or HTML error pages into Coil's disk cache
                    if (!response.isSuccessful || isHtmlBody) {
                        return response.newBuilder()
                            .header("Cache-Control", CacheControl.Builder().noStore().build().toString())
                            .removeHeader("Expires")
                            .build()
                    }

                    return response
                } catch (e: IOException) {
                    lastIo = e
                    if (attempt >= maxRetries) throw e
                    try { Thread.sleep(250L * (attempt + 1)) } catch (_: InterruptedException) { break }
                    attempt++
                }
            }
            throw lastIo ?: IOException("Icon request failed")
        }
    }
}

/**
 * Factory creating ZENQ STORE's centralized, SVG-ready, retry-hardened Coil ImageLoader.
 */
object ZenqImageLoaderFactory {
    const val ICON_CACHE_DIR = "coil_icon_cache"
    private const val DISK_CACHE_BYTES = 96L * 1024L * 1024L // 96 MB

    fun build(context: Context): ImageLoader {
        val appContext = context.applicationContext
        val okHttp = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .addInterceptor(ZenqIconEngine.IconHttpInterceptor(maxRetries = 2))
            .build()

        return ImageLoader.Builder(appContext)
            .okHttpClient(okHttp)
            .components {
                add(SvgDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(appContext.cacheDir.resolve(ICON_CACHE_DIR))
                    .maxSizeBytes(DISK_CACHE_BYTES)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }

    /** Clears both RAM and disk image caches safely (call from Settings -> Clear Cache). */
    fun clearCaches(context: Context) {
        val loader = Coil.imageLoader(context.applicationContext)
        loader.memoryCache?.clear()
        runCatching { loader.diskCache?.clear() }
        ZenqIconEngine.clearFailures()
    }

    fun diskCacheSizeBytes(context: Context): Long = runCatching {
        Coil.imageLoader(context.applicationContext).diskCache?.size ?: 0L
    }.getOrDefault(0L)
}

/**
 * Observes device network restoration via [ConnectivityManager] and increments a retry epoch
 * whenever internet connectivity returns, so previously failed icons reload automatically.
 */
@Composable
fun rememberNetworkRetryEpoch(): Int {
    val context = LocalContext.current
    var epoch by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) return@DisposableEffect onDispose {}

        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (validated && ZenqIconEngine.failedCount() > 0) {
                    mainHandler.post { epoch++ }
                }
            }

            override fun onAvailable(network: Network) {
                if (ZenqIconEngine.failedCount() > 0) {
                    mainHandler.post { epoch++ }
                }
            }
        }

        val registered = runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
    return epoch
}
