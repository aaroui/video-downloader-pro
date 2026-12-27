package com.aaroui.videodownloader

import org.junit.Assert.*
import org.junit.Test

class MetaSessionTest {
    @Test fun canonicalPostOnly() {
        assertEquals("https://www.instagram.com/reel/abc/", MetaSession.target("https://www.instagram.com/reel/abc/?token=fake"))
        assertEquals("https://www.facebook.com/groups/mygroup/posts/123/", MetaSession.target("https://m.facebook.com/groups/mygroup/posts/123/?tracking=x"))
        assertNull(MetaSession.target("https://www.instagram.com/accounts/login/"))
        assertNull(MetaSession.target("https://www.facebook.com.evil.example/reel/123/"))
        assertNull(MetaSession.target("https://www.facebook.com/groups/../posts/123/"))
    }
    @Test fun sessionJarIsSecureAndHostOnly() {
        val target = "https://www.instagram.com/reel/abc/"
        val root = "sessionid=fake_example; csrftoken=fake_csrf; unknown=omit"
        val jar = MetaSession.cookieJar(target, root, root)!!
        assertTrue(jar.startsWith("# Netscape HTTP Cookie File\n"))
        assertTrue(jar.contains("www.instagram.com\tFALSE\t/\tTRUE\t0\tsessionid\tfake_example"))
        assertFalse(jar.contains("unknown"))
        assertFalse(jar.contains("facebook.com"))
        assertNull(MetaSession.cookieJar("https://evil.example/reel/abc/", root, root))
        assertNull(MetaSession.cookieJar(target, root, "sessionid=changed"))
    }
    @Test fun ambiguousMissingAndInjectedCookiesAreRejected() {
        val target = "https://www.facebook.com/reel/123/"
        assertNull(MetaSession.cookieJar(target, "c_user=1", "c_user=1"))
        assertNull(MetaSession.cookieJar(target, "c_user=1; xs=a; xs=b", "c_user=1; xs=a; xs=b"))
        assertNull(MetaSession.cookieJar(target, "c_user=1; xs=a\tbad", "c_user=1; xs=a\tbad"))
        assertTrue(MetaSession.hasSession("www.facebook.com", "c_user=1; xs=fake"))
        assertFalse(MetaSession.hasSession("www.facebook.com", "c_user=1"))
    }
}
