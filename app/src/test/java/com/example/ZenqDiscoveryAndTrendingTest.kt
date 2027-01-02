package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.catalogue.ApkMirrorRssAdapter
import com.example.data.catalogue.AppClassification
import com.example.data.catalogue.AppClassificationPolicy
import com.example.data.catalogue.CatalogueApp
import com.example.data.catalogue.CatalogueNormalizer
import com.example.data.catalogue.FDroidGenuineAdapter
import com.example.data.catalogue.IzzyOnDroidGenuineAdapter
import com.example.data.catalogue.MarketplaceCatalogueRepository
import com.example.data.catalogue.TrendingDiscoveryEngine
import com.example.data.local.CachedAppEntity
import com.example.data.local.ZenqDatabase
import com.example.data.network.NetworkClient
import com.example.domain.StoreApp
import com.example.domain.StoreConfigData
import com.example.domain.StorePlatform
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqDiscoveryAndTrendingTest {

    private fun sampleStoreApp(
        id: String,
        name: String,
        category: String = "Utility",
        stars: Int? = null,
        downloads: Long? = null,
        addedAtMs: Long = 0L,
        lastUpdatedMs: Long = 0L,
        sourceOrigin: String = "F-Droid",
        isNonFree: Boolean = false,
        tags: List<String> = emptyList(),
    ) = StoreApp(
        id = id,
        name = name,
        description = "Description for $name",
        iconUrl = "https://example.com/$id.png",
        repoUrl = "",
        githubRepo = "",
        gitlabRepo = "",
        gitlabDomain = "",
        codebergRepo = "",
        releaseKeyword = "",
        packageName = "com.sample.$id",
        category = category,
        author = "Author $id",
        downloadUrl = "https://example.com/$id.apk",
        screenshots = emptyList(),
        platform = "Android",
        sourceOrigin = sourceOrigin,
        stars = stars,
        downloadCount = downloads,
        isNonFree = isNonFree,
        tags = tags,
        lastUpdatedMs = lastUpdatedMs,
        addedAtMs = addedAtMs,
    )

    private fun sampleModdedApp(
        id: String,
        name: String,
        sourceName: String = "ReVanced",
        versionCode: Long = 100L,
        lastUpdatedMs: Long = 1_000_000L,
        stars: Int? = null,
        downloadCount: Long? = null,
        patches: List<String> = emptyList(),
    ) = CatalogueApp(
        stableId = id,
        packageName = "com.modded.$id",
        name = name,
        summary = "Summary for $name",
        description = "Description for $name",
        versionName = "2.0.0",
        versionCode = versionCode,
        category = "Media",
        sourceId = AppClassificationPolicy.SOURCE_REVANCED_MORPHE,
        sourceName = sourceName,
        classification = AppClassification.MODDED,
        lastUpdatedMs = lastUpdatedMs,
        stars = stars,
        downloadCount = downloadCount,
        patches = patches,
        developer = "Community",
        supportsDirectDownload = true,
    )

    @Test
    fun trendingDiscoveryEngine_buildHomeSections_honestMostDownloadedAndCategories() {
        val now = System.currentTimeMillis()
        val apps = listOf(
            sampleStoreApp("app1", "Alpha Notes", category = "Productivity", stars = 500, downloads = null, addedAtMs = now - 50_000L),
            sampleStoreApp("app2", "Beta Vault", category = "Privacy", stars = 200, downloads = 15_000L, lastUpdatedMs = now - 10_000L),
            sampleStoreApp("app3", "Gamma Player", category = "Media", stars = 1200, downloads = 100_000L, addedAtMs = now - 200_000L),
            sampleStoreApp("app4", "Delta Chat", category = "Social", stars = 80, downloads = null, lastUpdatedMs = now - 5_000L),
            sampleStoreApp("app5", "Epsilon Cam", category = "Photography", stars = 350, downloads = 25_000L, addedAtMs = now - 1_000L),
            sampleStoreApp("app6", "Zeta Tools", category = "Utility", stars = 50, downloads = null),
            sampleStoreApp("app7", "Eta Theme", category = "Customization", stars = 40, downloads = null),
        )

        val sections = TrendingDiscoveryEngine.buildHomeSections(apps, StoreConfigData(), StorePlatform.ALL)

        assertTrue(sections.trendingNow.isNotEmpty())
        assertEquals(3, sections.mostDownloaded.size)
        assertTrue(sections.mostDownloaded.all { (it.downloadCount ?: 0L) > 0L })
        assertFalse(sections.mostDownloaded.any { it.id == "app1" })
        assertTrue(sections.newlyAdded.isNotEmpty())
        assertTrue(sections.productivity.isNotEmpty())
        assertTrue(sections.entertainment.isNotEmpty())
        assertTrue(sections.communication.isNotEmpty())
        assertTrue(sections.photography.isNotEmpty())
        assertTrue(sections.toolsAndUtilities.isNotEmpty())
        assertTrue(sections.securityAndPrivacy.isNotEmpty())
        assertTrue(sections.customization.isNotEmpty())
        assertTrue(sections.openSourceDiscoveries.isNotEmpty())
    }

    @Test
    fun trendingDiscoveryEngine_buildHomeSections_omitsMostDownloadedWhenNoStats() {
        val apps = listOf(
            sampleStoreApp("a1", "One", stars = 100, downloads = null),
            sampleStoreApp("a2", "Two", stars = 200, downloads = null),
            sampleStoreApp("a3", "Three", stars = 50, downloads = 0L),
        )
        val sections = TrendingDiscoveryEngine.buildHomeSections(apps, StoreConfigData(), StorePlatform.ALL)
        assertTrue(sections.mostDownloaded.isEmpty())
    }

    @Test
    fun trendingDiscoveryEngine_getPopularityLabel_transparentSourceBackedLabels() {
        val now = System.currentTimeMillis()
        assertEquals("Most Downloaded • 10k+", TrendingDiscoveryEngine.getPopularityLabel(sampleStoreApp("d1", "D1", downloads = 50_000L)))
        assertEquals("Popular • 1.5k★", TrendingDiscoveryEngine.getPopularityLabel(sampleStoreApp("s1", "S1", stars = 1500)))
        assertEquals("New Discovery", TrendingDiscoveryEngine.getPopularityLabel(sampleStoreApp("n1", "N1", addedAtMs = now - 1000L)))
        assertEquals("Recently Updated", TrendingDiscoveryEngine.getPopularityLabel(sampleStoreApp("u1", "U1", lastUpdatedMs = now - 1000L)))
        assertNull(TrendingDiscoveryEngine.getPopularityLabel(sampleStoreApp("p1", "P1")))
    }

    @Test
    fun trendingDiscoveryEngine_buildModdedSections_newestFirstAndHonestPopularity() {
        val now = System.currentTimeMillis()
        val older = sampleModdedApp("m1", "YouTube ReVanced", sourceName = "ReVanced", versionCode = 200L, lastUpdatedMs = now - 50_000L, patches = listOf("ReVanced AdBlock"))
        val newest = sampleModdedApp("m2", "Spotify Morphe", sourceName = "Morphe", versionCode = 300L, lastUpdatedMs = now - 5_000L, patches = listOf("Morphe Dark"))
        val oldest = sampleModdedApp("m3", "Patched App", sourceName = "Patched", versionCode = 100L, lastUpdatedMs = now - 500_000L, patches = listOf("Mini Patch"))

        val sections = TrendingDiscoveryEngine.buildModdedSections(listOf(older, newest, oldest))

        assertEquals("m2", sections.latestMods.first().stableId)
        assertTrue(sections.revancedPicks.any { it.stableId == "m1" })
        assertTrue(sections.morphePicks.any { it.stableId == "m2" })
        assertTrue(sections.patchedApps.isNotEmpty())
        assertTrue(sections.popularMods.isEmpty())
    }

    @Test
    fun marketplaceCatalogueRepository_preservesCacheOnFailureAndRespectsPageSize() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.cacheDir, "zenq_marketplace_cache").deleteRecursively()

        var izzyFails = false
        val client = NetworkClient(
            context,
            extraInterceptor = Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = when {
                    url.contains("izzysoft") && izzyFails -> return@Interceptor Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("{}".toResponseBody("application/json".toMediaType()))
                        .build()
                    url.contains("izzysoft") && url.contains("api/v1/names") -> {
                        val entries = (1..120).joinToString(",") { "\"com.izzy.app$it\":\"Izzy App $it\"" }
                        "{$entries}"
                    }
                    url.contains("izzysoft") -> return@Interceptor Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("{}".toResponseBody("application/json".toMediaType()))
                        .build()
                    url.contains("search.f-droid.org") -> """
                        {
                          "apps": [
                            {
                              "name": "FDroid Sample",
                              "summary": "Official sample",
                              "icon": "https://f-droid.org/repo/org.fdroid.sample/en-US/icon.png",
                              "url": "https://f-droid.org/en/packages/org.fdroid.sample/"
                            }
                          ]
                        }
                    """.trimIndent()
                    else -> "<rss version=\"2.0\"><channel></channel></rss>"
                }
                val contentType = if (body.trimStart().startsWith("<")) "application/rss+xml" else "application/json"
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            },
        )

        val repo = MarketplaceCatalogueRepository(
            context = context,
            fdroidAdapter = FDroidGenuineAdapter(client),
            izzyAdapter = IzzyOnDroidGenuineAdapter(client),
            apkMirrorRssAdapter = ApkMirrorRssAdapter(client),
            izzyPageSize = 80,
        )

        val first = repo.loadGenuineApps(force = true)
        assertEquals(80, first.apps.count { it.sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID })
        assertTrue(first.canLoadMore)

        val afterMore = repo.loadMoreGenuineApps()
        assertEquals(120, afterMore.apps.count { it.sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID })
        assertFalse(afterMore.canLoadMore)

        // When Izzy fails with 503, previously loaded Izzy apps must be preserved!
        izzyFails = true
        val afterFailure = repo.loadGenuineApps(force = true)
        assertEquals(120, afterFailure.apps.count { it.sourceId == AppClassificationPolicy.SOURCE_IZZYONDROID })
    }

    @Test
    fun cachedAppDao_replaceByOrigin_isAtomicWithNoEmptyEmission() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZenqDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            fun entity(id: String, origin: String) = CachedAppEntity(
                id = id,
                name = "App $id",
                description = "Desc",
                iconUrl = "",
                repoUrl = "",
                githubRepo = "",
                gitlabRepo = "",
                gitlabDomain = "",
                codebergRepo = "",
                releaseKeyword = "",
                packageName = "com.example.$id",
                category = "Utility",
                author = "Author",
                downloadUrl = "",
                screenshotsJoined = "",
                platform = "Android",
                isShizuku = false,
                latestVersion = "1.0.0",
                featured = false,
                isNew = false,
                sourceOrigin = origin,
                cachedAt = 1_000L,
            )

            val dao = db.cachedAppDao()
            dao.upsertAll(
                listOf(
                    entity("orion_1", "Orion-Data"),
                    entity("orion_2", "Orion-Data"),
                    entity("shz_1", "awesome-shizuku"),
                )
            )

            val emissions = mutableListOf<List<CachedAppEntity>>()
            val firstEmissionSeen = kotlinx.coroutines.CompletableDeferred<Unit>()
            val job = launch {
                dao.observeAll().take(2).collect { rows ->
                    emissions.add(rows)
                    if (!firstEmissionSeen.isCompleted) firstEmissionSeen.complete(Unit)
                }
            }
            firstEmissionSeen.await()

            dao.replaceByOrigin(
                "Orion-Data",
                listOf(
                    entity("orion_1", "Orion-Data"),
                    entity("orion_2", "Orion-Data"),
                    entity("orion_3", "Orion-Data"),
                ),
            )
            job.join()

            assertEquals(2, emissions.size)
            assertEquals(2, emissions[0].count { it.sourceOrigin == "Orion-Data" })
            assertEquals(3, emissions[1].count { it.sourceOrigin == "Orion-Data" })
            assertTrue("Must never emit 0 Orion-Data rows during replaceByOrigin", emissions.all { rows ->
                rows.count { it.sourceOrigin == "Orion-Data" } >= 2
            })
        } finally {
            db.close()
        }
    }

    @Test
    fun trendingDiscoveryEngine_excludesModdedAppsFromStoreHeroAndShelves() {
        val modded = sampleStoreApp(
            id = "youtube-morphe",
            name = "YouTube Morphe",
            category = "Media",
            stars = 50_000,
            downloads = 999_999L,
            sourceOrigin = "Orion-Data",
            tags = listOf("morphe", "patched"),
        ).copy(featured = true, patches = listOf("SponsorBlock"))

        val genuine1 = sampleStoreApp("gen1", "LocalSend", category = "Utility", stars = 10_000, sourceOrigin = "F-Droid")
        val genuine2 = sampleStoreApp("gen2", "Cromite", category = "Browsers", stars = 8_000, sourceOrigin = "F-Droid")

        val sections = TrendingDiscoveryEngine.buildHomeSections(
            apps = listOf(modded, genuine1, genuine2),
            config = StoreConfigData(curatedSpotlightIds = listOf("youtube-morphe")),
            platform = StorePlatform.ALL,
        )

        assertFalse(sections.trendingNow.any { it.id == "youtube-morphe" })
        assertFalse(sections.popularApps.any { it.id == "youtube-morphe" })
        assertFalse(sections.entertainment.any { it.id == "youtube-morphe" })
        assertTrue(sections.trendingNow.isNotEmpty())
    }

    @Test
    fun trendingDiscoveryEngine_dailyRotationChangesAcrossSeedsAndAvoidsPreviousDay() {
        val cats = listOf("Media", "Music", "Utility", "Productivity", "Privacy", "Browsers", "Social", "Games", "Reading", "Health")
        val pool = (1..20).map { i ->
            sampleStoreApp(
                id = "app_$i",
                name = "App $i",
                category = cats[i % cats.size],
                stars = 1000 + i * 50,
                sourceOrigin = "F-Droid",
            )
        }

        val day1A = TrendingDiscoveryEngine.buildHomeSections(pool, dailySeed = 20270101, previousFeaturedIds = emptySet()).trendingNow
        val day1B = TrendingDiscoveryEngine.buildHomeSections(pool, dailySeed = 20270101, previousFeaturedIds = emptySet()).trendingNow
        assertEquals("Same daily seed must be stable within a session", day1A.map { it.id }, day1B.map { it.id })

        val day2 = TrendingDiscoveryEngine.buildHomeSections(
            pool,
            dailySeed = 20270102,
            previousFeaturedIds = day1A.map { it.id }.toSet(),
        ).trendingNow

        assertTrue(day2.size >= 6)
        val distinctCategories = day2.map { it.category }.toSet()
        assertTrue("Featured carousel should span diverse categories", distinctCategories.size >= 5)
        assertTrue(
            "Next day should avoid exact previous day picks when alternatives exist",
            day2.map { it.id }.toSet().intersect(day1A.map { it.id }.toSet()).size < day1A.size,
        )
    }

    @Test
    fun trendingDiscoveryEngine_buildModdedSections_sortsBySemanticVersionWhenTimestampTies() {
        val ts = 1_700_000_000_000L
        val v1 = sampleModdedApp("m_old", "Mod Old", lastUpdatedMs = ts).copy(versionName = "1.9.9")
        val v2 = sampleModdedApp("m_new", "Mod New", lastUpdatedMs = ts).copy(versionName = "1.10.0")
        val sections = TrendingDiscoveryEngine.buildModdedSections(listOf(v1, v2))
        assertEquals("m_new", sections.latestMods.first().stableId)
    }

    @Test
    fun catalogueNormalizer_preservesDistinctMarketplaceCategories() {
        assertEquals("Music", CatalogueNormalizer.normalizeCategory("audio"))
        assertEquals("Anime", CatalogueNormalizer.normalizeCategory("anime"))
        assertEquals("Finance", CatalogueNormalizer.normalizeCategory("finance"))
        assertEquals("File Management", CatalogueNormalizer.normalizeCategory("file manager"))
        assertEquals("Reading", CatalogueNormalizer.normalizeCategory("books"))
        assertEquals("Health", CatalogueNormalizer.normalizeCategory("fitness"))
        assertEquals("Tools & Utilities", CatalogueNormalizer.normalizeCategory("utility"))
        assertEquals("Browsers", CatalogueNormalizer.normalizeCategory("browser"))
        assertEquals("Privacy", CatalogueNormalizer.normalizeCategory("vpn"))
        assertEquals("Security", CatalogueNormalizer.normalizeCategory("password"))
    }
}
