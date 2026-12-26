package com.aaroui.videodownloader

import java.net.URI
import java.net.URLDecoder

object Links {
    private val pattern = Regex("https://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val mediaExtensions = setOf("mp4", "webm", "mov", "m4v", "mkv", "m3u8")
    private val ytVideoPattern = Regex("[A-Za-z0-9_-]{11}")
    private val ytPlaylistPattern = Regex("[A-Za-z0-9_-]{2,150}")
    private fun hostMatches(host: String, domain: String) = host == domain || host.endsWith(".$domain")
    private fun safeUri(value: String): URI? {
        val uri = try { URI(value) } catch (_: Exception) { return null }
        if (!uri.scheme.equals("https", true) || uri.userInfo != null || uri.port !in listOf(-1, 443) || uri.host == null) return null
        return uri
    }
    private fun isYouTube(uri: URI): Boolean {
        val host = uri.host.lowercase()
        return hostMatches(host, "youtube.com") || host == "youtu.be"
    }
    private fun query(uri: URI, key: String): String? {
        val value = uri.rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == key }?.substringAfter('=', "")
        return try { value?.let { URLDecoder.decode(it, "UTF-8") } } catch (_: Exception) { null }
    }

    fun youtubeVideoId(value: String): String? {
        val uri = safeUri(value) ?: return null
        if (!isYouTube(uri)) return null
        val path = uri.path.orEmpty().trim('/').split('/')
        val id = when {
            uri.host.equals("youtu.be", true) -> path.firstOrNull()
            path.firstOrNull() == "watch" -> query(uri, "v")
            path.firstOrNull() in listOf("shorts", "live", "embed", "v") -> path.getOrNull(1)
            else -> null
        }
        return id?.takeIf { ytVideoPattern.matches(it) }
    }

    fun youtubePlaylistId(value: String): String? {
        val uri = safeUri(value) ?: return null
        if (!isYouTube(uri)) return null
        if (uri.path.orEmpty().trim('/') != "playlist" && youtubeVideoId(value) == null) return null
        return query(uri, "list")?.takeIf { ytPlaylistPattern.matches(it) }
    }

    fun isPlaylistOnly(value: String): Boolean = youtubePlaylistId(value) != null && youtubeVideoId(value) == null
    fun hasOptionalPlaylist(value: String): Boolean = youtubeVideoId(value) != null && youtubePlaylistId(value) != null
    fun playlistUrl(value: String, includeFromVideo: Boolean): String? {
        val id = youtubePlaylistId(value) ?: return null
        return if (isPlaylistOnly(value) || includeFromVideo) "https://www.youtube.com/playlist?list=$id" else null
    }
    fun singleVideoUrl(value: String): String = youtubeVideoId(value)?.let { youtubeWatchUrl(it) } ?: value
    fun youtubeWatchUrl(id: String): String = "https://www.youtube.com/watch?v=$id"
    fun isYoutubeVideoId(id: String): Boolean = ytVideoPattern.matches(id)

    fun platform(value: String): String? {
        val uri = safeUri(value) ?: return null
        val host = uri.host.lowercase()
        if (isYouTube(uri)) {
            return if (youtubeVideoId(value) != null || youtubePlaylistId(value) != null) "YouTube" else null
        }
        if (hostMatches(host, "instagram.com")) return "Instagram"
        if (hostMatches(host, "tiktok.com")) return "TikTok"
        if (hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch")) return "Facebook"
        if (hostMatches(host, "x.com") || hostMatches(host, "twitter.com") || hostMatches(host, "t.co")) return "X"
        if (!host.contains('.') || hostMatches(host, "localhost") || host.all { it.isDigit() || it == '.' }) return null
        if (uri.path?.substringAfterLast('.', "")?.lowercase() in mediaExtensions) return "URL"
        return null
    }

    fun extract(text: String): List<String> = pattern.findAll(text)
        .map { it.value.trimEnd('.', ',', ';', ')', ']', '}', '!', '،') }
        .filter { platform(it) != null }
        .distinct()
        .take(20)
        .toList()
}
