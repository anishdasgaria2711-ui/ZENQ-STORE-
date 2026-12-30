package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedAppEntity
import com.example.data.network.CatalogueRepository
import com.example.data.network.NetworkClient
import com.example.domain.StoreApp
import com.example.ui.components.ZenqAppIcon
import com.example.ui.icons.ZenqIconEngine
import com.example.ui.icons.ZenqImageLoaderFactory
import com.example.ui.theme.ZenqStoreTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqIconEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        ZenqIconEngine.clearFailures()
    }

    @Test
    fun zenqAppIcon_rendersConsistentFallbackAndMetadataAcrossVariants() {
        val sampleDataUri =
            "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        composeRule.setContent {
            ZenqStoreTheme {
                Column {
                    ZenqAppIcon(
                        iconUrl = "https://upload.wikimedia.org/wikipedia/commons/0/09/YouTube_full-color_icon_%282017%29.svg",
                        appName = "YouTube Morphe",
                        category = "Media",
                        size = 54.dp,
                    )
                    ZenqAppIcon(
                        iconUrl = "",
                        appName = "Zero Icon",
                        category = "Games",
                        size = 48.dp,
                    )
                    ZenqAppIcon(
                        iconUrl = sampleDataUri,
                        appName = "Process Tamer",
                        category = "Utility",
                        size = 76.dp,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("YouTube Morphe icon").assertIsDisplayed()
        composeRule.onNodeWithText("ZI").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Process Tamer icon").assertIsDisplayed()
    }

    @Test
    fun catalogueRepository_normalizesBlobAndAlternateIconKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = CatalogueRepository(NetworkClient(context), FakeCachedAppDao())
        val json = """
            [
              {
                "id": "petal",
                "name": "Petal Browser",
                "icon_url": "https://github.com/shreyagarwal72/petal/blob/main/docs/readme/app-icon.png",
                "screenshots": [
                  "https://github.com/shreyagarwal72/petal/blob/main/docs/shot1.png"
                ]
              },
              {
                "id": "process-tamer",
                "name": "Process Tamer",
                "logo": "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
              }
            ]
        """.trimIndent()
        val parsed: List<StoreApp> = repo.parseAppsJson(json)
        assertEquals(2, parsed.size)
        assertEquals(
            "https://raw.githubusercontent.com/shreyagarwal72/petal/main/docs/readme/app-icon.png",
            parsed[0].iconUrl,
        )
        assertEquals(
            "https://raw.githubusercontent.com/shreyagarwal72/petal/main/docs/shot1.png",
            parsed[0].screenshots.firstOrNull(),
        )
        assertTrue(parsed[1].iconUrl.startsWith("data:image/png;base64,"))
    }

    private class FakeCachedAppDao : com.example.data.local.CachedAppDao {
        override fun observeAll(): Flow<List<CachedAppEntity>> = flowOf(emptyList())
        override suspend fun upsertAll(items: List<CachedAppEntity>) = Unit
        override suspend fun deleteByOrigin(origin: String) = Unit
        override suspend fun clearAll() = Unit
    }

    @Test
    fun sanitizeIconUrl_acceptsHttpsHttpAndDataUri_rejectsInvalid() {
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/0/09/YouTube_full-color_icon_%282017%29.svg",
            ZenqIconEngine.sanitizeIconUrl(
                "  https://upload.wikimedia.org/wikipedia/commons/0/09/YouTube_full-color_icon_%282017%29.svg  "
            ),
        )
        val dataUri = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        assertEquals(dataUri, ZenqIconEngine.sanitizeIconUrl(dataUri))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl(""))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("   "))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("#"))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("javascript:alert(1)"))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("https://not a valid host/icon.png"))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("ftp://example.com/icon.png"))
        assertEquals("", ZenqIconEngine.sanitizeIconUrl("https://localhost/icon.png"))
    }

    @Test
    fun normalizeIconUrl_fixesGithubBlobRawAndInsecureHttp() {
        // Real Petal Browser HTML blob URL -> raw.githubusercontent.com
        assertEquals(
            "https://raw.githubusercontent.com/shreyagarwal72/petal/main/docs/readme/app-icon.png",
            ZenqIconEngine.normalizeIconUrl(
                "https://github.com/shreyagarwal72/petal/blob/main/docs/readme/app-icon.png"
            ),
        )
        // Real Mihon github.com/.../raw/... URL -> raw.githubusercontent.com
        assertEquals(
            "https://raw.githubusercontent.com/mihonapp/mihon/main/.github/assets/logo.png",
            ZenqIconEngine.normalizeIconUrl(
                "https://github.com/mihonapp/mihon/raw/main/.github/assets/logo.png"
            ),
        )
        // Real SD Maid SE blob?raw=true -> direct raw
        assertEquals(
            "https://raw.githubusercontent.com/d4rken-org/sdmaid-se/main/fastlane/metadata/android/en-US/images/icon.png",
            ZenqIconEngine.normalizeIconUrl(
                "https://github.com/d4rken-org/sdmaid-se/blob/main/fastlane/metadata/android/en-US/images/icon.png?raw=true"
            ),
        )
        // Real GIMP & DNSNet http:// -> https://
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/thumb/6/67/The_GIMP_icon_-_v3.0.svg",
            ZenqIconEngine.normalizeIconUrl(
                "http://upload.wikimedia.org/wikipedia/commons/thumb/6/67/The_GIMP_icon_-_v3.0.svg"
            ),
        )
        assertEquals(
            "https://f-droid.org/repo/dev.clombardo.dnsnet/en-US/icon_test.png",
            ZenqIconEngine.normalizeIconUrl(
                "http://f-droid.org/repo/dev.clombardo.dnsnet/en-US/icon_test.png"
            ),
        )
    }

    @Test
    fun svgDetection_matchesRepresentativeRealCatalogEntries() {
        // Real YouTube Morphe & YT Music Morphe SVGs
        assertTrue(ZenqIconEngine.isSvgLike("https://upload.wikimedia.org/wikipedia/commons/0/09/YouTube_full-color_icon_%282017%29.svg"))
        assertTrue(ZenqIconEngine.isSvgLike("https://upload.wikimedia.org/wikipedia/commons/6/6a/Youtube_Music_icon.svg"))
        assertTrue(ZenqIconEngine.isSvgLike("https://example.com/logo.svg?sanitize=true#icon"))
        assertTrue(ZenqIconEngine.isSvgLike("data:image/svg+xml;base64,PHN2Zy8+"))

        // Real PNG / WebP entries are not SVGs
        assertFalse(ZenqIconEngine.isSvgLike("https://raw.githubusercontent.com/immich-app/immich/refs/heads/main/mobile/assets/immich-logo.png"))
        assertFalse(ZenqIconEngine.isSvgLike("https://static.wikia.nocookie.net/logo_editing/images/5/50/Winlator.webp/revision/latest?cb=20260107033101"))
        assertFalse(ZenqIconEngine.isSvgLike("https://avatars.githubusercontent.com/u/71636191?v=4"))
    }

    @Test
    fun buildCandidateChain_representativeRealCatalogApps_haveValidFallbackOrder() {
        // 1. YouTube Morphe (Wikimedia SVG)
        val ytMorphe = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://upload.wikimedia.org/wikipedia/commons/0/09/YouTube_full-color_icon_%282017%29.svg",
            repoUrl = "https://gitlab.com/Grininja/community-builds",
        )
        assertEquals(1, ytMorphe.size)
        assertTrue(ytMorphe.first().endsWith(".svg"))

        // 2. YT Music Morphe (Wikimedia SVG)
        val ytMusic = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://upload.wikimedia.org/wikipedia/commons/6/6a/Youtube_Music_icon.svg",
            repoUrl = "https://gitlab.com/Grininja/community-builds",
        )
        assertEquals(1, ytMusic.size)

        // 3. Mihon (github.com/raw -> raw.githubusercontent.com -> jsdelivr -> githack -> owner avatar)
        val mihon = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://github.com/mihonapp/mihon/raw/main/.github/assets/logo.png",
            githubRepo = "mihonapp/mihon",
            repoUrl = "https://github.com/mihonapp/mihon",
        )
        assertEquals("https://raw.githubusercontent.com/mihonapp/mihon/main/.github/assets/logo.png", mihon[0])
        assertTrue(mihon.any { it.contains("cdn.jsdelivr.net/gh/mihonapp/mihon@main") })
        assertTrue(mihon.any { it.contains("raw.githack.com/mihonapp/mihon/main") })
        assertTrue(mihon.any { it == "https://github.com/mihonapp.png?size=256" })

        // 4. Winlator (Wikia WebP + GitHub owner avatar fallback)
        val winlator = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://static.wikia.nocookie.net/logo_editing/images/5/50/Winlator.webp/revision/latest?cb=20260107033101",
            githubRepo = "brunodev85/winlator",
        )
        assertEquals(2, winlator.size)
        assertTrue(winlator[0].contains("Winlator.webp"))
        assertEquals("https://github.com/brunodev85.png?size=256", winlator[1])

        // 5. RustDesk (direct GitHub avatar PNG)
        val rustdesk = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://avatars.githubusercontent.com/u/71636191?v=4",
        )
        assertEquals(listOf("https://avatars.githubusercontent.com/u/71636191?v=4"), rustdesk)

        // 6. Immich (refs/heads/main raw URL -> mirrors -> owner avatar)
        val immich = ZenqIconEngine.buildCandidateChain(
            primaryIconUrl = "https://raw.githubusercontent.com/immich-app/immich/refs/heads/main/mobile/assets/immich-logo.png",
            githubRepo = "immich-app/immich",
        )
        assertTrue(immich.any { it.contains("cdn.jsdelivr.net/gh/immich-app/immich@main/mobile/assets/immich-logo.png") })
        assertTrue(immich.any { it == "https://github.com/immich-app.png?size=256" })
    }

    @Test
    fun apkMirrorResizeProxy_extractsDirectUpstreamUrl() {
        val proxy = "https://www.apkmirror.com/wp-content/themes/APKMirror/ap_resize/ap_resize.php?src=https%3A%2F%2Fdownloadr2.apkmirror.com%2Fwp-content%2Fuploads%2F2024%2F01%2Ficon.png&w=192"
        val extracted = ZenqIconEngine.extractApkMirrorSrc(proxy)
        assertEquals("https://downloadr2.apkmirror.com/wp-content/uploads/2024/01/icon.png", extracted)
        val chain = ZenqIconEngine.buildCandidateChain(proxy)
        assertEquals(extracted, chain.first())
    }

    @Test
    fun wikimediaThumbUrl_extractsOriginalSvgUrl() {
        val gimpHttpThumb = "http://upload.wikimedia.org/wikipedia/commons/thumb/6/67/The_GIMP_icon_-_v3.0.svg/1200px-The_GIMP_icon_-_v3.0.svg.png"
        val chain = ZenqIconEngine.buildCandidateChain(gimpHttpThumb)
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/6/67/The_GIMP_icon_-_v3.0.svg",
            chain.first(),
        )
        assertTrue(ZenqIconEngine.isSvgLike(chain.first()))
    }

    @Test
    fun dataUriDecoding_decodesValidPngAndRejectsInvalid() {
        val valid1x1Png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val bytes = ZenqIconEngine.decodeDataUri(valid1x1Png)
        assertNotNull(bytes)
        // PNG magic bytes: 0x89 0x50 0x4E 0x47
        assertEquals(0x89.toByte(), bytes!![0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])

        assertNull(ZenqIconEngine.decodeDataUri("https://example.com/icon.png"))
        assertNull(ZenqIconEngine.decodeDataUri("data:image/png;base64,"))
    }

    @Test
    fun fallbackInitialsAndCategoryPalettes_areDeterministicAndDistinct() {
        assertEquals("YM", ZenqIconEngine.computeInitials("YouTube Morphe"))
        assertEquals("MI", ZenqIconEngine.computeInitials("Mihon"))
        assertEquals("Z", ZenqIconEngine.computeInitials("  "))

        val mediaPalette = ZenqIconEngine.categoryPalette("Media")
        val gamesPalette = ZenqIconEngine.categoryPalette("Games")
        val musicPalette = ZenqIconEngine.categoryPalette("Music")
        assertNotEquals(mediaPalette.top, gamesPalette.top)
        assertNotEquals(mediaPalette.top, musicPalette.top)
        assertEquals(mediaPalette, ZenqIconEngine.categoryPalette("streaming"))
    }

    @Test
    fun iconHttpInterceptor_addsUserAgent_retries503_andNeverCachesErrorsOrHtml() {
        val interceptor = ZenqIconEngine.IconHttpInterceptor(maxRetries = 2)
        val capturedHeaders = mutableListOf<String?>()

        // 1. Verify retry on transient 503 then success with descriptive User-Agent
        var callCount = 0
        val retryChain = FakeChain(
            Request.Builder().url("https://upload.wikimedia.org/test.svg").build()
        ) { req ->
            capturedHeaders.add(req.header("User-Agent"))
            callCount++
            if (callCount == 1) {
                buildResponse(req, 503, "text/plain", "Service Unavailable")
            } else {
                buildResponse(req, 200, "image/svg+xml", "<svg/>")
            }
        }
        val okResp = interceptor.intercept(retryChain)
        assertEquals(200, okResp.code)
        assertEquals(2, callCount)
        assertTrue(capturedHeaders.all { it?.startsWith("ZENQ-STORE/") == true })

        // 2. Verify HTTP 404 is marked no-store so failures are never cached
        val errChain = FakeChain(
            Request.Builder().url("https://example.com/missing.png").build()
        ) { req ->
            buildResponse(req, 404, "text/plain", "Not Found")
        }
        val errResp = interceptor.intercept(errChain)
        assertEquals(404, errResp.code)
        assertTrue(errResp.header("Cache-Control").orEmpty().contains("no-store"))

        // 3. Verify HTML error body returned with 200 is marked no-store
        val htmlChain = FakeChain(
            Request.Builder().url("https://github.com/bad/blob/main/icon.png").build()
        ) { req ->
            buildResponse(req, 200, "text/html; charset=utf-8", "<html>oops</html>")
        }
        val htmlResp = interceptor.intercept(htmlChain)
        assertTrue(htmlResp.header("Cache-Control").orEmpty().contains("no-store"))
    }

    @Test(expected = IOException::class)
    fun iconHttpInterceptor_throwsAfterMaxRetriesOnNetworkError() {
        val interceptor = ZenqIconEngine.IconHttpInterceptor(maxRetries = 1)
        val chain = FakeChain(Request.Builder().url("https://example.com/down.png").build()) {
            throw IOException("Network unreachable")
        }
        interceptor.intercept(chain)
    }

    @Test
    fun failureTracker_recordsClearsAndRespectsSuccess() {
        val url = "https://example.com/flaky.png"
        assertEquals(0, ZenqIconEngine.failedCount())
        ZenqIconEngine.recordFailure(url)
        assertEquals(1, ZenqIconEngine.failedCount())
        ZenqIconEngine.recordSuccess(url)
        assertEquals(0, ZenqIconEngine.failedCount())
        ZenqIconEngine.recordFailure(url)
        ZenqIconEngine.clearFailures()
        assertEquals(0, ZenqIconEngine.failedCount())
    }

    @Test
    fun imageLoaderFactory_configuresMemoryAndDiskCaches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = ZenqImageLoaderFactory.build(context)
        assertNotNull(loader.memoryCache)
        assertNotNull(loader.diskCache)
        // Confirm SVG decoder factory is registered in Coil component registry
        val hasSvgDecoder = loader.components.decoderFactories.any {
            it.javaClass.name.contains("SvgDecoder", ignoreCase = true)
        }
        assertTrue("SvgDecoder.Factory must be registered on Zenq ImageLoader", hasSvgDecoder)
    }

    private fun buildResponse(req: Request, code: Int, contentType: String, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .header("Content-Type", contentType)
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()

    private class FakeChain(
        private val req: Request,
        private val handler: (Request) -> Response,
    ) : Interceptor.Chain {
        override fun request(): Request = req
        override fun proceed(request: Request): Response = handler(request)
        override fun connection(): Connection? = null
        override fun call(): okhttp3.Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 1000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 1000
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 1000
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}
