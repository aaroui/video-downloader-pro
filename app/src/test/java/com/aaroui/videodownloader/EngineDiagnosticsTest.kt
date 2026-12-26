package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class EngineDiagnosticsTest {
    @Test fun realErrorIsNotHiddenByWarning() {
        val warning = "WARNING: Your yt-dlp version is older than 90 days!\n" + "x".repeat(700)
        val message = EngineDiagnostics.format(warning + "\nERROR: [Instagram] Public video is not available")
        assertEquals("ERROR: [Instagram] Public video is not available", message)
    }
    @Test fun removesPrivateUrl() {
        val message = EngineDiagnostics.format("ERROR: Failed to read https://example.org/video.mp4?token=secret")
        assertFalse(message.contains("secret"))
        assertTrue(message.contains("[URL]"))
    }
    @Test fun preservesOtherFailures() {
        assertEquals("Unable to save file", EngineDiagnostics.format("Unable to save file"))
    }
}
