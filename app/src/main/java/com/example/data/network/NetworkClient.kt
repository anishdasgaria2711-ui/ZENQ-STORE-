package com.example.data.network

import android.content.Context
import com.example.branding.BrandConfig
import com.example.domain.ForgeType
import com.example.domain.RateLimitInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class NetworkClient(
    context: Context,
    extraInterceptor: okhttp3.Interceptor? = null,
) {
    private val cacheDir = File(context.cacheDir, "zenq_http_cache")
    private val cache = Cache(cacheDir, 24L * 1024L * 1024L)
    private val sharedConnectionPool = ConnectionPool(12, 5, TimeUnit.MINUTES)

    private fun buildDispatcher(maxPerHost: Int = 12): Dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = maxPerHost
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cache(cache)
        .dispatcher(buildDispatcher(maxPerHost = 12))
        .connectionPool(sharedConnectionPool)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .writeTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .apply {
            if (extraInterceptor != null) addInterceptor(extraInterceptor)
        }
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", BrandConfig.USER_AGENT)
                .build()
            chain.proceed(req)
        }
        .build()

    // Dedicated client without HTTP caching for high-throughput APK streaming & Range resume
    val downloadClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(buildDispatcher(maxPerHost = 12))
        .connectionPool(sharedConnectionPool)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .apply {
            if (extraInterceptor != null) addInterceptor(extraInterceptor)
        }
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", BrandConfig.USER_AGENT)
                .build()
            chain.proceed(req)
        }
        .build()

    private val _rateLimits = MutableStateFlow<Map<ForgeType, RateLimitInfo>>(emptyMap())
    val rateLimits: StateFlow<Map<ForgeType, RateLimitInfo>> = _rateLimits.asStateFlow()

    fun recordRateLimit(forge: ForgeType, response: Response) {
        val remaining = response.header("X-RateLimit-Remaining")?.toIntOrNull()
            ?: response.header("RateLimit-Remaining")?.toIntOrNull()
        val limit = response.header("X-RateLimit-Limit")?.toIntOrNull()
            ?: response.header("RateLimit-Limit")?.toIntOrNull()
        val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
            ?: response.header("RateLimit-Reset")?.toLongOrNull()
        if (remaining != null || limit != null) {
            _rateLimits.value = _rateLimits.value + (forge to RateLimitInfo(forge, remaining, limit, reset))
        }
    }

    sealed interface ConditionalGetResult {
        data class NotModified(
            val etag: String,
            val lastModified: String,
        ) : ConditionalGetResult

        data class Body(
            val body: String,
            val etag: String,
            val lastModified: String,
        ) : ConditionalGetResult
    }

    suspend fun getConditional(
        url: String,
        accept: String = "application/json",
        etag: String = "",
        lastModified: String = "",
        bypassCache: Boolean = false,
        forge: ForgeType? = null,
        maxRetries: Int = 2,
    ): ConditionalGetResult = withContext(Dispatchers.IO) {
        var lastException: Exception? = null
        for (attempt in 0..maxRetries) {
            try {
                val builder = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", accept)
                if (etag.isNotBlank()) {
                    builder.header("If-None-Match", etag)
                }
                if (lastModified.isNotBlank()) {
                    builder.header("If-Modified-Since", lastModified)
                }
                if (bypassCache) {
                    // Force origin revalidation while still allowing ETag/304 conditional responses.
                    builder.header("Cache-Control", "max-age=0")
                }
                executeCancellable(builder.build()).use { response ->
                    if (forge != null) recordRateLimit(forge, response)
                    val respEtag = response.header("ETag").orEmpty().ifBlank { etag }
                    val respLastMod = response.header("Last-Modified").orEmpty().ifBlank { lastModified }
                    if (response.code == 304) {
                        return@withContext ConditionalGetResult.NotModified(
                            etag = respEtag,
                            lastModified = respLastMod,
                        )
                    }
                    if (!response.isSuccessful) {
                        val rateLimitErr = parseRateLimitException(response, forge?.label ?: url)
                        if (rateLimitErr != null) {
                            throw rateLimitErr
                        }
                        val code = response.code
                        if ((code == 500 || code == 502 || code == 503 || code == 504) && attempt < maxRetries) {
                            throw IOException("HTTP $code while fetching ${url.substringAfterLast('/')}")
                        }
                        throw NonRetryableHttpException(code, "HTTP $code while fetching ${url.substringAfterLast('/')}")
                    }
                    return@withContext ConditionalGetResult.Body(
                        body = response.body?.string().orEmpty(),
                        etag = respEtag,
                        lastModified = respLastMod,
                    )
                }
            } catch (e: RateLimitException) {
                throw e
            } catch (e: NonRetryableHttpException) {
                throw e
            } catch (e: IOException) {
                lastException = e
                if (e.message?.contains("rate limit", ignoreCase = true) == true) throw e
                if (attempt < maxRetries) {
                    delay(350L * (1 shl attempt))
                }
            }
        }
        throw lastException ?: IOException("Network request failed")
    }

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        forge: ForgeType? = null,
        maxRetries: Int = 2,
    ): String = withContext(Dispatchers.IO) {
        var lastException: Exception? = null
        for (attempt in 0..maxRetries) {
            try {
                val builder = Request.Builder().url(url).get()
                headers.forEach { (k, v) -> builder.header(k, v) }
                executeCancellable(builder.build()).use { response ->
                    if (forge != null) recordRateLimit(forge, response)
                    if (!response.isSuccessful) {
                        val rateLimitErr = parseRateLimitException(response, forge?.label ?: url)
                        if (rateLimitErr != null) {
                            throw rateLimitErr
                        }
                        val code = response.code
                        if (code == 400 || code == 401 || code == 403 || code == 404 || code == 410) {
                            throw NonRetryableHttpException(code, "HTTP $code while fetching ${url.substringAfterLast('/')}")
                        }
                        throw IOException("HTTP $code while fetching ${url.substringAfterLast('/')}")
                    }
                    return@withContext response.body?.string().orEmpty()
                }
            } catch (e: RateLimitException) {
                throw e
            } catch (e: NonRetryableHttpException) {
                throw e
            } catch (e: IOException) {
                lastException = e
                if (e.message?.contains("rate limit", ignoreCase = true) == true) throw e
                if (attempt < maxRetries) {
                    delay(300L * (1 shl attempt))
                }
            }
        }
        throw lastException ?: IOException("Network request failed")
    }

    private suspend fun executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWith(Result.failure(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resumeWith(Result.success(response))
                        if (!cont.isActive && cont.isCancelled) {
                            runCatching { response.close() }
                        }
                    } else {
                        runCatching { response.close() }
                    }
                }
            })
        }

    fun cacheSizeBytes(): Long = runCatching { cache.size() }.getOrDefault(0L)

    fun clearCache() {
        runCatching { cache.evictAll() }
    }

    class RateLimitException(
        val statusCode: Int,
        val resetAtMs: Long?,
        val retryAfterMs: Long?,
        override val message: String,
    ) : IOException(message)

    class NonRetryableHttpException(
        val code: Int,
        override val message: String,
    ) : IOException(message)

    companion object {
        fun parseRateLimitException(
            response: Response,
            label: String,
            nowMs: Long = System.currentTimeMillis(),
        ): RateLimitException? {
            val code = response.code
            if (code != 403 && code != 429) return null

            val remaining = response.header("X-RateLimit-Remaining")?.trim()
            val retryAfterHeader = response.header("Retry-After")?.trim()
            val resetHeader = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()

            val bodyMentionsRateLimit = if (code == 403 && remaining != "0" && retryAfterHeader.isNullOrBlank()) {
                runCatching {
                    val snippet = response.peekBody(512L).string().lowercase(Locale.US)
                    snippet.contains("rate limit") || snippet.contains("abuse detection")
                }.getOrDefault(false)
            } else {
                false
            }

            val isRateLimited = code == 429 ||
                remaining == "0" ||
                !retryAfterHeader.isNullOrBlank() ||
                bodyMentionsRateLimit
            if (!isRateLimited) return null

            val retryAfterMs = parseRetryAfterMs(retryAfterHeader, nowMs)
            val resetAtMs = when {
                retryAfterMs != null && retryAfterMs > 0L -> nowMs + retryAfterMs
                resetHeader != null && resetHeader > 0L -> resetHeader * 1000L
                else -> null
            }

            return RateLimitException(
                statusCode = code,
                resetAtMs = resetAtMs,
                retryAfterMs = retryAfterMs,
                message = "API rate limit reached ($code) on $label.",
            )
        }

        internal fun parseRetryAfterMs(header: String?, nowMs: Long): Long? {
            val raw = header?.trim().orEmpty()
            if (raw.isEmpty()) return null
            raw.toLongOrNull()?.let { seconds ->
                return (seconds.coerceAtLeast(0L)) * 1000L
            }
            val parsedDate = runCatching {
                SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(raw)?.time
            }.getOrNull() ?: return null
            return (parsedDate - nowMs).coerceAtLeast(0L)
        }
    }
}
