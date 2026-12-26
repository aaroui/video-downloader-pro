package com.aaroui.videodownloader

import java.net.URI

object Links {
    private val pattern = Regex("https://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val mediaExtensions = setOf("mp4", "webm", "mov", "m4v", "mkv", "m3u8")
    private fun hostMatches(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    fun platform(value: String): String? {
        val uri = try { URI(value) } catch (_: Exception) { return null }
        if (!uri.scheme.equals("https", true) || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        val host = uri.host?.lowercase() ?: return null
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
