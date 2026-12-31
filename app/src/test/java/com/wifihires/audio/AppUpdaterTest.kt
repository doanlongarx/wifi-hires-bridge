package com.wifihires.audio

import com.wifihires.audio.core.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun semverComparisonWorks() {
        assertTrue(AppUpdater.isNewerVersion("v1.2.1", "1.2.0"))
        assertTrue(AppUpdater.isNewerVersion("1.10.0", "1.2.9"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.99.99"))
        assertFalse(AppUpdater.isNewerVersion("v1.2.0", "1.2.0"))
        assertFalse(AppUpdater.isNewerVersion("1.1.9", "1.2.0"))
        assertFalse(AppUpdater.isNewerVersion("", "1.2.0"))
    }

    @Test
    fun parseReleaseJsonFindsApkAsset() {
        val sample = """
            {
              "tag_name": "v1.3.0",
              "name": "Wi-Fi Hi-Res Bridge v1.3.0",
              "body": "- Sửa lỗi lệch tần số lấy mẫu\n- Thêm tự động cập nhật trong app",
              "draft": false,
              "html_url": "https://github.com/doanlongarx/wifi-hires-bridge/releases/tag/v1.3.0",
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 123,
                  "browser_download_url": "https://example.com/notes.txt"
                },
                {
                  "name": "WiFi-HiRes-Bridge-v1.3.0.apk",
                  "size": 3850000,
                  "browser_download_url": "https://example.com/WiFi-HiRes-Bridge-v1.3.0.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdater.parseReleaseJson(sample)
        assertNotNull(info)
        assertEquals("1.3.0", info!!.version)
        assertEquals("WiFi-HiRes-Bridge-v1.3.0.apk", info.apkName)
        assertEquals(3850000L, info.apkSizeBytes)
        assertTrue(info.apkDownloadUrl.endsWith(".apk"))
    }

    @Test
    fun parseReleaseJsonIgnoresDraftOrMissingApk() {
        val draft = """{"tag_name":"v2.0.0","draft":true,"assets":[{"name":"app.apk","browser_download_url":"https://x/app.apk","size":99}]}"""
        assertNull(AppUpdater.parseReleaseJson(draft))

        val noApk = """{"tag_name":"v2.0.0","draft":false,"assets":[{"name":"src.zip","browser_download_url":"https://x/src.zip","size":99}]}"""
        assertNull(AppUpdater.parseReleaseJson(noApk))
    }
}
