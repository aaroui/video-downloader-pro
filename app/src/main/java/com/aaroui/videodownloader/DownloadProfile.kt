package com.aaroui.videodownloader

/** Prefer a combined stream when it meets the selected YouTube resolution. */
object DownloadProfile {
    const val YOUTUBE_FRAGMENTS = 6
    fun videoFormat(quality: Quality, youtube: Boolean): String {
        val cap = if (quality.code > 0) "[height<=${quality.code}]" else ""
        val standard = "bv*${cap}[ext=mp4]+ba[ext=m4a]/b${cap}[ext=mp4]/bv*${cap}+ba/b${cap}"
        if (!youtube) return standard
        if (quality == Quality.FAST) {
            // This explicit speed preset may select a smaller combined file to avoid
            // a second transfer and a merge. If none is available, use <=720p.
            return "b[height<=720][ext=mp4]/b[height<=720]/$standard"
        }
        if (quality.code > 0) return "b[height=${quality.code}][ext=mp4]/$standard"
        return standard
    }
}
