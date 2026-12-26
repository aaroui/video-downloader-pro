package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class PlaylistParserTest {
    @Test fun expandsOnlyValidAvailableUniqueYouTubeEntriesInOrder() {
        val result = PlaylistParser.parse("""
          {"title":"Test playlist","entries":[
            {"id":"abcdefghijk","title":"One","availability":"public"},
            {"id":"ABCDEFGHIJK","title":"Two","availability":"unlisted"},
            {"id":"abcdefghijk","title":"Duplicate"},
            null,
            {"id":"12345678901","title":"[Private video]","availability":"private"},
            {"id":"invalid","url":"https://unknown.example/video.mp4"}
          ]}
        """.trimIndent())
        assertEquals("Test playlist", result.title)
        assertEquals(listOf("https://www.youtube.com/watch?v=abcdefghijk",
            "https://www.youtube.com/watch?v=ABCDEFGHIJK"), result.urls)
        assertEquals(3, result.unavailable)
    }
    @Test fun emptyPlaylistIsHandled() {
        val result = PlaylistParser.parse("""{"title":"Empty","entries":[]}""")
        assertTrue(result.urls.isEmpty())
        assertEquals(0, result.unavailable)
    }
    @Test(expected = IllegalStateException::class)
    fun nonPlaylistIsRejected() {
        PlaylistParser.parse("""{"title":"Video","id":"abcdefghijk"}""")
    }
}
