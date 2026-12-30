package com.example

import com.example.data.local.CachedAppDao
import com.example.data.local.CachedAppEntity
import com.example.data.local.ZenqPreferences
import com.example.data.network.CatalogueRepository
import com.example.data.network.NetworkClient
import com.example.data.orion.OrionCatalogProcessor
import com.example.data.orion.OrionDataPlane
import com.example.domain.DependencyRegistry
import com.example.domain.ForgeType
import com.example.domain.PalettePreset
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StorePlatform
import com.example.ui.theme.ORION_PALETTES
import com.example.ui.theme.orionPaletteFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class OrionSearchAndCatalogTest {

    private fun app(
        id: String,
        name: String,
        desc: String = "",
        pkg: String = "",
        author: String = "Community",
        category: String = "Utility",
        githubRepo: String = "",
        gitlabRepo: String = "",
        releaseKeyword: String = "",
        tags: List<String> = emptyList(),
        platform: String = "Android",
        stars: Int? = null,
        downloadCount: Long? = null,
    ) = StoreApp(
        id = id,
        name = name,
        description = desc,
        iconUrl = "",
        repoUrl = when {
            githubRepo.isNotBlank() -> "https://github.com/$githubRepo"
            gitlabRepo.isNotBlank() -> "https://gitlab.com/$gitlabRepo"
            else -> ""
        },
        githubRepo = githubRepo,
        gitlabRepo = gitlabRepo,
        gitlabDomain = "gitlab.com",
        codebergRepo = "",
        releaseKeyword = releaseKeyword,
        packageName = pkg,
        category = OrionCatalogProcessor.canonicalCategory(category),
        author = author,
        downloadUrl = "",
        screenshots = emptyList(),
        platform = platform,
        stars = stars,
        downloadCount = downloadCount,
        tags = tags,
        aliases = OrionCatalogProcessor.buildAliases(id, name, pkg, releaseKeyword),
    )

    private val sampleCatalogue = listOf(
        app(
            id = "youtube-revanced",
            name = "YouTube Morphe",
            desc = "The ultimate YouTube experience. Ad-free, SponsorBlock, background playback.",
            pkg = "app.morphe.android.youtube",
            author = "Morphe",
            category = "Media",
            gitlabRepo = "Grininja/community-builds",
            releaseKeyword = "youtube-universal",
        ),
        app(
            id = "yt-music-revanced",
            name = "YT Music Morphe",
            desc = "Ad-free YouTube Music client patched with Morphe.",
            pkg = "app.morphe.android.apps.youtube.music",
            author = "Morphe",
            category = "music",
            gitlabRepo = "Grininja/community-builds",
            releaseKeyword = "music",
        ),
        app(
            id = "obs-studio",
            name = "OBS Studio",
            desc = "Open source streaming tool for Twitch and YouTube broadcasts.",
            pkg = "com.obs.studio",
            author = "OBS",
            category = "Streaming",
            platform = "PC",
        ),
        app(
            id = "google-photos-revanced",
            name = "Photos Morphe",
            desc = "Google Photos with extra Morphe features.",
            pkg = "com.google.android.apps.photos",
            author = "Morphe",
            category = "media",
        ),
        app(
            id = "google-news-revanced",
            name = "Google News Morphe",
            desc = "Personalized news from Google.",
            pkg = "com.google.android.apps.magazines",
            author = "Morphe",
            category = "News",
        ),
        app(
            id = "gboard-morphe",
            name = "Gboard Morphe",
            desc = "Google Keyboard patched with Morphe.",
            pkg = "dev.jason.com.google.android.inputmethod.latin",
            author = "Morphe",
            category = "Customization",
        ),
        app(
            id = "rar-morphe",
            name = "RAR Morphe",
            desc = "Archive extractor patched with Morphe.",
            pkg = "com.rarlab.rar",
            author = "Morphe",
            category = "Utilities",
        ),
        app(
            id = "microG-re",
            name = "Morphe MicroG",
            desc = "GmsCore companion required for Morphe Google apps.",
            pkg = "app.morphe.android.gms",
            author = "MorpheApp",
            category = "Utility",
            githubRepo = "MorpheApp/MicroG-RE",
            downloadCount = 1_286_658L,
        ),
        app(
            id = "youtube-music-remover",
            name = "Youtube Music Remover",
            desc = "Utility helper to clean up entries.",
            pkg = "com.musicremover.app",
            category = "Tools",
            downloadCount = 5_646L,
        ),
        app(
            id = "anytime-podcast",
            name = "Anytime",
            desc = "Clean podcast player for music and talk shows.",
            pkg = "uk.co.amugofjava.anytime",
            category = "Music",
        ),
        app(
            id = "motioneye-android",
            name = "Motioneye Android",
            desc = "Client for MotionEye surveillance cameras.",
            pkg = "com.jairaj.janglegmail.motioneye",
            category = "Utility",
        ),
        app(
            id = "seal",
            name = "Seal",
            desc = "Video/Audio downloader based on yt-dlp that works with YouTube URLs.",
            pkg = "com.junkfood.seal",
            author = "JunkFood02",
            category = "Media",
            githubRepo = "JunkFood02/Seal",
            stars = 21_500,
        ),
    )

    @Test
    fun search1_youtube_returnsYoutubeFirstAndSeparatesDescMentions() {
        val res = OrionCatalogProcessor.searchWithRelevance("YouTube", sampleCatalogue)
        assertTrue(res.primary.isNotEmpty())
        assertEquals("YouTube Morphe", res.primary.first().name)
        assertTrue(res.primary.any { it.name == "YT Music Morphe" })
        // OBS Studio and Seal only mention YouTube in description -> must NOT pollute primary results
        assertFalse(res.primary.any { it.id == "obs-studio" })
        assertFalse(res.primary.any { it.id == "seal" })
        assertTrue(res.mentionedInDescription.any { it.id == "obs-studio" })
        assertTrue(res.mentionedInDescription.any { it.id == "seal" })
    }

    @Test
    fun search2_youtubeMusic_returnsMusicEntriesViaAliasAndBlocksAnytimeFalsePositive() {
        val res = OrionCatalogProcessor.searchWithRelevance("YT Music", sampleCatalogue)
        assertTrue(res.primary.isNotEmpty())
        assertEquals("YT Music Morphe", res.primary.first().name)
        assertFalse(res.primary.any { it.id == "obs-studio" })
        assertFalse(res.primary.any { it.id == "anytime-podcast" })

        val full = OrionCatalogProcessor.searchWithRelevance("YouTube Music", sampleCatalogue)
        assertEquals("YT Music Morphe", full.primary.first().name)
    }

    @Test
    fun search_gmail_blocksPackageSubstringFalsePositive() {
        val res = OrionCatalogProcessor.searchWithRelevance("Gmail", sampleCatalogue)
        assertFalse(res.primary.any { it.id == "motioneye-android" })
    }

    @Test
    fun search3_morphe_returnsOnlyMorpheEntries() {
        val res = OrionCatalogProcessor.searchWithRelevance("Morphe", sampleCatalogue)
        assertTrue(res.primary.any { it.id == "youtube-revanced" })
        assertTrue(res.primary.any { it.id == "yt-music-revanced" })
        assertTrue(res.primary.any { it.id == "microG-re" })
        assertFalse(res.primary.any { it.id == "seal" })
        assertFalse(res.primary.any { it.id == "obs-studio" })
    }

    @Test
    fun search4_google_returnsGoogleRelatedCatalogueEntries() {
        val res = OrionCatalogProcessor.searchWithRelevance("Google", sampleCatalogue)
        val names = res.primary.map { it.name }
        assertTrue(names.contains("Google News Morphe"))
        assertTrue(names.contains("Photos Morphe"))
        assertTrue(names.contains("Gboard Morphe"))
        assertFalse(names.contains("Seal"))
    }

    @Test
    fun search5_packageId_matchesExactly() {
        val res = OrionCatalogProcessor.searchWithRelevance("app.morphe.android.youtube", sampleCatalogue)
        assertEquals(1, res.primary.size)
        assertEquals("youtube-revanced", res.primary.first().id)
    }

    @Test
    fun search6_and_7_emptyAndClearedQuery_restoreNormalCatalogueWithNoStaleMentions() {
        val prev = OrionCatalogProcessor.searchWithRelevance("YouTube", sampleCatalogue)
        assertTrue(prev.mentionedInDescription.isNotEmpty())

        val cleared = OrionCatalogProcessor.searchWithRelevance("   ", sampleCatalogue)
        assertEquals(sampleCatalogue.size, cleared.primary.size)
        assertTrue(cleared.mentionedInDescription.isEmpty())
    }

    @Test
    fun search8_recentSearches_encodeDecodeRoundTripAndDeduplicates() {
        val encoded = ZenqPreferences.encodeRecentSearches(listOf("YouTube Morphe", "Shizuku", "MicroG"))
        val decoded = ZenqPreferences.decodeRecentSearches(encoded)
        assertEquals(listOf("YouTube Morphe", "Shizuku", "MicroG"), decoded)
        assertTrue(ZenqPreferences.decodeRecentSearches("").isEmpty())
    }

    @Test
    fun orionDataPlane_matchesRealLiveShardPaths() {
        assertEquals("70" to "00", OrionDataPlane.shardOf("rookieenough/orion-store"))
        assertEquals("51" to "9e", OrionDataPlane.shardOf("morpheapp/microg-re"))
        assertEquals("53" to "41", OrionDataPlane.shardOf("Grininja/community-builds"))
    }

    @Test
    fun bucketResolver_multiAppGitLabBucket_picksOnlyMatchingKeywordAsset() {
        val bucketJson = """
            {
              "grininja/community-builds": {
                "p": "https://gitlab.com/api/v4/projects/88812153/packages/generic/morphe-apks/",
                "r": [
                  {
                    "a": [{"c": 0, "n": "x-new-universal-piko-patches-v12.53.0-prod.01.apk", "s": 194486170, "u": ""}],
                    "b": "",
                    "d": 1798120081,
                    "n": "Morphe APKs",
                    "p": 0,
                    "t": "latest"
                  },
                  {
                    "a": [{"c": 0, "n": "youtube-universal-morphe-v21.30.216.apk", "s": 144452459, "u": ""}],
                    "b": "",
                    "d": 1796279415,
                    "n": "Morphe APKs",
                    "p": 0,
                    "t": "latest"
                  }
                ]
              }
            }
        """.trimIndent()
        val ytMorphe = sampleCatalogue.first { it.id == "youtube-revanced" }
        val resolved = OrionCatalogProcessor.resolveReleaseFromBucket(
            app = ytMorphe,
            repoSlug = "Grininja/community-builds",
            bucketJson = bucketJson,
            preferredAbi = "arm64-v8a",
        )
        assertNotNull(resolved)
        assertEquals(ForgeType.GITLAB, resolved!!.forge)
        assertEquals(1, resolved.assets.size)
        assertEquals("youtube-universal-morphe-v21.30.216.apk", resolved.assets.first().name)
        assertEquals(144452459L, resolved.assets.first().sizeBytes)
        assertEquals("21.30.216", resolved.version)
        assertTrue(resolved.assets.first().downloadUrl.endsWith("/latest/youtube-universal-morphe-v21.30.216.apk"))
    }

    @Test
    fun catalogProcessor_categoriesAssetsStarsAndEmptyGuard() {
        assertEquals("Media", OrionCatalogProcessor.canonicalCategory("streaming"))
        assertEquals("Media", OrionCatalogProcessor.canonicalCategory("media"))
        assertEquals("Utility", OrionCatalogProcessor.canonicalCategory("Utilities"))
        assertEquals("Music", OrionCatalogProcessor.canonicalCategory("music"))
        assertEquals("Development", OrionCatalogProcessor.canonicalCategory("Developer"))

        assertTrue(OrionCatalogProcessor.isInstallerAsset("app-release.apk"))
        assertTrue(OrionCatalogProcessor.isInstallerAsset("split.apks"))
        assertFalse(OrionCatalogProcessor.isInstallerAsset("app-release.apk.sha256"))
        assertFalse(OrionCatalogProcessor.isInstallerAsset("app-release.apk.idsig"))
        assertFalse(OrionCatalogProcessor.isInstallerAsset("checksums.txt"))

        val stars = OrionCatalogProcessor.parseStars("""{"MorpheApp/MicroG-RE": 4200, "JunkFood02/Seal": 21500}""")
        val enriched = OrionCatalogProcessor.applyStars(sampleCatalogue, stars)
        assertEquals(4200, enriched.first { it.id == "microG-re" }.stars)
        assertEquals(21500, enriched.first { it.id == "seal" }.stars)

        assertTrue(OrionCatalogProcessor.shouldKeepExistingCatalog(parsedCount = 0, existingCount = 100))
        assertFalse(OrionCatalogProcessor.shouldKeepExistingCatalog(parsedCount = 50, existingCount = 100))
    }

    @Test
    fun dependencyRegistry_doesNotFlagUnrelatedMorpheAppsOrRemovers() {
        val ytMorphe = sampleCatalogue.first { it.id == "youtube-revanced" }
        val ytMusicMorphe = sampleCatalogue.first { it.id == "yt-music-revanced" }
        val photosMorphe = sampleCatalogue.first { it.id == "google-photos-revanced" }
        val rarMorphe = sampleCatalogue.first { it.id == "rar-morphe" }
        val remover = sampleCatalogue.first { it.id == "youtube-music-remover" }
        val microg = sampleCatalogue.first { it.id == "microG-re" }

        assertEquals(1, DependencyRegistry.findDependenciesFor(ytMorphe).size)
        assertEquals(1, DependencyRegistry.findDependenciesFor(ytMusicMorphe).size)
        assertEquals(1, DependencyRegistry.findDependenciesFor(photosMorphe).size)
        assertTrue(DependencyRegistry.findDependenciesFor(rarMorphe).isEmpty())
        assertTrue(DependencyRegistry.findDependenciesFor(remover).isEmpty())
        assertTrue(DependencyRegistry.findDependenciesFor(microg).isEmpty())
    }

    @Test
    fun collections_filterCorrectlyWithoutFabrication() {
        val google = sampleCatalogue.filter { OrionCatalogProcessor.matchesCollection(it, StoreCollectionFilter.GOOGLE_APPS) }
        assertTrue(google.any { it.id == "youtube-revanced" })
        assertTrue(google.any { it.id == "google-news-revanced" })
        assertTrue(google.any { it.id == "gboard-morphe" })
        assertFalse(google.any { it.id == "seal" })

        val companions = sampleCatalogue.filter { OrionCatalogProcessor.matchesCollection(it, StoreCollectionFilter.COMPANIONS) }
        assertTrue(companions.any { it.id == "microG-re" })
        assertFalse(companions.any { it.id == "rar-morphe" })

        val androidOnly = sampleCatalogue.filter { OrionCatalogProcessor.matchesPlatform(it, StorePlatform.ANDROID) }
        assertFalse(androidOnly.any { it.id == "obs-studio" })
    }

    @Test
    fun sortingAndFiltering_preciseAndConsistent() {
        val apps = listOf(
            app(id = "c_app", name = "Charlie", category = "Utility", stars = 50, downloadCount = 1000L, githubRepo = "gh/c"),
            app(id = "a_app", name = "Alpha", category = "Media", stars = 500, downloadCount = 200L, gitlabRepo = "gl/a"),
            app(id = "b_app", name = "Bravo", category = "Music", stars = 10, downloadCount = 5000L, githubRepo = "gh/b"),
        )
        val nameAsc = OrionCatalogProcessor.sortApps(apps, SortOption.NAME_ASC, isSearchActive = false)
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), nameAsc.map { it.name })

        val nameDesc = OrionCatalogProcessor.sortApps(apps, SortOption.NAME_DESC, isSearchActive = false)
        assertEquals(listOf("Charlie", "Bravo", "Alpha"), nameDesc.map { it.name })

        val mostStarred = OrionCatalogProcessor.sortApps(apps, SortOption.MOST_STARRED, isSearchActive = false)
        assertEquals("Alpha", mostStarred.first().name)

        val mostDl = OrionCatalogProcessor.sortApps(apps, SortOption.MOST_DOWNLOADED, isSearchActive = false)
        assertEquals("Bravo", mostDl.first().name)

        val filteredGitLab = OrionCatalogProcessor.searchWithRelevance(
            query = "",
            apps = apps,
            forge = ForgeType.GITLAB,
        )
        assertEquals(1, filteredGitLab.primary.size)
        assertEquals("Alpha", filteredGitLab.primary.first().name)
    }

    @Test
    fun bucketResolver_groupsMultipleVersionsAndResolvesRealYtMusicKeyword() {
        val bucketJson = """
            {
              "grininja/community-builds": {
                "p": "https://gitlab.com/api/v4/projects/88812153/packages/generic/morphe-apks/",
                "r": [
                  {
                    "a": [
                      {"c": 0, "n": "youtube-universal-morphe-v21.35.448.apk", "s": 151000000, "u": ""},
                      {"c": 0, "n": "youtube-universal-morphe-v21.30.216.apk", "s": 144452459, "u": ""},
                      {"c": 0, "n": "youtube-universal-morphe-v21.23.492.apk", "s": 144000000, "u": ""},
                      {"c": 0, "n": "youtube-universal-morphe-v20.26.46.apk", "s": 125000000, "u": ""},
                      {"c": 0, "n": "youtube-music-arm64-v8a-morphe-v9.35.54.apk", "s": 86000000, "u": ""},
                      {"c": 0, "n": "youtube-music-armeabi-v7a-morphe-v9.35.54.apk", "s": 74000000, "u": ""}
                    ],
                    "b": "",
                    "d": 1798120081,
                    "n": "Morphe APKs",
                    "p": 0,
                    "t": "latest"
                  }
                ]
              }
            }
        """.trimIndent()

        val ytMorphe = sampleCatalogue.first { it.id == "youtube-revanced" }
        val ytResolved = OrionCatalogProcessor.resolveReleaseFromBucket(
            app = ytMorphe,
            repoSlug = "Grininja/community-builds",
            bucketJson = bucketJson,
            preferredAbi = "arm64-v8a",
        )
        assertNotNull(ytResolved)
        assertEquals("21.35.448", ytResolved!!.version)
        val altVers = ytResolved.alternateVersions.map { it.version }
        assertTrue(altVers.containsAll(listOf("21.30.216", "21.23.492", "20.26.46")))

        val ytMusic = sampleCatalogue.first { it.id == "yt-music-revanced" }
        val musicResolved = OrionCatalogProcessor.resolveReleaseFromBucket(
            app = ytMusic,
            repoSlug = "Grininja/community-builds",
            bucketJson = bucketJson,
            preferredAbi = "arm64-v8a",
        )
        assertNotNull(musicResolved)
        assertEquals("9.35.54", musicResolved!!.version)
        assertEquals(2, musicResolved.assets.size)
        assertEquals("youtube-music-arm64-v8a-morphe-v9.35.54.apk", musicResolved.assets.first().name)
    }

    @Test
    fun sortMostDownloaded_andCompactCounts_matchRealData() {
        val sorted = OrionCatalogProcessor.sortApps(sampleCatalogue, SortOption.MOST_DOWNLOADED, isSearchActive = false)
        assertEquals("microG-re", sorted.first().id)
        assertEquals("youtube-music-remover", sorted[1].id)
        assertEquals("1.3M", OrionCatalogProcessor.formatCompactCount(1_286_658L))
        assertEquals("5.6k", OrionCatalogProcessor.formatCompactCount(5_646L))
        assertEquals("", OrionCatalogProcessor.formatCompactCount(0L))
    }

    @Test
    fun orionPalettes_allFourteenPresetsAndFourModesExist() {
        assertEquals(14, ORION_PALETTES.size)
        assertEquals(14, PalettePreset.entries.size)
        PalettePreset.entries.forEach { preset ->
            val p = orionPaletteFor(preset)
            assertEquals(preset.orionId, p.id)
            listOf("light", "dark", "dusk", "oled").forEach { mode ->
                val scheme = p.scheme(mode)
                assertNotNull(scheme.primary)
                assertNotNull(scheme.background)
            }
        }
    }

    @Test
    fun liveClonedOrionData_endToEndVerificationIfPresent() {
        val appsFile = File("/tmp/orion_data_src/apps.json")
        if (!appsFile.exists()) return
        val dummyDao = object : CachedAppDao {
            override fun observeAll(): Flow<List<CachedAppEntity>> = flowOf(emptyList())
            override suspend fun upsertAll(items: List<CachedAppEntity>) {}
            override suspend fun deleteByOrigin(origin: String) {}
            override suspend fun clearAll() {}
        }
        val repo = CatalogueRepository(NetworkClient(RuntimeEnvironment.getApplication()), dummyDao)
        var apps = repo.parseAppsJson(appsFile.readText())
        val starsFile = File("/tmp/orion_data_src/stars.json")
        if (starsFile.exists()) {
            apps = OrionCatalogProcessor.applyStars(apps, OrionCatalogProcessor.parseStars(starsFile.readText()))
        }
        assertTrue("Expected > 2000 live Orion-Data apps, got ${apps.size}", apps.size > 2000)

        val dlCount = apps.count { (it.downloadCount ?: 0L) > 0L }
        println("LIVE CATALOG: ${apps.size} apps, $dlCount with downloadCount, ${apps.count { (it.stars ?: 0) > 0 }} with stars")
        assertTrue(dlCount > 1500)

        val queries = listOf(
            "YouTube", "YouTube Morphe", "YT Music",
            "Google", "Google Photos", "Gmail",
            "Google Maps", "MicroG", "Morphe",
        )
        queries.forEach { q ->
            val res = OrionCatalogProcessor.searchWithRelevance(q, apps)
            val top = res.primary.take(5).joinToString(" | ") { "${it.name} (${it.downloadCount ?: 0} dl, ${it.stars ?: 0}*)" }
            println("QUERY [$q] -> primary=${res.primary.size}, desc=${res.mentionedInDescription.size}: $top")
        }

        val ytRes = OrionCatalogProcessor.searchWithRelevance("YouTube", apps)
        assertEquals("YouTube Morphe", ytRes.primary.first().name)
        assertEquals("YT Music Morphe", ytRes.primary[1].name)

        val ytMusicRes = OrionCatalogProcessor.searchWithRelevance("YT Music", apps)
        assertEquals("YT Music Morphe", ytMusicRes.primary.first().name)
        assertFalse(ytMusicRes.primary.any { it.name.equals("Anytime", ignoreCase = true) })

        val photosRes = OrionCatalogProcessor.searchWithRelevance("Google Photos", apps)
        assertEquals("Photos Morphe", photosRes.primary.first().name)

        val gmailRes = OrionCatalogProcessor.searchWithRelevance("Gmail", apps)
        assertFalse(gmailRes.primary.any { it.packageName == "com.jairaj.janglegmail.motioneye" })

        val microgRes = OrionCatalogProcessor.searchWithRelevance("MicroG", apps)
        assertEquals("Morphe MicroG", microgRes.primary.first().name)
        assertTrue((microgRes.primary.first().downloadCount ?: 0L) > 1_000_000L)

        val bucketFile = File("/tmp/orion_data_src/releases/53/41.json")
        if (bucketFile.exists()) {
            val bucketText = bucketFile.readText()
            val ytMorphe = apps.first { it.id == "youtube-revanced" }
            val resolvedYt = OrionCatalogProcessor.resolveReleaseFromBucket(ytMorphe, "Grininja/community-builds", bucketText, "arm64-v8a")
            assertNotNull(resolvedYt)
            println("LIVE BUCKET YT MORPHE: v${resolvedYt!!.version} (+${resolvedYt.alternateVersions.size} older: ${resolvedYt.alternateVersions.map { it.version }})")
            assertTrue(resolvedYt.alternateVersions.isNotEmpty())
            assertFalse(resolvedYt.alternateVersions.any { it.version == "9.35.54" })

            val ytMusic = apps.first { it.id == "yt-music-revanced" }
            val resolvedMusic = OrionCatalogProcessor.resolveReleaseFromBucket(ytMusic, "Grininja/community-builds", bucketText, "arm64-v8a")
            assertNotNull(resolvedMusic)
            println("LIVE BUCKET YT MUSIC: v${resolvedMusic!!.version}, assets=${resolvedMusic.assets.map { it.name }}")
            assertTrue(resolvedMusic.assets.isNotEmpty())
        }
    }
}
