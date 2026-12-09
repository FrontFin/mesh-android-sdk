package com.meshconnect.link.utils

import java.net.URL
import java.net.URLEncoder

internal fun createURL(
    source: String,
    queryMap: Map<String, String?>? = null,
): URL {
    val builder = StringBuilder(source)
    queryMap?.forEach { (key, value) ->
        if (key.isNotEmpty() && !value.isNullOrEmpty()) {
            builder.append(if (builder.toString().contains("?")) "&" else "?")
            // Encoded, so a value with `&`, `=` or `#` can't add or override parameters.
            builder.append("${key.urlEncoded()}=${value.urlEncoded()}")
        }
    }
    val url = URL(builder.toString())
    // Link must never load over cleartext, so reject any other scheme.
    check(isHttpsScheme(url.protocol)) { "Link URL must use https" }
    return url
}

// Encodes a query key or value as UTF-8 (`application/x-www-form-urlencoded`).
internal fun String.urlEncoded(): String = URLEncoder.encode(this, "UTF-8")
