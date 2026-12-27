package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class BrowserNavigationTest {
    @Test fun onlySafeHttpsNavigation() {
        assertTrue(BrowserNavigation.isSafeHttps("https://www.instagram.com/accounts/login/"))
        listOf("http://facebook.com/", "javascript:alert(1)", "https://facebook.com@evil.com/",
            "https://facebook.com:8080/", "").forEach { assertFalse(BrowserNavigation.isSafeHttps(it)) }
    }
    @Test fun externalFallbackDoesNotTransferLoginUrls() {
        assertEquals(OfficialMedia.INSTAGRAM_LOGIN,
            BrowserNavigation.externalUrl("https://www.instagram.com/accounts/login/?token=secret"))
        assertEquals(OfficialMedia.FACEBOOK_LOGIN,
            BrowserNavigation.externalUrl("https://m.facebook.com/login/?token=secret"))
        assertEquals("https://www.instagram.com/reel/abc/",
            BrowserNavigation.externalUrl("https://www.instagram.com/reel/abc/?token=secret"))
        assertNull(BrowserNavigation.externalUrl("file:///sdcard/video.mp4"))
    }
}
