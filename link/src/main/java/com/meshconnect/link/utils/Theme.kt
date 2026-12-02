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
    /** Set when a legacy link leaves the theme to the device; see [resolveLinkAppearance]. */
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
 * First one set wins:
 * 1. `th=light` or `th=dark` (the app's choice, or the one the token came with)
 * 2. the theme in the session token, for a link that has one
 * 3. `th=system` means the device on any link
 * 4. `link_style.th` (legacy links only), `system` meaning the device
 * 5. the device for a link with a session token, otherwise the default (dark, like link-v2)
 *
 * [LinkAppearance.themeToWrite] is set for a legacy link whose theme comes from the device. The
 * WebView can read the device differently from the app (a host app with a dark-only theme), so the
 * caller writes this resolved theme into the URL and Link follows the same reading as the bars.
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
        themeToWrite = theme.takeIf { choice == DEVICE && sessionToken == null },
    )
}

/** `light`, `dark` or [DEVICE], in the order described at [resolveLinkAppearance]. */
private fun resolveChoice(
    urlTheme: String?,
    sessionToken: JSONObject?,
    linkStyle: JSONObject?,
): String =
    toFixedTheme(urlTheme)
        ?: toSessionTheme(sessionToken?.opt("th"))
        ?: DEVICE.takeIf { urlTheme == THEME_SYSTEM }
        ?: toFixedTheme(linkStyle?.opt("th"))
        ?: DEVICE.takeIf { linkStyle?.opt("th") == THEME_SYSTEM }
        ?: if (sessionToken != null) DEVICE else THEME_DEFAULT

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
