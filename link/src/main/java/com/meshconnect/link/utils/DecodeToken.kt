package com.meshconnect.link.utils

internal fun decodeToken(token: String?): String {
    val trimmed = token?.trimUrl()
    return when {
        trimmed.isNullOrEmpty() -> error("Empty source")
        trimmed.startsWith("http") -> trimmed
        else -> decodeBase64(trimmed).trimUrl()
    }
}

// Strips leading and trailing C0 controls and spaces, as Chromium's URL parser
// does before loading, so a pasted token or a decoded URL ending in a newline
// still passes the Link URL check. Control characters inside stay rejected.
private fun String.trimUrl(): String = trim { it <= ' ' }
