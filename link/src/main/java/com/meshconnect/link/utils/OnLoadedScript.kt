package com.meshconnect.link.utils

import com.google.gson.Gson
import com.meshconnect.link.entity.IntegrationAccessToken

private val gson = Gson()

/**
 * The script that sets Link's SDK globals once the page reports `loaded`.
 *
 * Every value is emitted as a JSON string literal by Gson, never between
 * handwritten quotes: Gson escapes `'`, `"`, `\`, control characters and
 * U+2028/U+2029, so no value can end the literal and run as code.
 *
 * The globals are set only when the page that runs the script is on
 * [linkOrigin]. `evaluateJavascript` runs in whatever document is current when
 * it executes, which can be a page Link navigated to after it sent `loaded`.
 * The check runs in that same document, in the same step as the assignments,
 * so no navigation can come between them.
 *
 * @param accessTokens the integrator's tokens from `LinkConfiguration`. Link
 * reads `window.accessTokens` as a JSON string, so they are serialized with
 * Gson and then encoded again as a string literal. Left out when empty.
 * @param linkOrigin the Link page's origin, as `location.origin` reports it.
 */
internal fun buildOnLoadedScript(
    version: String,
    accessTokens: List<IntegrationAccessToken>?,
    linkOrigin: String,
): String =
    StringBuilder()
        .append("if(location.origin===${jsString(linkOrigin)}){")
        .append("window.meshSdkPlatform=${jsString("android")};")
        .append("window.meshSdkVersion=${jsString(version)}")
        .apply {
            if (!accessTokens.isNullOrEmpty()) {
                append(";window.accessTokens=${jsString(gson.toJson(accessTokens))}")
            }
        }.append("}")
        .toString()

private fun jsString(value: String): String = gson.toJson(value)
