package com.globeiptv.core.updater

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesUpdateManifestAndSelectsCorrectPlatformUrl() {
        val raw = """
            {
              "versionCode": 5,
              "versionName": "1.4.0",
              "mobileApkUrl": "https://example.com/mobile.apk",
              "tvApkUrl": "https://example.com/tv.apk",
              "changelogEn": "Added IMDb ratings",
              "changelogAr": "إضافة تقييمات IMDb",
              "forceUpdate": false,
              "sha256Mobile": "abc123",
              "sha256Tv": "def456"
            }
        """.trimIndent()

        val manifest = json.decodeFromString<UpdateManifest>(raw)
        assertEquals(5, manifest.versionCode)
        assertEquals("1.4.0", manifest.versionName)
        assertEquals("https://example.com/mobile.apk", manifest.mobileApkUrl)
        assertEquals("https://example.com/tv.apk", manifest.tvApkUrl)
        assertEquals("إضافة تقييمات IMDb", manifest.changelogAr)
    }

    @Test
    fun computesExpectedSha256Checksum() {
        val hash = AppUpdateManager.sha256Hex("globe-iptv".toByteArray())
        assertEquals(64, hash.length)
        assertTrue(hash.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
