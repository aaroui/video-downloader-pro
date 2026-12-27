package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class DownloadProfileTest {
    @Test fun onlyYoutubePrefersCombinedVideo() {
        assertTrue(DownloadProfile.videoFormat(Quality.HD, true).startsWith("b[height=1080][ext=mp4]/"))
        assertTrue(DownloadProfile.videoFormat(Quality.SD, true).startsWith("b[height=720][ext=mp4]/"))
        assertTrue(DownloadProfile.videoFormat(Quality.FAST, true).startsWith("b[height<=720][ext=mp4]/"))
        assertEquals(DownloadProfile.videoFormat(Quality.BEST, false), DownloadProfile.videoFormat(Quality.BEST, true))
        assertTrue(DownloadProfile.videoFormat(Quality.SD, false).startsWith("bv*[height<=720]"))
    }
}
