package com.example

import com.example.data.network.ForgeReleaseResolver
import com.example.domain.ForgeType
import com.example.domain.VersionUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ZenqCoreUnitTest {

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
}
