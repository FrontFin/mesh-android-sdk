package com.meshconnect.link.utils

import androidx.core.net.toUri
import java.net.URL

internal fun createURL(
    source: String,
    queryMap: Map<String, String?>? = null,
): URL {
    // Uri.Builder adds each parameter to the query, before any fragment, and
    // encodes it, so a value with `&`, `=` or `#` can't add or override parameters.
    val builder = source.toUri().buildUpon()
    queryMap?.forEach { (key, value) ->
        if (key.isNotEmpty() && !value.isNullOrEmpty()) {
            builder.appendQueryParameter(key, value)
        }
    }
    val url = URL(builder.build().toString())
    // Link must never load over cleartext, so reject any other scheme.
    check(isHttpsScheme(url.protocol)) { "Link URL must use https" }
    return url
}
