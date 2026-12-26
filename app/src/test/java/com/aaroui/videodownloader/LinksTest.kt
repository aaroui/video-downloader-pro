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
    @Test fun recognizesYouTubeAndShorts() {
        assertEquals("YouTube", Links.platform("https://youtu.be/abcdefghijk"))
        assertEquals("YouTube", Links.platform("https://m.youtube.com/shorts/abcdefghijk"))
        assertEquals("YouTube", Links.platform("https://www.youtube.com/watch?v=abcdefghijk"))
        assertNull(Links.platform("https://www.youtube.com/@somechannel"))
        assertNull(Links.platform("https://youtube.com.evil.org/watch?v=abcdefghijk"))
        assertNull(Links.platform("https://www.youtube.com/watch?v=not-valid"))
    }
    @Test fun playlistOnlyExpandsWithoutToggle() {
        val list = "https://www.youtube.com/playlist?list=PL_example"
        assertEquals("YouTube", Links.platform(list))
        assertTrue(Links.isPlaylistOnly(list))
        assertEquals(list, Links.playlistUrl(list, false))
    }
    @Test fun watchLinkDoesNotAccidentallyExpandPlaylist() {
        val video = "https://youtu.be/abcdefghijk?list=PL_example"
        assertTrue(Links.hasOptionalPlaylist(video))
        assertNull(Links.playlistUrl(video, false))
        assertEquals("https://www.youtube.com/playlist?list=PL_example", Links.playlistUrl(video, true))
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", Links.singleVideoUrl(video))
    }
}
