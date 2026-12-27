package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class DownloadProfileTest {
    @Test fun youtubeRetainsExistingResolutionAndCombinedStreamPreferences() {
        assertTrue(DownloadProfile.videoFormat(Quality.HD, true).startsWith("b[height=1080][ext=mp4]/"))
        assertTrue(DownloadProfile.videoFormat(Quality.SD, true).startsWith("b[height=720][ext=mp4]/"))
        assertTrue(DownloadProfile.videoFormat(Quality.FAST, true).startsWith("b[height<=720][ext=mp4]/"))
        assertEquals(DownloadProfile.videoFormat(Quality.BEST, false), DownloadProfile.videoFormat(Quality.BEST, true))
        assertNull(DownloadProfile.formatSort(Quality.SD, true))
    }

    @Test fun socialResolutionIsPreferenceInsteadOfHardFilter() {
        for (quality in listOf(Quality.HD, Quality.SD, Quality.LOW)) {
            val format = DownloadProfile.videoFormat(quality, false)
            assertFalse(format.contains("height"))
            assertEquals(DownloadProfile.videoFormat(Quality.BEST, false), format)
            assertEquals("res:${quality.code}", DownloadProfile.formatSort(quality, false))
        }
        assertNull(DownloadProfile.formatSort(Quality.BEST, false))
        assertEquals("ba/b", DownloadProfile.AUDIO_FORMAT)
    }
}
