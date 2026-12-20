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
        assertEquals(false, parsedNoApk.isPrerelease)
    }

    @Test
    fun parseLatestReleaseFromListIncludesPrereleasesSkipsDraftsAndHandlesEmpty() {
        assertNull(AppUpdateManager.parseLatestReleaseFromListJson("[]"))
        assertNull(AppUpdateManager.parseLatestReleaseFromListJson("not json"))

        val draftOnly = """
            [
              {
                "tag_name": "v9.9.9",
                "name": "Черновик",
                "draft": true,
                "prerelease": false,
                "assets": []
              }
            ]
        """.trimIndent()
        assertNull(AppUpdateManager.parseLatestReleaseFromListJson(draftOnly))

        val mixed = """
            [
              {
                "tag_name": "v9.9.9",
                "name": "Draft",
                "draft": true,
                "prerelease": false,
                "assets": []
              },
              {
                "tag_name": "v1.0.12",
                "name": "Сборка 1.0.12",
                "draft": false,
                "prerelease": true,
                "body": "Автосборка #12",
                "html_url": "https://github.com/ShenFRusH/Dangeon/releases/tag/v1.0.12",
                "assets": [
                  {
                    "name": "IronVow-v1.0.12.apk",
                    "browser_download_url": "https://github.com/ShenFRusH/Dangeon/releases/download/v1.0.12/IronVow-v1.0.12.apk",
                    "size": 21000000
                  }
                ]
              },
              {
                "tag_name": "latest-debug",
                "name": "Последняя тестовая сборка (#5)",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v1.0.4",
                "name": "Релиз 1.0.4",
                "draft": false,
                "prerelease": false,
                "assets": []
              }
            ]
        """.trimIndent()
        val picked = AppUpdateManager.parseLatestReleaseFromListJson(mixed)
        assertNotNull(picked)
        assertEquals("v1.0.12", picked!!.tagName)
        assertEquals("1.0.12", picked.effectiveVersion)
        assertTrue(picked.isPrerelease)
        assertEquals("IronVow-v1.0.12.apk", picked.apkName)

        // Legacy latest-debug release extracts build number from title
        val legacyOnly = """
            [
              {
                "tag_name": "latest-debug",
                "name": "Последняя тестовая сборка (#7)",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "IronVow-debug.apk",
                    "browser_download_url": "https://github.com/ShenFRusH/Dangeon/releases/download/latest-debug/IronVow-debug.apk",
                    "size": 19000000
                  }
                ]
              }
            ]
        """.trimIndent()
        val legacy = AppUpdateManager.parseLatestReleaseFromListJson(legacyOnly)
        assertNotNull(legacy)
        assertEquals("1.0.7", legacy!!.effectiveVersion)
        assertTrue(AppUpdateManager.compareVersions(legacy.effectiveVersion, "1.0") > 0)

        // Version comparison edge cases: build segments, stable vs prerelease, unversioned tags
        assertTrue(AppUpdateManager.compareVersions("v1.0.12", "1.0") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("v1.0.12", "1.0.12"))
        assertTrue(AppUpdateManager.compareVersions("v2.0.0", "2.0.0-beta1") > 0)
        assertTrue(AppUpdateManager.compareVersions("v2.0.0-beta1", "2.0.0") < 0)
        assertTrue(AppUpdateManager.compareVersions("latest-debug", "1.0") < 0)

        // Stable wins over prerelease when versions are identical
        val tie = """
            [
              { "tag_name": "v1.0.12", "draft": false, "prerelease": true, "assets": [] },
              { "tag_name": "1.0.12", "draft": false, "prerelease": false, "assets": [] }
            ]
        """.trimIndent()
        val tieWinner = AppUpdateManager.parseLatestReleaseFromListJson(tie)
        assertNotNull(tieWinner)
        assertEquals(false, tieWinner!!.isPrerelease)
    }

    @Test
    fun rollbackCheckpointNeverOverridesNewerLine() {
        assertTrue(BuildConfig.VERSION_NAME.startsWith("1.2."))
        assertTrue(BuildConfig.VERSION_CODE >= 1_010_000)

        assertTrue(AppUpdateManager.compareVersions("v1.1.0", "1.0.99") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.1.1", "1.1.0") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.2.0", "1.1.50") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.0-rollback", "1.0.15") < 0)
        assertTrue(AppUpdateManager.compareVersions("v1.0-rollback", "1.1.0") < 0)
        assertTrue(AppUpdateManager.compareVersions("v1.1.0", "1.0-rollback") > 0)

        val withRollback = """
            [
              {
                "tag_name": "v1.1.0",
                "name": "Сборка 1.1.0 (механики и физика)",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "IronVow-v1.1.0.apk",
                    "browser_download_url": "https://github.com/ShenFRusH/Dangeon/releases/download/v1.1.0/IronVow-v1.1.0.apk",
                    "size": 24000000
                  }
                ]
              },
              {
                "tag_name": "v1.0-rollback",
                "name": "Точка отката v1.0-rollback",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "IronVow-v1.0-rollback.apk",
                    "browser_download_url": "https://github.com/ShenFRusH/Dangeon/releases/download/v1.0-rollback/IronVow-v1.0-rollback.apk",
                    "size": 24000000
                  }
                ]
              },
              {
                "tag_name": "v1.0.25",
                "name": "Сборка 1.0.25",
                "draft": false,
                "prerelease": true,
                "assets": []
              }
            ]
        """.trimIndent()
        val picked = AppUpdateManager.parseLatestReleaseFromListJson(withRollback)
        assertNotNull(picked)
        assertEquals("v1.1.0", picked!!.tagName)

        val rollbackAndOldOnly = """
            [
              { "tag_name": "v1.0-rollback", "draft": false, "prerelease": false, "assets": [] },
              { "tag_name": "v1.0.25", "draft": false, "prerelease": true, "assets": [] }
            ]
        """.trimIndent()
        val pickedOld = AppUpdateManager.parseLatestReleaseFromListJson(rollbackAndOldOnly)
        assertNotNull(pickedOld)
        assertEquals("v1.0.25", pickedOld!!.tagName)
    }
}
