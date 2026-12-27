package com.aaroui.videodownloader

import java.net.URI

object BrowserNavigation {
    private fun safeUri(value: String): URI? {
        val uri = try { URI(value) } catch (_: Exception) { return null }
        return uri.takeIf { it.scheme.equals("https", true) && it.host != null &&
            it.userInfo == null && it.port in listOf(-1, 443) }
    }
    fun isSafeHttps(value: String): Boolean = safeUri(value) != null
    fun displayHost(value: String): String? = safeUri(value)?.host

    // Do not copy session-bound login URLs into another browser. Open the
    // official sign-in page or a sanitized post URL instead.
    fun externalUrl(value: String): String? {
        val uri = safeUri(value) ?: return null
        if (!OfficialMedia.isOfficialSite(value)) return value
        OfficialMedia.publicPostUrl(value)?.let { return it }
        val host = uri.host.lowercase()
        return if (host == "instagram.com" || host.endsWith(".instagram.com"))
            OfficialMedia.INSTAGRAM_LOGIN else OfficialMedia.FACEBOOK_LOGIN
    }
}
