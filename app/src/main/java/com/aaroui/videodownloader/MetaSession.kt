package com.aaroui.videodownloader

import java.net.URI

/**
 * Opt-in, app-owned WebView session for authorized media requests only.
 * Root-path and target-path cookies must agree. The temporary jar is HTTPS,
 * host-only and never contains cookies from another app or browser.
 */
object MetaSession {
    private val names = Regex("[A-Za-z0-9_.-]+")
    private val allowedInstagram = setOf("sessionid", "csrftoken", "ds_user_id", "mid", "ig_did", "rur")
    private val allowedFacebook = setOf("c_user", "xs", "fr", "datr", "sb", "wd")

    fun isMetaLink(url: String): Boolean = Links.platform(url) in setOf("Instagram", "Facebook")
    fun target(url: String): String? = OfficialMedia.publicPostUrl(url)

    private fun parse(header: String?): Map<String, String> {
        val fields = header.orEmpty().split(';').mapNotNull { segment ->
            val pair = segment.trim().split('=', limit = 2)
            if (pair.size != 2) return@mapNotNull null
            val key = pair[0].trim()
            val value = pair[1]
            if (!names.matches(key) || key.length > 128 || value.isEmpty() || value.length > 8192 ||
                value.any { it.code !in 0x21..0x7e }) null else key to value
        }
        // Ambiguous names may represent differently scoped cookies: omit them.
        return fields.groupBy({ it.first }, { it.second }).mapNotNull { (key, values) ->
            values.singleOrNull()?.let { key to it }
        }.toMap()
    }

    fun host(target: String): String? {
        if (target != this.target(target)) return null
        return URI(target).host.takeIf { it == "www.instagram.com" || it == "www.facebook.com" }
    }

    fun hasSession(host: String, header: String?): Boolean {
        val cookies = parse(header)
        return when (host) {
            "www.instagram.com" -> "sessionid" in cookies
            "www.facebook.com" -> "c_user" in cookies && "xs" in cookies
            else -> false
        }
    }

    fun cookieJar(target: String, rootHeader: String?, targetHeader: String?): String? {
        val host = host(target) ?: return null
        val allow = if (host == "www.instagram.com") allowedInstagram else allowedFacebook
        val root = parse(rootHeader)
        val scoped = parse(targetHeader)
        val cookies = root.filter { (key, value) -> key in allow && scoped[key] == value }
        val required = if (host == "www.instagram.com") setOf("sessionid") else setOf("c_user", "xs")
        if (!cookies.keys.containsAll(required)) return null
        return buildString {
            append("# Netscape HTTP Cookie File\n")
            for ((key, value) in cookies) {
                // Host-only, secure, session lifetime, root path already verified.
                append(host).append("\tFALSE\t/\tTRUE\t0\t")
                    .append(key).append('\t').append(value).append('\n')
            }
        }
    }
}
