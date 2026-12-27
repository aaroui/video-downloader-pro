package com.aaroui.videodownloader

import java.net.URI

/**
 * Only media downloads explicitly offered by the official Instagram/Facebook web UI
 * enter this path. It does not extract hidden media URLs or pass sessions to yt-dlp.
 */
object OfficialMedia {
    const val INSTAGRAM_LOGIN = "https://www.instagram.com/accounts/login/"
    const val FACEBOOK_LOGIN = "https://www.facebook.com/login/"
    private val sites = setOf("instagram.com", "facebook.com")
    private val mediaHosts = sites + setOf("cdninstagram.com", "fbcdn.net", "fbsbx.com")
    private val extensions = setOf("mp4", "m4v", "webm", "mov", "mkv", "mpeg", "mpg", "3gp", "ts")

    private fun hostOf(value: String): String? {
        val uri = try { URI(value) } catch (_: Exception) { return null }
        if (!uri.scheme.equals("https", true) || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        return uri.host?.lowercase()
    }
    private fun matches(host: String, hosts: Set<String>) = hosts.any { host == it || host.endsWith(".$it") }
    fun isOfficialSite(url: String) = hostOf(url)?.let { matches(it, sites) } == true
    fun isTrustedDownload(url: String) = hostOf(url)?.let { matches(it, mediaHosts) } == true
    // Do not expose login, account-management or token-bearing browser URLs
    // to the unauthenticated public downloader.
    fun publicPostUrl(value: String): String? {
        val host = hostOf(value) ?: return null
        if (!matches(host, sites)) return null
        val uri = URI(value)
        val segments = uri.path.orEmpty().trim('/').split('/')
        val safe = Regex("[A-Za-z0-9_.-]+")
        if (!segments.all { safe.matches(it) && it != "." && it != ".." }) return null
        if (matches(host, setOf("instagram.com")) && segments.size == 2 &&
            segments[0] in setOf("p", "reel", "tv")) return "https://www.instagram.com/${segments.joinToString("/")}/"
        if (matches(host, setOf("facebook.com"))) {
            if (segments.size == 1 && segments[0] == "watch") {
                val id = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter('=')
                return id?.takeIf { it.matches(Regex("[0-9]+")) }?.let { "https://www.facebook.com/watch/?v=$it" }
            }
            if ((segments.size == 2 && segments[0] in setOf("reel", "videos")) ||
                (segments.size == 3 && segments[1] == "videos") ||
                (segments.size == 3 && segments[0] == "share" && segments[1] in setOf("r", "v")) ||
                (segments.size == 4 && segments[0] == "groups" && segments[2] in setOf("posts", "permalink"))) {
                return "https://www.facebook.com/${segments.joinToString("/")}/"
            }
        }
        return null
    }
    fun isVideoName(name: String) = name.substringAfterLast('.', "").lowercase() in extensions

    fun isVideoResponse(mime: String?, name: String): Boolean {
        val type = mime.orEmpty().substringBefore(';').trim().lowercase()
        return type.startsWith("video/") ||
            (type in setOf("", "application/octet-stream", "binary/octet-stream") && isVideoName(name))
    }

    fun cleanName(name: String): String {
        val last = name.replace('\\', '/').substringAfterLast('/')
            .map { if (it.isISOControl() || it in "<>:\"|?*") '_' else it }
            .joinToString("").trim().trim('.')
        return last.takeIf { it.isNotBlank() }?.let {
            if (it.length <= 150) it else it.substringBeforeLast('.', it).take(130) + "." + it.substringAfterLast('.', "mp4").take(12)
        } ?: "video.mp4"
    }
}
