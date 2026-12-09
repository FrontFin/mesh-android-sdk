package com.meshconnect.link.utils

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParseException
import com.google.gson.JsonParser

private val gson = Gson()

/**
 * The script that sets Link's SDK globals once the page reports `loaded`.
 *
 * Every value is emitted as a JSON string literal by Gson, never between
 * handwritten quotes: Gson escapes `'`, `"`, `\`, control characters and
 * U+2028/U+2029, so no value can end the literal and run as code.
 *
 * @param rawAccessTokens the `access_tokens` Intent extra, as is. It is set
 * only when it is a JSON array of objects, re-serialized as strict JSON, and
 * left out otherwise: the host app may not have built the Intent itself.
 */
internal fun buildOnLoadedScript(
    version: String,
    rawAccessTokens: String?,
): String =
    StringBuilder()
        .append("window.meshSdkPlatform=${jsString("android")};")
        .append("window.meshSdkVersion=${jsString(version)}")
        .apply {
            sanitizeAccessTokens(rawAccessTokens)?.let { append(";window.accessTokens=${jsString(it)}") }
        }.toString()

private fun sanitizeAccessTokens(raw: String?): String? {
    try {
        val parsed = raw?.let(JsonParser::parseString)
        return if (parsed is JsonArray && parsed.all { it.isJsonObject }) gson.toJson(parsed) else null
    } catch (_: JsonParseException) {
        return null
    }
}

private fun jsString(value: String): String = gson.toJson(value)
