package sp.phone.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用内更新清单（update.json）解析、URL 白名单防篡改与通道地址校验。
 */
class UpdateInfoTest {

    private val repo = "acer-xhy/XNGA"

    @Test
    fun validManifestIsParsedCompletely() {
        val json = """
            {
              "tag_name": "0.1.4",
              "version_name": "v0.1.4",
              "version_code": 1004,
              "body": "中文说明\n\n---\nEnglish notes",
              "html_url": "https://github.com/acer-xhy/XNGA/releases/tag/0.1.4",
              "prerelease": false,
              "apk": {
                "name": "nga_phone_0.1.4.apk",
                "size": 14576640,
                "sha256": "ABCDEF0123456789",
                "url": "https://github.com/acer-xhy/XNGA/releases/download/0.1.4/nga_phone_0.1.4.apk"
              },
              "mirrors": ["https://gh-proxy.com", "https://ghfast.top/"]
            }
        """.trimIndent()

        val info = UpdateInfo.parse(json, repo)
        assertEquals("0.1.4", info.tagName)
        assertEquals("0.1.4", info.versionName)
        assertEquals(1004L, info.versionCode)
        assertEquals("中文说明", info.chineseNotes(500))
        assertEquals("https://github.com/acer-xhy/XNGA/releases/tag/0.1.4", info.htmlUrl)
        assertEquals("https://github.com/acer-xhy/XNGA/releases/download/0.1.4/nga_phone_0.1.4.apk", info.apkUrl)
        assertEquals("abcdef0123456789", info.sha256)
        assertTrue(info.isUsable())
        assertTrue(info.hasChecksum())
        assertEquals(listOf("https://gh-proxy.com/", "https://ghfast.top/"), info.mirrors)
    }

    @Test
    fun hijackedExternalUrlsAreRejected() {
        val json = """
            {
              "tag_name": "9.9.9",
              "version_name": "9.9.9",
              "version_code": 9009009,
              "body": "fake",
              "html_url": "https://evil.example.com/phishing",
              "apk": {
                "name": "fake.apk",
                "size": 100,
                "sha256": "",
                "url": "https://evil.example.com/fake.apk"
              }
            }
        """.trimIndent()

        val info = UpdateInfo.parse(json, repo)
        assertEquals("", info.htmlUrl)
        assertEquals("", info.apkUrl)
        assertFalse(info.isUsable())
    }

    @Test
    fun repoMismatchAndPathTraversalUrlsAreRejected() {
        assertEquals("", UpdateInfo.sanitizeReleaseUrl("https://github.com/other/XNGA/releases/tag/0.1.4", repo))
        assertEquals("", UpdateInfo.sanitizeReleaseUrl("http://github.com/acer-xhy/XNGA/releases/tag/0.1.4", repo))
        assertEquals("", UpdateInfo.sanitizeReleaseUrl("https://github.com/acer-xhy/XNGA/releases/../../other/repo", repo))
        assertEquals("", UpdateInfo.sanitizeReleaseUrl("https://user@github.com/acer-xhy/XNGA/releases/tag/0.1.4", repo))
        assertEquals("", UpdateInfo.sanitizeReleaseUrl("https://github.com:443/acer-xhy/XNGA/releases/tag/0.1.4", repo))
    }

    @Test
    fun invalidMirrorsAreFilteredAndFallbackToDefaults() {
        val json = """
            {
              "tag_name": "0.1.4",
              "version_code": 1004,
              "apk": {
                "name": "nga_phone_0.1.4.apk",
                "size": 1024,
                "sha256": "deadbeef",
                "url": "https://github.com/acer-xhy/XNGA/releases/download/0.1.4/nga_phone_0.1.4.apk"
              },
              "mirrors": [
                "http://insecure.example.com/",
                "https://user:pass@proxy.example.com/",
                "https://proxy.example.com/?q=1",
                "not a url"
              ]
            }
        """.trimIndent()

        val info = UpdateInfo.parse(json, repo)
        assertEquals(UpdateChecker.DEFAULT_MIRRORS, info.mirrors)
    }

    @Test
    fun legacyAssetsFormatIsStillSupportedAndValidated() {
        val json = """
            {
              "tag_name": "0.1.4",
              "version_code": 1004,
              "assets": [
                {
                  "name": "nga_phone_0.1.4.apk",
                  "browser_download_url": "https://github.com/acer-xhy/XNGA/releases/download/0.1.4/nga_phone_0.1.4.apk"
                }
              ]
            }
        """.trimIndent()

        val info = UpdateInfo.parse(json, repo)
        assertTrue(info.isUsable())
        assertFalse(info.hasChecksum())
        assertEquals("nga_phone_0.1.4.apk", info.apkName)
    }

    @Test
    fun chineseNotesTruncatesAtLimitAndStripsSeparator() {
        val info = UpdateInfo()
        info.body = "第一段\n第二段\n---\n### 安装包校验\n表格"
        assertEquals("第一段\n第二段", info.chineseNotes(100))
        assertEquals("第一段…", info.chineseNotes(3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyJsonThrows() {
        UpdateInfo.parse("   ", repo)
    }

    @Test
    fun mirrorPortsAreRejectedAndPathsAreAllowed() {
        assertEquals("", UpdateInfo.sanitizeMirrorPrefix("https://proxy.example.com:8443/"))
        assertEquals("https://proxy.example.com/foo/", UpdateInfo.sanitizeMirrorPrefix("https://proxy.example.com/foo"))
    }

    @Test
    fun manifestUrlSwitchesByChannel() {
        assertEquals(
            "https://github.com/acer-xhy/XNGA/releases/download/preview/update.json",
            UpdateChecker.manifestUrl(repo, "preview")
        )
        assertEquals(
            "https://github.com/acer-xhy/XNGA/releases/latest/download/update.json",
            UpdateChecker.manifestUrl(repo, "stable")
        )
        assertEquals(
            "https://github.com/acer-xhy/XNGA/releases/latest/download/update.json",
            UpdateChecker.manifestUrl(repo, "")
        )
    }
}
