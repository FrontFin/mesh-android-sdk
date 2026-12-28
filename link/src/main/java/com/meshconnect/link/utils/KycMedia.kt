package com.meshconnect.link.utils

import android.webkit.PermissionRequest
import java.net.URL

/**
 * WebView media resources to grant for a page's permission request: only the
 * camera (video capture), and only when [requestOrigin] is the Link origin from
 * the token. Everything else (microphone, protected media, MIDI, other origins)
 * gets an empty array, which means deny.
 */
internal fun cameraResourcesToGrant(
    requestOrigin: String?,
    linkOrigin: String?,
    resources: Array<String>?,
): Array<String> {
    val origin = requestOrigin?.let { runCatching { URL(it).origin() }.getOrNull() }
    if (linkOrigin == null || origin != linkOrigin) return emptyArray()
    return resources.orEmpty().filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }.toTypedArray()
}

/** True when an `<input type="file" accept=...>` accepts images (an empty accept list accepts anything). */
internal fun acceptsImages(acceptTypes: Array<String>?): Boolean {
    val types = acceptTypes.orEmpty().flatMap { it.split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    return types.isEmpty() || types.any { it == "*/*" || it.startsWith("image/") || it in IMAGE_EXTENSIONS }
}

private val IMAGE_EXTENSIONS = setOf(".jpg", ".jpeg", ".png", ".heic", ".heif", ".webp")
