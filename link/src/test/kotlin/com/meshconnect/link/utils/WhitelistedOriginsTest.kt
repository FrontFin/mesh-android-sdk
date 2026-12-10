package com.meshconnect.link.utils

import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WhitelistedOriginsTest {
    private fun allowed(url: String) = isUrlWhitelisted(Uri.parse(url))

    @Test
    fun `allowed https pages pass`() {
        val urls =
            listOf(
                "https://robinhood.com",
                "https://robinhood.com/login",
                "https://robinhood.com?next=/home",
                "https://robinhood.com:443/login",
                "HTTPS://ROBINHOOD.COM/login",
                "https://js.stripe.com/v3/",
                "https://www.recaptcha.net/recaptcha/api.js",
                "https://www.google.com/",
                "https://login.coinbase.com/",
                "https://web.meshpay.com",
                "https://Web.MeshConnect.Com",
                "https://www.okx.com",
            )
        urls.forEach { assertTrue("Expected allowed: $it", allowed(it)) }
    }

    @Test
    fun `user name or password before the host is rejected`() {
        val entries = whitelistedOrigins.filter { it.startsWith("https://") }
        assertTrue(entries.isNotEmpty())
        entries.forEach {
            assertFalse("Expected blocked: $it:x@evil.com/", allowed("$it:x@evil.com/"))
            assertFalse("Expected blocked: $it@evil.com/", allowed("$it@evil.com/"))
        }
    }

    @Test
    fun `non https pages are rejected`() {
        assertTrue(allowed("https://www.google.com/"))
        assertTrue(allowed("https://login.coinbase.com/"))
        val urls =
            listOf(
                "http://www.google.com/",
                "http://login.coinbase.com/",
                "http://robinhood.com/",
                "http://web.meshpay.com/",
                "wss://www.google.com/",
                "meshexample://x",
            )
        urls.forEach { assertFalse("Expected blocked: $it", allowed(it)) }
    }

    @Test
    fun `lookalike hosts are rejected`() {
        val urls =
            listOf(
                "https://robinhood.com.evil.com/phishing",
                "https://robinhood.comevil.com/",
                "https://evilmeshpay.com/",
                "https://meshpay.com.evil.com",
                "https://evil.com/?u=https://robinhood.com",
                "https://evil.com\\@robinhood.com/",
            )
        urls.forEach { assertFalse("Expected blocked: $it", allowed(it)) }
    }

    @Test
    fun `odd input is rejected`() {
        val urls =
            listOf(
                "https://",
                "https:///path",
                "https://www.google.com @evil.com/",
                "https://www.google.com/a b",
                "https://evil.com%2F.google.com/",
                "https://evil.com:.google.com/",
            )
        urls.forEach { assertFalse("Expected blocked: $it", allowed(it)) }
    }

    @Test
    fun `OKX Wallet host is excluded even though it matches the okx-com suffix`() {
        assertTrue(allowed("https://www.okx.com"))
        val urls =
            listOf(
                "https://web3.okx.com/download",
                "https://WEB3.okx.com/download",
                "https://Web3.Okx.Com/download",
            )
        urls.forEach { assertFalse("Expected blocked: $it", allowed(it)) }
    }

    @Test
    fun `main frame allows whitelisted https pages and blank pages`() {
        listOf(
            "https://link.meshconnect.com/?token=abc",
            "https://www.coinbase.com/oauth/authorize",
            "about:blank",
            "ABOUT:BLANK",
            "about:srcdoc",
        ).forEach { assertTrue("Expected allowed: $it", isAllowedMainFrameUrl(it, disableWhiteList = false)) }
    }

    @Test
    fun `main frame refuses other pages`() {
        listOf(
            "https://attacker.example/",
            "http://link.meshconnect.com/",
            "data:text/html,<p>x</p>",
            "blob:https://link.meshconnect.com/1",
            "javascript:alert(1)",
            "about:config",
            "https://robinhood.com@attacker.example/",
            "",
            null,
        ).forEach { assertFalse("Expected refused: $it", isAllowedMainFrameUrl(it, disableWhiteList = false)) }
    }

    @Test
    fun `main frame allows any https page only when the whitelist is disabled`() {
        assertTrue(isAllowedMainFrameUrl("https://attacker.example/", disableWhiteList = true))
        assertFalse(isAllowedMainFrameUrl("http://attacker.example/", disableWhiteList = true))
        assertFalse(isAllowedMainFrameUrl("data:text/html,x", disableWhiteList = true))
        assertFalse(isAllowedMainFrameUrl(null, disableWhiteList = true))
    }
}
