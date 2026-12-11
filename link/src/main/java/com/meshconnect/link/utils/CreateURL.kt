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
    // The URL carries the Link token, so keep it out of the message, and drop the
    // cause, whose message would repeat it (e.g. "no protocol: <url>").
    val url = runCatching { URL(builder.build().toString()) }.getOrElse { error("Link URL is malformed") }
    // Link must never load over cleartext, so reject any other scheme.
    check(isHttpsScheme(url.protocol)) { "Link URL must use https" }
    return url
}
