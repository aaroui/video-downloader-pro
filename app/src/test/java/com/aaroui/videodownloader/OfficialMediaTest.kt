package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class OfficialMediaTest {
    @Test fun verifiedHostsOnly() {
        assertTrue(OfficialMedia.isOfficialSite(OfficialMedia.INSTAGRAM_LOGIN))
        assertTrue(OfficialMedia.isOfficialSite(OfficialMedia.FACEBOOK_LOGIN))
        assertTrue(OfficialMedia.isTrustedDownload("https://video.example.fbcdn.net/file.mp4"))
        listOf("http://facebook.com/file.mp4", "https://facebook.com.evil.example/video.mp4",
            "https://facebook.com@evil.example/file.mp4", "https://evil.example/file.mp4",
            "https://facebook.com:8080/file.mp4").forEach {
            assertFalse(OfficialMedia.isTrustedDownload(it))
        }
    }
    @Test fun videoResponsesOnly() {
        assertTrue(OfficialMedia.isVideoResponse("video/mp4", "file.mp4"))
        assertTrue(OfficialMedia.isVideoResponse("application/octet-stream", "file.webm"))
        assertFalse(OfficialMedia.isVideoResponse("text/html", "file.mp4"))
        assertFalse(OfficialMedia.isVideoResponse("application/octet-stream", "file.html"))
        assertEquals("video.mp4", OfficialMedia.cleanName("../../../video.mp4"))
    }
    @Test fun onlyPublicPostLinksWithoutSessionQueries() {
        assertNull(OfficialMedia.publicPostUrl("https://www.instagram.com/accounts/login/?token=abc"))
        assertNull(OfficialMedia.publicPostUrl("https://www.facebook.com/login/?token=abc"))
        assertEquals("https://www.instagram.com/reel/abc/", OfficialMedia.publicPostUrl("https://www.instagram.com/reel/abc/?token=abc"))
        assertEquals("https://www.facebook.com/watch/?v=123", OfficialMedia.publicPostUrl("https://m.facebook.com/watch/?v=123&token=abc"))
    }
}
