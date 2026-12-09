package com.meshconnect.link.utils

import java.net.URL

// `scheme://host[:port]`, the format WebView origin rules and `location.origin`
// use: lower case, and no port when it is the scheme's default.
internal fun URL.origin(): String {
    val origin = "${protocol.lowercase()}://${host.lowercase()}"
    return if (port == -1 || port == defaultPort) origin else "$origin:$port"
}

internal fun isHttpsScheme(scheme: String?): Boolean = scheme.equals("https", ignoreCase = true)

/**
 * Origin of [url] when it is a trusted Link URL (see [isTrustedLinkUrl]), or
 * `null`. Used to tell whether the WebView's current page is still the Link page.
 */
internal fun pageOrigin(url: String?): String? =
    url
        ?.takeIf(::isTrustedLinkUrl)
        ?.let { runCatching { URL(it).origin() }.getOrNull() }

/**
 * Domains that serve Link. The Link URL must be on one of them or a subdomain.
 */
private val TRUSTED_LINK_DOMAINS = listOf("meshconnect.com", "meshpay.com", "getfront.com")

private const val HTTPS_PREFIX = "https://"
private const val MAX_PORT = 65535

// A bare host (dot-separated labels, no trailing dot) and an optional port.
private val AUTHORITY = Regex("^([a-z0-9-]+(?:\\.[a-z0-9-]+)*)(?::(\\d{1,5}))?$", RegexOption.IGNORE_CASE)

/**
 * True when [url], the Link URL built from the link token, may be loaded in the
 * Link WebView. That WebView gets the injected access tokens and the JS bridge,
 * so only https on a Mesh Link domain (or a subdomain of one) is accepted, even
 * when the integrator disables the domain whitelist. There is no exception for
 * loopback or development hosts: on a phone, loopback is the device itself,
 * where any other app could listen, and debug builds of host apps do reach
 * real users.
 *
 * The scheme and host are read from the raw string with rules that the WebView
 * (Chromium) and `java.net.URL` agree on, instead of trusting either parser:
 * no control characters (Chromium drops tabs and newlines, which can join a
 * host), no `\` before the query (Chromium reads it as `/`, `java.net.URL` as
 * part of the host), and a bare host with no credentials or escapes. The query
 * and fragment are not checked: Link URLs carry unescaped JSON there.
 */
internal fun isTrustedLinkUrl(url: String): Boolean {
    val pathAndBefore = url.substringBefore('?').substringBefore('#')
    val authority =
        url.takeIf { it.startsWith(HTTPS_PREFIX, ignoreCase = true) }
            ?.substring(HTTPS_PREFIX.length)
            ?.takeWhile { it !in "/\\?#" }
    val match = authority?.let(AUTHORITY::matchEntire)
    val host = match?.groupValues?.get(1)?.lowercase()
    val port = match?.groupValues?.get(2).orEmpty()
    return host != null &&
        TRUSTED_LINK_DOMAINS.any { host == it || host.endsWith(".$it") } &&
        url.none(Char::isISOControl) &&
        url.trim() == url &&
        '\\' !in pathAndBefore &&
        (port.isEmpty() || port.toInt() in 1..MAX_PORT)
}
