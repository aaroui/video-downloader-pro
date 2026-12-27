package com.aaroui.videodownloader

/** YouTube has fixed stream resolutions; social videos often have only one format. */
object DownloadProfile {
    const val YOUTUBE_FRAGMENTS = 6
    const val AUDIO_FORMAT = "ba/b"

    fun videoFormat(quality: Quality, youtube: Boolean): String {
        val cap = if (youtube && quality.code > 0) "[height<=${quality.code}]" else ""
        val standard = "bv*${cap}[ext=mp4]+ba[ext=m4a]/b${cap}[ext=mp4]/bv*${cap}+ba/b${cap}"
        if (!youtube) {
            // Keep maximum-quality behavior, but don't reject single-source or
            // portrait videos just because a different resolution was selected.
            return standard
        }
        if (quality == Quality.FAST) return "b[height<=720][ext=mp4]/b[height<=720]/$standard"
        if (quality.code > 0) return "b[height=${quality.code}][ext=mp4]/$standard"
        return standard
    }

    fun formatSort(quality: Quality, youtube: Boolean): String? =
        if (!youtube && quality.code > 0) "res:${quality.code}" else null
}
