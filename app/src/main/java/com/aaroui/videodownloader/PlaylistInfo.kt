package com.aaroui.videodownloader

import org.json.JSONObject

data class PlaylistInfo(val title: String, val uploader: String, val thumbnail: String?,
                        val urls: List<String>, val unavailable: Int)

object PlaylistParser {
    fun parse(raw: String): PlaylistInfo {
        val data = JSONObject(raw.trim())
        val entries = data.optJSONArray("entries") ?: throw IllegalStateException("This link is not a playlist")
        val urls = linkedSetOf<String>()
        var unavailable = 0
        val restricted = setOf("private", "needs_auth", "subscriber_only", "premium_only")
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i)
            val id = item?.optString("id").orEmpty()
            val title = item?.optString("title").orEmpty()
            val availability = item?.optString("availability").orEmpty()
            if (!Links.isYoutubeVideoId(id) || availability in restricted ||
                title.equals("[Private video]", true) || title.equals("[Deleted video]", true)) {
                unavailable++
                continue
            }
            urls.add(Links.youtubeWatchUrl(id))
        }
        return PlaylistInfo(
            data.optString("title", "YouTube"),
            data.optString("uploader").takeUnless { it == "null" }.orEmpty(),
            data.optString("thumbnail").takeIf { it.startsWith("https://") },
            urls.toList(), unavailable
        )
    }
}
