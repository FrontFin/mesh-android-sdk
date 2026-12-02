package com.meshconnect.link.utils

import android.app.Activity
import android.content.res.Configuration
import androidx.annotation.ColorInt
import com.meshconnect.link.entity.LinkTheme
import org.json.JSONObject

internal const val THEME_DARK = "dark"
internal const val THEME_LIGHT = "light"
internal const val THEME_SYSTEM = "system"

// What link-v2 shows when nothing sets a theme.
private const val THEME_DEFAULT = THEME_DARK

private const val BASE64_BLOCK = 4

// One bar color per theme, the same for every Link version.
private const val BAR_DARK = 0xFF1C1C1C.toInt()
private const val BAR_LIGHT = 0xFFF9F9F9.toInt()

// Marks a choice that is left to the device.
private const val DEVICE = "device"

/** The theme Link opens in. */
internal data class LinkAppearance(
    val isDarkTheme: Boolean,
    /** Set when the device decides the theme; see [resolveLinkAppearance]. */
    val themeToWrite: String?,
)

internal fun getThemeName(theme: LinkTheme?): String? =
    when (theme) {
        LinkTheme.DARK -> THEME_DARK
        LinkTheme.LIGHT -> THEME_LIGHT
        LinkTheme.SYSTEM -> THEME_SYSTEM
        else -> null
    }

/** The status bar, navigation bar and background color for Link's theme. */
@ColorInt
internal fun systemBarColor(isDarkTheme: Boolean): Int = if (isDarkTheme) BAR_DARK else BAR_LIGHT

/**
 * The theme Link opens in, read from the URL the way the page reads it, so the bars are dark when
 * Link is dark and light when Link is light. [appTheme] is the app's theme, which replaces the `th`
 * in the URL.
 *
 * Link with a session token, first one set wins:
 * 1. `th=light` or `th=dark` (the app's choice, or the one the token came with)
 * 2. the theme in the session token
 * 3. the device
 *
 * Link without a session token, like link-v2's page: the first non-empty of `th` and
 * `link_style.th` is the only one read. `dark` is dark, `system` is the device and any other
 * value is light. With neither set, the default is dark.
 *
 * [LinkAppearance.themeToWrite] is set whenever the theme comes from the device. The WebView can read
 * the device differently from the app (a host app that targets an older SDK), so the caller writes
 * this resolved theme into the URL and Link follows the same reading as the bars.
 */
internal fun resolveLinkAppearance(
    query: QueryString,
    appTheme: String?,
    isSystemThemeDark: Boolean,
): LinkAppearance {
    val sessionToken = readSessionToken(query)
    val linkStyle = if (sessionToken == null) decodeJsonParam(query.first("link_style")) else null
    val choice = resolveChoice(appTheme ?: query.first("th"), sessionToken, linkStyle)
    val theme = if (choice == DEVICE) (if (isSystemThemeDark) THEME_DARK else THEME_LIGHT) else choice
    return LinkAppearance(
        isDarkTheme = theme == THEME_DARK,
        themeToWrite = theme.takeIf { choice == DEVICE },
    )
}

/** `light`, `dark` or [DEVICE], in the order described at [resolveLinkAppearance]. */
private fun resolveChoice(
    urlTheme: String?,
    sessionToken: JSONObject?,
    linkStyle: JSONObject?,
): String =
    if (sessionToken != null) {
        toFixedTheme(urlTheme) ?: toSessionTheme(sessionToken.opt("th")) ?: DEVICE
    } else {
        // Like link-v2's `th || link_style.th`: an empty `th` falls back, and any JS-truthy
        // link_style value counts, so a non-string like 1 reads as light.
        val explicit: Any? = urlTheme.takeUnless { it.isNullOrEmpty() } ?: truthy(linkStyle?.opt("th"))
        when {
            explicit == null -> THEME_DEFAULT
            explicit == THEME_DARK -> THEME_DARK
            explicit == THEME_SYSTEM -> DEVICE
            else -> THEME_LIGHT
        }
    }

/** [value] when JavaScript would read it as true, null otherwise (missing, null, "", 0, false). */
private fun truthy(value: Any?): Any? =
    when (value) {
        null, JSONObject.NULL, "", false -> null
        is Number -> value.takeUnless { it.toDouble() == 0.0 }
        else -> value
    }

/** `light` and `dark` as they are, null for anything else (`system` included). */
private fun toFixedTheme(value: Any?): String? = (value as? String)?.takeIf { it == THEME_LIGHT || it == THEME_DARK }

/** The theme a session token names; null for "match the device" or anything unknown. */
private fun toSessionTheme(value: Any?): String? =
    when (value) {
        "LINK_THEME_DARK" -> THEME_DARK
        "LINK_THEME_LIGHT" -> THEME_LIGHT
        else -> null
    }

/**
 * The session token's content (`token` param), checked the way Link checks it: a numeric `v` and
 * a non-empty string `c`. Null for a legacy link, which has no such token. The token is not
 * signed, so nothing in it is trusted.
 */
private fun readSessionToken(query: QueryString): JSONObject? {
    val token = decodeJsonParam(query.first("token")) ?: return null
    val client = token.opt("c")
    return token.takeIf { it.opt("v") is Number && client is String && client.isNotEmpty() }
}

// A param holding base64 JSON (`token`, `link_style`). URL decoding turns its '+' into a space, so
// that's restored; the URL-safe alphabet and stripped padding are accepted too.
private fun decodeJsonParam(value: String?): JSONObject? {
    if (value.isNullOrEmpty()) return null
    return try {
        val base64 = value.replace(' ', '+').replace('-', '+').replace('_', '/')
        JSONObject(decodeBase64(base64 + "=".repeat((BASE64_BLOCK - base64.length % BASE64_BLOCK) % BASE64_BLOCK)))
    } catch (expected: Exception) {
        null
    }
}

internal fun Activity.isSystemThemeDark(): Boolean {
    val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return mask == Configuration.UI_MODE_NIGHT_YES
}
