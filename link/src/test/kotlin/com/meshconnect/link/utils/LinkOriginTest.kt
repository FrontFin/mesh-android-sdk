package com.meshconnect.link.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class LinkOriginTest {
    @Test
    fun `origin keeps scheme host and port only`() {
        assertEquals("https://link.meshconnect.com", URL("https://LINK.MeshConnect.com/a?b=c#d").origin())
        assertEquals("https://link.meshpay.com", URL("https://link.meshpay.com/?token=abc").origin())
        assertEquals("http://10.0.2.2:3000", URL("http://10.0.2.2:3000/?token=abc").origin())
    }

    @Test
    fun `origin drops the default port, as location origin does`() {
        assertEquals("https://link.dev.meshpay.com", URL("https://link.dev.meshpay.com:443/x").origin())
        assertEquals("http://example.com", URL("http://example.com:80/").origin())
        assertEquals("https://link.meshpay.com:8443", URL("https://link.meshpay.com:8443/").origin())
        assertEquals("http://example.com:443", URL("http://example.com:443/").origin())
    }

    @Test
    fun `origin keeps Link URLs with unescaped characters in the query or hash`() {
        assertEquals("https://link.meshconnect.com", URL("https://link.meshconnect.com/#{\"a\":1}").origin())
        assertEquals("https://link.meshpay.com", URL("https://link.meshpay.com/?filter=a|b&x=`y`^").origin())
    }

    @Test
    fun `trusts https Link URLs on Mesh domains`() {
        listOf(
            "https://web.meshconnect.com/b2b-iframe/abc/broker-connect/catalog",
            "https://link.meshconnect.com",
            "https://sandbox-web.meshconnect.com/x?y=1#z",
            "https://meshconnect.com/",
            "https://link.meshpay.com/session?th=dark",
            "https://link.dev.meshpay.com:443/x",
            // Silent migration token shape: no '/' before the query.
            "https://link.meshpay.com?token=AbC-_.~123",
            "https://WEB.MESHCONNECT.COM/x",
            // Old Front domain.
            "https://web.getfront.com/b2b-iframe",
            "https://getfront.com/",
            "HTTPS://web.meshconnect.com/x",
            // Link carries unescaped JSON and symbols after the path.
            "https://link.meshconnect.com/#{\"a\":1}",
            "https://link.meshpay.com/?filter=a|b&x=`y`^",
            "https://link.meshconnect.com/?a=\\\"b\\\"",
            "https://link.meshconnect.com/?a=1#x@evil.example",
            // The shape createURL builds.
            "https://web.meshconnect.com/b2b-iframe/abc?lng=en&th=dark&platform=android",
        ).forEach { assertTrue(it, isTrustedLinkUrl(it)) }
    }

    @Test
    fun `rejects everything else`() {
        listOf(
            // Cleartext, another host, a lookalike and credentials.
            "http://web.meshconnect.com/",
            "https://accounts.google.com/",
            "https://a.meshconnect.com.attacker.example/",
            "https://web.meshconnect.com@attacker.example/",
            // A page off the Mesh domains.
            "https://attacker.example/",
            // Lookalikes and parser tricks.
            "https://evilmeshconnect.com/",
            "https://evilgetfront.com/",
            "https://web.getfront.com.attacker.example/",
            "https://meshconnect.com.evil/",
            "https://attacker.example/?u=https://web.meshconnect.com",
            "https://attacker.example#@web.meshconnect.com",
            "https://attacker.example\\@web.meshconnect.com",
            "https://web.meshconnect.com\\@attacker.example/",
            // Chromium reads '\' as '/', so it loads attacker.example; java.net.URL
            // reports the whole thing as a meshconnect.com subdomain.
            "https://attacker.example\\.meshconnect.com/",
            "https://web.meshconnect.com/a\\b",
            "https://user@web.meshconnect.com/",
            "https://user:pass@web.meshconnect.com/",
            "https://web.meshconnect.com:/",
            "https://web.meshconnect.com:0/",
            "https://web.meshconnect.com:65536/",
            "https://web.meshconnect.com:123456/",
            // Chromium strips tabs and newlines, which joins the host.
            "https://web.meshconnect.com\t.attacker.example/",
            "https://web.meshconnect.com\n.attacker.example/",
            "https://web.meshconnect.com/\r",
            "https://web.meshconnect.com" + Char(0x7F) + "/",
            "https://web.meshconnect.com" + Char(0xA0) + ".attacker.example/",
            "https://web.meshconnect" + Char(0xFF0E) + "com/",
            "https://web.meshconnect.com%2eattacker.example/",
            "https://web.meshconnect.com./",
            "https://web..meshconnect.com/",
            "https://.meshconnect.com/",
            "https:web.meshconnect.com/b2b-iframe",
            "https:/web.meshconnect.com/",
            "https:///web.meshconnect.com/",
            "https://\\web.meshconnect.com/",
            " https://web.meshconnect.com/",
            "https://web.meshconnect.com/ ",
            // Other schemes.
            "javascript://web.meshconnect.com/%0aalert(1)",
            "intent://web.meshconnect.com/#Intent;end",
            "ftp://localhost/",
            "https://localhost.attacker.example/",
            "not a URL",
            "",
        ).forEach { assertFalse(it, isTrustedLinkUrl(it)) }
    }

    @Test
    fun `rejects loopback and development hosts`() {
        listOf(
            "https://localhost:3000/b2b-iframe",
            "https://127.0.0.1:8443/",
            "https://10.0.2.2:3000/?token=abc",
            "https://[::1]:3000/",
            "https://myapp.localcan.dev/",
            "https://myapp.local/",
        ).forEach { assertFalse(it, isTrustedLinkUrl(it)) }
    }

    @Test
    fun `pageOrigin returns the origin of a trusted Link URL only`() {
        assertEquals("https://link.meshconnect.com", pageOrigin("https://link.meshconnect.com/x?token=abc"))
        assertEquals("https://link.dev.meshpay.com", pageOrigin("https://link.dev.meshpay.com:443/x"))
        assertNull(pageOrigin("https://accounts.google.com/o/oauth2/auth"))
        assertNull(pageOrigin("about:blank"))
        assertNull(pageOrigin(null))
    }
}
