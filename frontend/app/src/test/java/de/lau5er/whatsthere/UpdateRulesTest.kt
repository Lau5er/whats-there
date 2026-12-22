package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.AppUpdate
import de.lau5er.whatsthere.data.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {
    @Test
    fun comparesReleaseNumbers() {
        assertTrue(UpdateRules.isNewer("v1.0.1", "1.0.0"))
        assertTrue(UpdateRules.isNewer("1.10.0", "1.9.3"))
        assertTrue(UpdateRules.isNewer("1.1", "1.0.9"))
        assertFalse(UpdateRules.isNewer("1.0.0", "1.0.0"))
        assertFalse(UpdateRules.isNewer("1.0.0", "1.2.0"))
        // development builds and odd tags never trigger an update
        assertFalse(UpdateRules.isNewer("1.0.0", "dev-c8216d7"))
        assertFalse(UpdateRules.isNewer("1.1.0-rc1", "1.0.0"))
    }

    private val assets = listOf(
        "https://x/whats-there-v1.1.0-armeabi-v7a.apk",
        "https://x/whats-there-v1.1.0-arm64-v8a.apk",
        "https://x/whats-there-v1.1.0-universal.apk"
    )

    @Test
    fun picksTheApkForThePhone() {
        assertEquals(assets[1], UpdateRules.pickApk(assets, listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(assets[2], UpdateRules.pickApk(assets, listOf("x86_64")))
        assertNull(UpdateRules.pickApk(emptyList(), listOf("arm64-v8a")))
    }

    @Test
    fun readsTheGitHubRelease() {
        val json = """{"tag_name":"v1.1.0","assets":[""" +
            assets.joinToString(",") { """{"name":"a","browser_download_url":"$it"}""" } + """]}"""
        assertEquals(AppUpdate("1.1.0", assets[1]), UpdateRules.fromGitHubRelease(json, listOf("arm64-v8a")))
    }
}
