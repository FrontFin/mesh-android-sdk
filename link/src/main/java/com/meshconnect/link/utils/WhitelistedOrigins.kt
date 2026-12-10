package com.meshconnect.link.utils

import android.net.Uri
import java.util.Locale

internal val whitelistedOrigins =
    listOf(
        ".meshconnect.com",
        ".meshpay.com",
        ".walletconnect.com",
        ".walletconnect.org",
        ".walletlink.org",
        ".coinbase.com",
        ".okx.com",
        ".gemini.com",
        ".hcaptcha.com",
        ".robinhood.com",
        ".google.com",
        "https://robinhood.com",
        "https://m.stripe.network",
        "https://js.stripe.com",
        "https://app.usercentrics.eu",
        "https://api.cb-device-intelligence.com",
        "https://contentmx.okcoin.com",
        "https://www.recaptcha.net",
    )

// Hosts that match a whitelisted origin above by suffix but belong to a
// different product, so they get opened externally instead (expected).
// web3.okx.com is OKX Wallet, not OKX Exchange (why ".okx.com" is whitelisted).
internal val whitelistedOriginExceptions =
    listOf(
        "web3.okx.com",
    )

// Decides only from the parsed Uri, the same object the WebView loads.
// Only https pages pass. Port is ignored. A user name or password before the
// host is rejected, so "https://robinhood.com@evil.com" cannot pass.
// Entries that start with "." match any host that ends with them.
// Entries that start with "https://" match that exact host only.
internal fun isUrlWhitelisted(uri: Uri): Boolean {
    val host = safeHttpsHost(uri) ?: return false
    return host !in whitelistedOriginExceptions &&
        whitelistedOrigins.any {
            if (it.startsWith(".")) host.endsWith(it) else host == it.removePrefix("https://")
        }
}

// Returns the lowercase host, or null when the Uri is not a plain https Uri.
// '%' in the authority or ':' in the host means Android and Chromium may read
// a different host from the same URL, so those are rejected too.
private fun safeHttpsHost(uri: Uri): String? {
    val authority = uri.encodedAuthority
    val isPlainHttps =
        isHttpsScheme(uri.scheme) &&
            authority != null &&
            authority.none { it in "@\\%" } &&
            uri.toString().none { it.isWhitespace() || it.isISOControl() }
    val host = uri.host?.lowercase(Locale.ROOT)
    return if (isPlainHttps && !host.isNullOrEmpty() && ':' !in host) host else null
}

private val ALLOWED_ABOUT_PAGES = setOf("about:blank", "about:srcdoc")

/**
 * True when [url] may stay in the main frame of the Link WebView: the same rule
 * as navigation (a whitelisted https page, or any https page when the integrator
 * disabled the whitelist), plus `about:blank` and `about:srcdoc`. It is checked
 * when each main-frame document starts, because `shouldOverrideUrlLoading` is
 * not called for every navigation, POST form submissions among them.
 */
internal fun isAllowedMainFrameUrl(
    url: String?,
    disableWhiteList: Boolean,
): Boolean {
    val uri = url?.let(Uri::parse)
    return when {
        uri == null -> false
        url.lowercase(Locale.ROOT) in ALLOWED_ABOUT_PAGES -> true
        disableWhiteList -> isHttpsScheme(uri.scheme)
        else -> isUrlWhitelisted(uri)
    }
}
