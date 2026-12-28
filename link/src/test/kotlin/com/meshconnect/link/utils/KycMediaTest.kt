package com.meshconnect.link.utils

import android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE
import android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
import android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KycMediaTest {
    private val link = "https://link.meshconnect.com"

    @Test
    fun `grants only the camera to the Link origin`() {
        val granted =
            cameraResourcesToGrant(
                "https://link.meshconnect.com/",
                link,
                arrayOf(RESOURCE_VIDEO_CAPTURE, RESOURCE_AUDIO_CAPTURE, RESOURCE_PROTECTED_MEDIA_ID),
            )
        assertArrayEquals(arrayOf(RESOURCE_VIDEO_CAPTURE), granted)
    }

    @Test
    fun `denies other origins`() {
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant("https://evil.example", link, arrayOf(RESOURCE_VIDEO_CAPTURE)))
        assertArrayEquals(
            emptyArray<String>(),
            cameraResourcesToGrant("https://link.meshconnect.com.evil.example", link, arrayOf(RESOURCE_VIDEO_CAPTURE)),
        )
        assertArrayEquals(
            emptyArray<String>(),
            cameraResourcesToGrant("http://link.meshconnect.com", link, arrayOf(RESOURCE_VIDEO_CAPTURE)),
        )
    }

    @Test
    fun `denies when the Link origin is unknown or the request is malformed`() {
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant(link, null, arrayOf(RESOURCE_VIDEO_CAPTURE)))
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant(null, link, arrayOf(RESOURCE_VIDEO_CAPTURE)))
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant("not a url", link, arrayOf(RESOURCE_VIDEO_CAPTURE)))
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant(link, link, null))
    }

    @Test
    fun `denies microphone alone`() {
        assertArrayEquals(emptyArray<String>(), cameraResourcesToGrant(link, link, arrayOf(RESOURCE_AUDIO_CAPTURE)))
    }

    @Test
    fun `detects image accept types`() {
        assertTrue(acceptsImages(arrayOf("image/*")))
        assertTrue(acceptsImages(arrayOf("image/jpeg,image/png")))
        assertTrue(acceptsImages(arrayOf(".jpg, .pdf")))
        assertTrue(acceptsImages(arrayOf("")))
        assertTrue(acceptsImages(null))
        assertFalse(acceptsImages(arrayOf("application/pdf")))
    }
}
