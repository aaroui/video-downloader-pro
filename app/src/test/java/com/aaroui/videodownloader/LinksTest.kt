package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class LinksTest {
    @Test fun recognizesPlatforms() {
        assertEquals("Instagram", Links.platform("https://www.instagram.com/reel/abc/"))
        assertEquals("TikTok", Links.platform("https://vm.tiktok.com/xyz/"))
        assertEquals("Facebook", Links.platform("https://fb.watch/xyz/"))
        assertEquals("X", Links.platform("https://x.com/test/status/123"))
    }
    @Test fun acceptsDirectVideo() {
        assertEquals("URL", Links.platform("https://example.org/video.mp4?download=true"))
    }
    @Test fun rejectsInvalidAndImpersonation() {
        assertNull(Links.platform("http://instagram.com/reel/example/"))
        assertNull(Links.platform("https://instagram.com.example.net/reel/"))
        assertNull(Links.platform("https://instagram.com@evil.net/reel/"))
        assertNull(Links.platform("https://127.0.0.1/video.mp4"))
    }
    @Test fun batchDeduplicatesSharedText() {
        assertEquals(listOf("https://x.com/u/status/1", "https://fb.watch/a/"),
            Links.extract("See https://x.com/u/status/1, https://x.com/u/status/1 and https://fb.watch/a/"))
    }
}
