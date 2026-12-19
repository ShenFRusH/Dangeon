package com.example

import com.example.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateManagerTest {

    @Test
    fun normalizeRepoSlugHandlesPlainAndFullUrls() {
        assertEquals("ShenFRusH/Dangeon", AppUpdateManager.DEFAULT_REPO_SLUG)
        assertEquals("ShenFRusH/Dangeon", AppUpdateManager.normalizeRepoSlug("https://github.com/ShenFRusH/Dangeon"))
        assertEquals(
            "ShenFRusH/Dangeon",
            AppUpdateManager.loadRepoSlug(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        )
        assertEquals("owner/ironvow", AppUpdateManager.normalizeRepoSlug("owner/ironvow"))
        assertEquals("owner/ironvow", AppUpdateManager.normalizeRepoSlug("  https://github.com/owner/ironvow/  "))
        assertEquals("owner/ironvow", AppUpdateManager.normalizeRepoSlug("https://github.com/owner/ironvow.git"))
        assertEquals("my-user/my_repo.2", AppUpdateManager.normalizeRepoSlug("github.com/my-user/my_repo.2/releases"))
        assertNull(AppUpdateManager.normalizeRepoSlug(""))
        assertNull(AppUpdateManager.normalizeRepoSlug("onlyone"))
        assertNull(AppUpdateManager.normalizeRepoSlug("bad repo/name"))
    }

    @Test
    fun compareVersionsHandlesPrefixesAndMultiDigitSegments() {
        assertTrue(AppUpdateManager.compareVersions("v1.1", "1.0") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.10.0", "1.2.9") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("v1.0.0", "1.0"))
        assertTrue(AppUpdateManager.compareVersions("0.9.5", "1.0") < 0)
        assertTrue(AppUpdateManager.compareVersions("v2.0-beta1", "1.9.9") > 0)
    }

    @Test
    fun parseReleaseJsonFindsApkAssetOrReturnsNullApk() {
        val withApk = """
            {
              "tag_name": "v1.2.0",
              "name": "Обновление 1.2",
              "body": "Исправлены ошибки и добавлен лут.",
              "html_url": "https://github.com/user/repo/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://github.com/user/repo/releases/download/v1.2.0/notes.txt",
                  "size": 1024
                },
                {
                  "name": "ironvow-1.2.0.apk",
                  "browser_download_url": "https://github.com/user/repo/releases/download/v1.2.0/ironvow-1.2.0.apk",
                  "size": 18432000
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleaseJson(withApk)
        assertNotNull(parsed)
        assertEquals("v1.2.0", parsed!!.tagName)
        assertEquals("1.2.0", parsed.normalizedVersion)
        assertEquals("ironvow-1.2.0.apk", parsed.apkName)
        assertEquals(18432000L, parsed.apkSizeBytes)
        assertTrue(parsed.apkDownloadUrl!!.startsWith("https://"))

        val withoutApk = """
            {
              "tag_name": "v1.3.0",
              "name": "Source only",
              "body": "",
              "html_url": "https://github.com/user/repo/releases/tag/v1.3.0",
              "assets": []
            }
        """.trimIndent()

        val parsedNoApk = AppUpdateManager.parseReleaseJson(withoutApk)
        assertNotNull(parsedNoApk)
        assertNull(parsedNoApk!!.apkDownloadUrl)
    }
}
