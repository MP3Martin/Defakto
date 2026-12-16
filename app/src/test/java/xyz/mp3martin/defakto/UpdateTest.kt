package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.update.compareVersions
import xyz.mp3martin.defakto.data.update.isNewerVersion
import xyz.mp3martin.defakto.data.update.parseLatestRelease
import xyz.mp3martin.defakto.data.update.stripBasicMarkdown

class UpdateTest {

    @Test
    fun `compares numeric version segments`() {
        assertTrue(isNewerVersion("1.0.2", "1.0.1"))
        assertTrue(isNewerVersion("v1.10.0", "1.9.9"))
        assertTrue(isNewerVersion("2.0", "1.99.99"))
        assertTrue(isNewerVersion("1.0.1.1", "1.0.1"))
        assertFalse(isNewerVersion("1.0.1", "1.0.1"))
        assertFalse(isNewerVersion("1.0.0", "1.0.1"))
        assertEquals(0, compareVersions("1.0", "1.0.0"))
        assertEquals(0, compareVersions("V1.0.1", "1.0.1"))
        assertTrue(compareVersions("1.0.1", "1.0.0") > 0)
        assertTrue(compareVersions("1.0.0", "1.0.1") < 0)
    }

    @Test
    fun `parses latest release and selects versioned apk`() {
        val body = """
            {
              "tag_name": "v1.0.2",
              "name": "Defakto 1.0.2",
              "body": "Opravy chyb a vylepseni.",
              "assets": [
                {
                  "name": "Defakto.apk",
                  "browser_download_url": "https://example.test/Defakto.apk"
                },
                {
                  "name": "Defakto-1.0.2.apk",
                  "browser_download_url": "https://example.test/Defakto-1.0.2.apk"
                }
              ]
            }
        """.trimIndent()

        val release = parseLatestRelease(body)

        requireNotNull(release)
        assertEquals("v1.0.2", release.tag)
        assertEquals("Defakto 1.0.2", release.title)
        assertEquals("Opravy chyb a vylepseni.", release.changelog)
        assertEquals("Defakto-1.0.2.apk", release.assetName)
        assertEquals("https://example.test/Defakto-1.0.2.apk", release.downloadUrl)
        assertEquals("1.0.2", release.version)
    }

    @Test
    fun `prefers apk asset matching tag when multiple assets exist`() {
        val body = """
            {
              "tag_name": "v1.0.2",
              "assets": [
                {
                  "name": "Defakto-1.0.3.apk",
                  "browser_download_url": "https://example.test/Defakto-1.0.3.apk"
                },
                {
                  "name": "Defakto-1.0.2.apk",
                  "browser_download_url": "https://example.test/Defakto-1.0.2.apk"
                }
              ]
            }
        """.trimIndent()

        val release = parseLatestRelease(body)

        requireNotNull(release)
        assertEquals("Defakto-1.0.2.apk", release.assetName)
        assertEquals("1.0.2", release.version)
    }

    @Test
    fun `rejects release without usable apk asset`() {
        val body = """
            {
              "tag_name": "v1.0.2",
              "body": "Bez APK",
              "assets": [
                {
                  "name": "Defakto.apk",
                  "browser_download_url": "https://example.test/Defakto.apk"
                },
                {
                  "name": "Defakto-1.0.2.apk",
                  "browser_download_url": ""
                }
              ]
            }
        """.trimIndent()

        assertNull(parseLatestRelease(body))
    }

    @Test
    fun `rejects malformed release json`() {
        assertNull(parseLatestRelease("not json"))
        assertNull(parseLatestRelease("{}"))
    }

    @Test
    fun `strips basic markdown from release changelog`() {
        val body = """
            ## What's changed
            * **Fix** update dialog
            * Use `DownloadManager` for APK download

            **Full Changelog**: https://github.com/MP3Martin/Defakto/compare/v1.0.1...v1.1.1
        """.trimIndent()

        val cleaned = stripBasicMarkdown(body)

        assertEquals(
            """
                What's changed
                • Fix update dialog
                • Use DownloadManager for APK download

                Full Changelog: https://github.com/MP3Martin/Defakto/compare/v1.0.1...v1.1.1
            """.trimIndent(),
            cleaned,
        )
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("##"))
    }

    @Test
    fun `release parser uses cleaned changelog`() {
        val body = """
            {
              "tag_name": "v1.1.1",
              "body": "**Full Changelog**: https://example.test/compare",
              "assets": [
                {
                  "name": "Defakto-1.1.1.apk",
                  "browser_download_url": "https://example.test/Defakto-1.1.1.apk"
                }
              ]
            }
        """.trimIndent()

        val release = parseLatestRelease(body)

        requireNotNull(release)
        assertEquals("Full Changelog: https://example.test/compare", release.changelog)
    }
}
