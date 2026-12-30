package com.example

import com.example.branding.BrandConfig
import com.example.data.local.ZenqPreferences
import com.example.data.network.ForgeReleaseResolver
import com.example.domain.AnimationMode
import com.example.domain.DependencyRegistry
import com.example.domain.DependencyStatusKind
import com.example.domain.ForgeType
import com.example.domain.HomeDiscoverySections
import com.example.domain.InstalledAppInfo
import com.example.domain.StoreApp
import com.example.domain.VersionUtils
import com.example.domain.ZenqSettings
import com.example.ui.motion.ZenqMotionTokens
import org.json.JSONObject
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ZenqCoreUnitTest {

    private fun fakeApp(
        id: String,
        name: String,
        packageName: String = "",
        description: String = "",
        githubRepo: String = "",
        isShizuku: Boolean = false,
        requiresMicroG: Boolean = false,
    ) = StoreApp(
        id = id,
        name = name,
        description = description,
        iconUrl = "",
        repoUrl = if (githubRepo.isNotBlank()) "https://github.com/$githubRepo" else "",
        githubRepo = githubRepo,
        gitlabRepo = "",
        gitlabDomain = "gitlab.com",
        codebergRepo = "",
        releaseKeyword = "apk",
        packageName = packageName,
        category = "Media",
        author = "Upstream",
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        isShizuku = isShizuku,
        requiresMicroG = requiresMicroG,
    )

    private fun fakeInstalled(pkg: String, ver: String) = InstalledAppInfo(
        packageName = pkg,
        appName = pkg,
        versionName = ver,
        versionCode = 1L,
        isSystemApp = false,
        sourceDir = "/data/app/$pkg/base.apk",
        installerPackage = null,
        apkSizeBytes = 1024L,
        requestedPermissions = emptyList(),
        targetSdk = 35,
        minSdk = 24,
        lastUpdateTime = 0L,
    )

    @Test
    fun versionComparison_handlesSemverAndPrefixes() {
        assertTrue(VersionUtils.compareVersions("v2.1.0", "2.0.9") > 0)
        assertTrue(VersionUtils.compareVersions("1.2.3", "1.2.3-beta1") > 0)
        assertEquals(0, VersionUtils.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(VersionUtils.isUpdateAvailable("1.4.2", "v1.5.0"))
        assertFalse(VersionUtils.isUpdateAvailable("1.5.0", "1.4.9"))
    }

    @Test
    fun architectureAndFormatDetection_worksAccurately() {
        assertEquals("arm64-v8a", VersionUtils.detectArchitecture("app-arm64-v8a-release.apk"))
        assertEquals("universal", VersionUtils.detectArchitecture("app-universal.apk"))
        assertEquals("APKS", VersionUtils.detectPackageFormat("bundle.apks"))
        assertEquals("XAPK", VersionUtils.detectPackageFormat("game.xapk"))
        assertTrue(VersionUtils.isInstallableAsset("release.apk"))
        assertFalse(VersionUtils.isInstallableAsset("checksums.txt"))
    }

    @Test
    fun forgeSourceDetection_identifiesGithubGitlabCodebergAndDirect() {
        val gh = VersionUtils.detectSourceFromUrl("https://github.com/RookieEnough/Orion-Store")
        assertEquals(ForgeType.GITHUB, gh.forgeType)
        assertEquals("RookieEnough/Orion-Store", gh.repoSlug)

        val cb = VersionUtils.detectSourceFromUrl("https://codeberg.org/owner/project")
        assertEquals(ForgeType.CODEBERG, cb.forgeType)
        assertEquals("owner/project", cb.repoSlug)

        val gl = VersionUtils.detectSourceFromUrl("https://gitlab.com/group/app")
        assertEquals(ForgeType.GITLAB, gl.forgeType)
        assertEquals("group/app", gl.repoSlug)

        val direct = VersionUtils.detectSourceFromUrl("https://example.org/releases/sample.apk")
        assertEquals(ForgeType.DIRECT, direct.forgeType)
    }

    @Test
    fun obtainiumJson_roundTripWorks() {
        val sample = """{"apps":[{"id":"com.test.app","url":"https://github.com/owner/repo","name":"SampleApp"}]}"""
        val parsed = ForgeReleaseResolver.parseObtainiumJson(sample)
        assertEquals(1, parsed.size)
        assertEquals("SampleApp", parsed.first().name)
        assertEquals(ForgeType.GITHUB, parsed.first().forgeType)

        val exported = ForgeReleaseResolver.exportObtainiumJson(parsed)
        assertTrue(exported.contains("https://github.com/owner/repo"))
    }

    @Test
    fun dependencyRegistry_youtubeMorphe_detectsMicroGStatesAccurately() {
        val ytMorphe = fakeApp(
            id = "yt_morphe",
            name = "YouTube Morphe",
            packageName = "app.morphe.android.youtube",
            description = "Morphe patched YouTube client",
        )

        val missing = DependencyRegistry.evaluate(ytMorphe, emptyMap())
        assertEquals(1, missing.size)
        assertEquals(DependencyRegistry.MORPHE_MICROG_RULE.id, missing.first().rule.id)
        assertEquals(DependencyStatusKind.MISSING, missing.first().status)

        val legacy = DependencyRegistry.evaluate(
            ytMorphe,
            mapOf("app.revanced.android.gms" to fakeInstalled("app.revanced.android.gms", "0.3.1")),
        )
        assertEquals(DependencyStatusKind.INSTALLED_LEGACY, legacy.first().status)

        val outdated = DependencyRegistry.evaluate(
            ytMorphe,
            mapOf("app.morphe.android.gms" to fakeInstalled("app.morphe.android.gms", "7.0.0")),
        )
        assertEquals(DependencyStatusKind.OUTDATED, outdated.first().status)

        val ready = DependencyRegistry.evaluate(
            ytMorphe,
            mapOf("app.morphe.android.gms" to fakeInstalled("app.morphe.android.gms", "8.0.1")),
        )
        assertEquals(DependencyStatusKind.INSTALLED, ready.first().status)
    }

    @Test
    fun dependencyRegistry_revancedAndNoFalsePositives() {
        val revancedYt = fakeApp(
            id = "rv_yt",
            name = "YouTube ReVanced",
            packageName = "app.revanced.android.youtube",
        )
        val rvRules = DependencyRegistry.findDependenciesFor(revancedYt)
        assertEquals(1, rvRules.size)
        assertEquals(DependencyRegistry.REVANCED_GMSCORE_RULE.id, rvRules.first().id)

        val microgSelf = fakeApp(
            id = "microg_re",
            name = "MicroG-RE",
            packageName = "app.morphe.android.gms",
            githubRepo = "MorpheApp/MicroG-RE",
        )
        assertTrue(DependencyRegistry.findDependenciesFor(microgSelf).isEmpty())

        val normalApp = fakeApp(
            id = "seal",
            name = "Seal",
            packageName = "com.junkfood.seal",
            description = "Video/Audio downloader based on yt-dlp",
            githubRepo = "JunkFood02/Seal",
        )
        assertTrue(DependencyRegistry.findDependenciesFor(normalApp).isEmpty())
    }

    @Test
    fun catalogueMirrors_includePrimaryAndFallbacks() {
        assertTrue(BrandConfig.CATALOG_APPS_MIRRORS.size >= 2)
        assertTrue(BrandConfig.CATALOG_APPS_MIRRORS.first().contains("Orion-Data"))
        assertTrue(BrandConfig.CATALOG_APPS_MIRRORS.any { it.contains("jsdelivr.net") })
    }

    @Test
    fun animationModeResolution_handlesExplicitValuesAndLegacyMigration() {
        assertEquals(AnimationMode.FULL, ZenqPreferences.resolveAnimationMode(null, false))
        assertEquals(AnimationMode.REDUCED, ZenqPreferences.resolveAnimationMode(null, true))
        assertEquals(AnimationMode.OFF, ZenqPreferences.resolveAnimationMode("OFF", false))
        assertEquals(AnimationMode.REDUCED, ZenqPreferences.resolveAnimationMode("REDUCED", false))
        assertEquals(AnimationMode.FULL, ZenqPreferences.resolveAnimationMode("FULL", true))
        assertEquals(AnimationMode.REDUCED, ZenqPreferences.resolveAnimationMode("INVALID_ENUM", true))
        assertEquals(AnimationMode.FULL, ZenqPreferences.resolveAnimationMode("INVALID_ENUM", false))
    }

    @Test
    fun zenqSettings_reducedMotionMatchesAnimationMode() {
        assertFalse(ZenqSettings(animationMode = AnimationMode.FULL).reducedMotion)
        assertTrue(ZenqSettings(animationMode = AnimationMode.REDUCED).reducedMotion)
        assertTrue(ZenqSettings(animationMode = AnimationMode.OFF).reducedMotion)
        assertEquals(3, AnimationMode.entries.size)
    }

    @Test
    fun homeSectionsAndMotionTokens_haveSensibleDefaults() {
        val empty = HomeDiscoverySections()
        assertTrue(empty.spotlight.isEmpty())
        assertTrue(empty.categoryCounts.isEmpty())
        assertTrue(empty.mostDownloaded.isEmpty())
        assertTrue(empty.mostStarred.isEmpty())
        assertTrue(ZenqMotionTokens.FastMs in 100..220)
        assertTrue(ZenqMotionTokens.StandardMs in 180..320)
        assertTrue(ZenqMotionTokens.EmphasizedMs in 260..450)
    }

    @Test
    fun bundledLottieAssets_existAndAreValidOfflineJson() {
        val expected = listOf(
            "lottie_splash_pulse.json",
            "lottie_success_check.json",
            "lottie_empty_radar.json",
            "lottie_scan_shield.json",
        )
        expected.forEach { fileName ->
            val file = listOf(
                File("src/main/res/raw/$fileName"),
                File("app/src/main/res/raw/$fileName"),
            ).firstOrNull { it.exists() }
            assertTrue("Missing bundled Lottie asset: $fileName", file != null)
            val json = JSONObject(file!!.readText())
            assertTrue("Missing version field in $fileName", json.has("v"))
            assertTrue("Missing layers in $fileName", json.getJSONArray("layers").length() > 0)
            assertFalse("External asset URL found in $fileName", file.readText().contains("http"))
        }
    }
}
