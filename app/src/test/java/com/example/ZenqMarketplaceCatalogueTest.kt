package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.store.ConnectorSearchResult
import com.example.core.store.SourceDescriptor
import com.example.core.store.SourceStatus
import com.example.core.store.StoreConnector
import com.example.core.store.StoreId
import com.example.core.store.UnifiedListing
import com.example.core.store.UnifiedSearchScope
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.network.NetworkClient
import com.example.data.search.UnifiedSearchEngine
import com.example.domain.StoreApp
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqMarketplaceCatalogueTest {

    private fun fakeClient(context: Context, handler: (String) -> Pair<Int, String>): NetworkClient {
        val interceptor = Interceptor { chain ->
            val url = chain.request().url.toString()
            val (code, body) = handler(url)
            val contentType = if (body.trimStart().startsWith("<")) "application/rss+xml" else "application/json"
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Error $code")
                .body(body.toResponseBody(contentType.toMediaType()))
                .build()
        }
        return NetworkClient(context, extraInterceptor = interceptor)
    }

    @Test
    fun fdroidSearchParser_extractsPackageIconAndGenuineCapabilities() {
        val payload = """
            {
              "apps": [
                {
                  "name": "F-Droid",
                  "summary": "Official free and open-source Android app store",
                  "icon": "https://f-droid.org/repo/org.fdroid.fdroid/en-US/icon.png",
                  "url": "https://f-droid.org/en/packages/org.fdroid.fdroid/"
                },
                {
                  "name": "Broken Entry Without Url",
                  "summary": "Should be skipped",
                  "icon": "",
                  "url": ""
                }
              ]
            }
        """.trimIndent()

        val apps = FDroidGenuineAdapter.parseSearchResponse(payload, categoryHint = "Tools")
        assertEquals(1, apps.size)
        val app = apps.first()
        assertEquals("org.fdroid.fdroid", app.packageName)
        assertEquals("F-Droid", app.name)
        assertEquals("https://f-droid.org/repo/org.fdroid.fdroid/en-US/icon.png", app.iconUrl)
        assertEquals(AppClassification.GENUINE, app.classification)
        assertEquals(AppClassificationPolicy.SOURCE_FDROID, app.sourceId)
        assertEquals("Tools", app.category)
        assertTrue(app.supportsDirectDownload)
        assertFalse(app.externalHandoffOnly)
        assertTrue(app.canDownloadDirectly)
    }

    @Test
    fun fdroidPackageVersionParser_prefersSuggestedVersionCodeAndBuildsDirectApkUrl() {
        val payload = """
            {
              "packageName": "org.fdroid.fdroid",
              "suggestedVersionCode": 2000053,
              "packages": [
                { "versionName": "2.0.1-alpha", "versionCode": 2000099 },
                { "versionName": "1.20.0", "versionCode": 2000053 }
              ]
            }
        """.trimIndent()

        val resolved = FDroidGenuineAdapter.parsePackageVersionJson("org.fdroid.fdroid", payload)
        assertNotNull(resolved)
        assertEquals(2000053L, resolved?.versionCode)
        assertEquals("1.20.0", resolved?.versionName)
        assertEquals("https://f-droid.org/repo/org.fdroid.fdroid_2000053.apk", resolved?.directApkUrl)
    }

    @Test
    fun izzyOnDroidParsers_handleStringVersionCodesAndVerifiedIconPaths() {
        val namesJson = """
            {
              "com.aurora.store": "Aurora Store",
              "net.osmand.plus": "OsmAnd~",
              "invalid package!": "Should Skip"
            }
        """.trimIndent()
        val index = IzzyOnDroidGenuineAdapter.parseNamesIndex(namesJson)
        assertEquals(2, index.size)
        val aurora = index.first { it.packageName == "com.aurora.store" }
        assertEquals("Aurora Store", aurora.name)
        assertEquals(AppClassification.GENUINE, aurora.classification)
        assertEquals("https://apt.izzysoft.de/fdroid/repo/com.aurora.store/en-US/icon.png", aurora.iconUrl)
        assertTrue(aurora.supportsDirectDownload)
        assertFalse(aurora.externalHandoffOnly)

        val pkgJson = """
            {
              "suggestedVersionCode": "78",
              "packages": [
                { "versionName": "4.6.4", "versionCode": "78" },
                { "versionName": "4.6.5-rc", "versionCode": "79" }
              ]
            }
        """.trimIndent()
        val resolved = IzzyOnDroidGenuineAdapter.parsePackageVersionJson("com.aurora.store", pkgJson)
        assertNotNull(resolved)
        assertEquals(78L, resolved?.versionCode)
        assertEquals("4.6.4", resolved?.versionName)
        assertEquals("https://apt.izzysoft.de/fdroid/repo/com.aurora.store_78.apk", resolved?.directApkUrl)
    }

    @Test
    fun apkMirrorRssParser_extractsMetadataAndForbidsDirectDownloads() {
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>APKMirror</title>
                <item>
                  <title>Signal Private Messenger 7.30.2 by Signal Foundation</title>
                  <link>https://www.apkmirror.com/apk/signal-foundation/signal-private-messenger/signal-private-messenger-7-30-2-release/</link>
                  <pubDate>Thu, 01 Jan 2027 08:00:00 +0000</pubDate>
                  <description><![CDATA[<p>Latest signed release APK.</p>]]></description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val items = ApkMirrorRssAdapter.parseRssFeed(rssXml)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("Signal Private Messenger", item.name)
        assertEquals("7.30.2", item.versionName)
        assertEquals("Signal Foundation", item.developer)
        assertEquals(AppClassification.GENUINE, item.classification)
        assertEquals(AppClassificationPolicy.SOURCE_APKMIRROR_RSS, item.sourceId)
        assertFalse(item.supportsDirectDownload)
        assertTrue(item.externalHandoffOnly)
        assertFalse(item.canDownloadDirectly)
        assertTrue(item.webUrl.startsWith("https://www.apkmirror.com/"))
    }

    @Test
    fun classificationPolicy_requiresExplicitMetadataAndNeverGuessesByPackageName() {
        val genericStoreApp = StoreApp(
            id = "org.mozilla.firefox",
            name = "Firefox",
            description = "Open-source browser",
            iconUrl = "",
            repoUrl = "https://github.com/mozilla-mobile/firefox-android",
            githubRepo = "mozilla-mobile/firefox-android",
            gitlabRepo = "",
            gitlabDomain = "",
            codebergRepo = "",
            releaseKeyword = "",
            packageName = "org.mozilla.firefox",
            category = "Browser",
            author = "Mozilla",
            downloadUrl = "",
            screenshots = emptyList(),
            platform = "Android",
        )
        assertEquals(AppClassification.UNKNOWN, AppClassificationPolicy.classifyStoreApp(genericStoreApp))
        assertNull(AppClassificationPolicy.toModdedCatalogueApp(genericStoreApp))

        val morpheApp = genericStoreApp.copy(
            id = "app.morphe.youtube",
            name = "YouTube Morphe",
            packageName = "app.morphe.android.youtube",
            tags = listOf("morphe", "patched"),
            patches = listOf("Ad Block", "SponsorBlock"),
            requiresMicroG = true,
        )
        assertEquals(AppClassification.MODDED, AppClassificationPolicy.classifyStoreApp(morpheApp))
        val mapped = AppClassificationPolicy.toModdedCatalogueApp(morpheApp)
        assertNotNull(mapped)
        assertEquals(AppClassification.MODDED, mapped?.classification)
        assertTrue(mapped?.sourceName?.contains("Morphe") == true)
        assertEquals(2, mapped?.patches?.size)
        assertTrue(mapped?.compatibilityNote?.contains("MicroG") == true)
    }

    @Test
    fun deduplicate_preservesDistinctSourcesAndClassifications() {
        val fdroidSignal = CatalogueApp(
            stableId = "genuine:fdroid:org.thoughtcrime.securesms",
            packageName = "org.thoughtcrime.securesms",
            name = "Signal",
            summary = "F-Droid",
            sourceId = AppClassificationPolicy.SOURCE_FDROID,
            sourceName = "F-Droid",
            classification = AppClassification.GENUINE,
        )
        val fdroidSignalDup = fdroidSignal.copy(stableId = "genuine:fdroid:dup")
        val izzySignal = fdroidSignal.copy(
            stableId = "genuine:izzy:org.thoughtcrime.securesms",
            sourceId = AppClassificationPolicy.SOURCE_IZZYONDROID,
            sourceName = "IzzyOnDroid",
        )
        val moddedSignal = fdroidSignal.copy(
            stableId = "modded:revanced:org.thoughtcrime.securesms",
            sourceId = AppClassificationPolicy.SOURCE_REVANCED_MORPHE,
            sourceName = "ReVanced",
            classification = AppClassification.MODDED,
        )

        val deduped = AppClassificationPolicy.deduplicate(
            listOf(fdroidSignal, fdroidSignalDup, izzySignal, moddedSignal)
        )
        assertEquals(3, deduped.size)
        assertEquals(2, deduped.count { it.classification == AppClassification.GENUINE })
        assertEquals(1, deduped.count { it.classification == AppClassification.MODDED })
    }

    @Test
    fun repository_cachesIsolatesFailuresPaginatesAndReportsUnsupportedSources() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            File(context.cacheDir, "zenq_marketplace_cache/genuine_cache_v1.json").delete()

            val fdroidHits = AtomicInteger(0)
            val izzyNamesJson = buildString {
                append("{")
                for (i in 1..55) {
                    if (i > 1) append(",")
                    append("\"org.izzy.app$i\":\"Izzy App $i\"")
                }
                append("}")
            }

            val client = fakeClient(context) { url ->
                when {
                    url.contains("search.f-droid.org") -> {
                        fdroidHits.incrementAndGet()
                        503 to """{"error":"temporary outage"}"""
                    }
                    url.contains("apt.izzysoft.de/fdroid/api/v1/names") -> 200 to izzyNamesJson
                    url.contains("apkmirror.com/feed") -> 200 to """
                        <rss version="2.0"><channel><item>
                          <title>VLC 3.6.0 by Videolabs</title>
                          <link>https://www.apkmirror.com/apk/videolabs/vlc/vlc-3-6-0-release/</link>
                          <pubDate>Thu, 01 Jan 2027 07:00:00 +0000</pubDate>
                          <description>Signed APK</description>
                        </item></channel></rss>
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }

            var now = 1_000_000L
            val repo = MarketplaceCatalogueRepository(
                context = context,
                fdroidAdapter = FDroidGenuineAdapter(client),
                izzyAdapter = IzzyOnDroidGenuineAdapter(client),
                apkMirrorRssAdapter = ApkMirrorRssAdapter(client),
                cacheTtlMs = 30_000L,
                clockMs = { now },
            )

            val first = repo.loadGenuineApps(force = true)
            assertTrue(first.apps.isNotEmpty())
            assertTrue(first.apps.any { it.sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID })
            assertTrue(first.apps.any { it.sourceId == AppClassificationPolicy.SOURCE_APKMIRROR_RSS })
            assertTrue(first.canLoadMore)

            val apkPure = first.sources.firstOrNull { it.sourceId == AppClassificationPolicy.SOURCE_APKPURE_UNAVAILABLE }
            val uptodown = first.sources.firstOrNull { it.sourceId == AppClassificationPolicy.SOURCE_UPTODOWN_UNAVAILABLE }
            assertEquals(SourceStatus.UNSUPPORTED, apkPure?.status)
            assertEquals(SourceStatus.UNSUPPORTED, uptodown?.status)
            assertFalse(apkPure?.supportsDirectDownload ?: true)
            assertFalse(uptodown?.supportsDirectDownload ?: true)

            val hitsBeforeCache = fdroidHits.get()
            now += 5_000L
            val cached = repo.loadGenuineApps(force = false)
            assertEquals(hitsBeforeCache, fdroidHits.get())
            assertEquals(first.apps.size, cached.apps.size)

            val page2 = repo.loadMoreGenuineApps()
            val izzyCountAfterPage2 = page2.apps.count { it.sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID }
            assertEquals(55, izzyCountAfterPage2)
            assertFalse(page2.canLoadMore)
        }
    }

    @Test
    fun unifiedSearchEngine_scopesGenuineAndModdedSeparatelyWithFaultIsolation() {
        runBlocking {
            val genericApp = StoreApp(
                id = "org.example.notes",
                name = "Signal Notes Generic",
                description = "Plain community app",
                iconUrl = "",
                repoUrl = "https://github.com/example/notes",
                githubRepo = "example/notes",
                gitlabRepo = "",
                gitlabDomain = "",
                codebergRepo = "",
                releaseKeyword = "",
                packageName = "org.example.notes",
                category = "Notes",
                author = "Author",
                downloadUrl = "",
                screenshots = emptyList(),
                platform = "Android",
            )
            val moddedApp = genericApp.copy(
                id = "app.revanced.signal",
                name = "Signal ReVanced",
                packageName = "app.revanced.signal",
                tags = listOf("revanced", "patched"),
                patches = listOf("Custom Theme"),
            )

            val workingGenuine = object : StoreConnector {
                override val descriptor = SourceDescriptor(
                    id = AppClassificationPolicy.SOURCE_FDROID,
                    storeId = StoreId.APP_MARKETPLACE,
                    name = "F-Droid",
                    description = "Official",
                    baseUrl = "https://f-droid.org/",
                    capabilities = emptySet(),
                    isOfficialApi = true,
                )

                override suspend fun search(query: String, limit: Int) = ConnectorSearchResult(
                    source = descriptor,
                    listings = listOf(
                        UnifiedListing(
                            stableId = "genuine:fdroid:org.thoughtcrime.securesms",
                            storeId = StoreId.APP_MARKETPLACE,
                            sourceId = descriptor.id,
                            sourceName = descriptor.name,
                            name = "Signal",
                            description = "Private Messenger",
                            packageName = "org.thoughtcrime.securesms",
                            supportsDirectDownload = true,
                        )
                    ),
                    status = SourceStatus.AVAILABLE,
                )
            }

            val failingGenuine = object : StoreConnector {
                override val descriptor = SourceDescriptor(
                    id = AppClassificationPolicy.SOURCE_IZZYONDROID,
                    storeId = StoreId.APP_MARKETPLACE,
                    name = "IzzyOnDroid",
                    description = "Official",
                    baseUrl = "https://apt.izzysoft.de/fdroid/",
                    capabilities = emptySet(),
                    isOfficialApi = true,
                )

                override suspend fun search(query: String, limit: Int): ConnectorSearchResult {
                    throw RuntimeException("simulated network failure")
                }
            }

            val engine = UnifiedSearchEngine(
                communityRemoteConnectors = emptyList(),
                marketplaceConnectors = emptyList(),
                genuineRemoteConnectors = listOf(workingGenuine, failingGenuine),
            )

            val genuineSnapshots = engine.search(
                query = "signal",
                scope = UnifiedSearchScope.GENUINE,
                localCommunityApps = listOf(genericApp, moddedApp),
                enableRemote = true,
            ).toList()
            val genuineFinal = genuineSnapshots.last()
            assertTrue(genuineFinal.communityResults.isEmpty())
            assertEquals(1, genuineFinal.marketplaceResults.size)
            assertEquals("Signal", genuineFinal.marketplaceResults.first().name)
            assertTrue(genuineFinal.sourceStatuses.any { it.source.id == AppClassificationPolicy.SOURCE_IZZYONDROID && it.status == SourceStatus.DEGRADED })

            val moddedSnapshots = engine.search(
                query = "signal",
                scope = UnifiedSearchScope.MODDED,
                localCommunityApps = listOf(genericApp, moddedApp),
                enableRemote = true,
            ).toList()
            val moddedFinal = moddedSnapshots.last()
            assertEquals(1, moddedFinal.communityResults.size)
            assertEquals("Signal ReVanced", moddedFinal.communityResults.first().name)
            assertTrue(moddedFinal.marketplaceResults.isEmpty())
        }
    }

    @Test
    fun updatesScreen_removedMarketplaceTabAndRetainsAppAndStoreTabs() {
        val file = File("src/main/java/com/example/ui/screens/UpdatesScreen.kt")
        assertTrue(file.exists())
        val content = file.readText()
        assertFalse(content.contains("tab_marketplace_updates"))
        assertFalse(content.contains("MarketplaceUpdatesSectionContent"))
        assertTrue(content.contains("tab_app_updates"))
        assertTrue(content.contains("tab_store_updates"))
    }
}
