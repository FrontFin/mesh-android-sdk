package com.meshconnect.link.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.webkit.WebViewFeature
import com.meshconnect.link.R
import com.meshconnect.link.entity.LinkConfiguration
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * LinkActivity starts only from an Intent built by [LinkActivity.getLinkIntent]
 * in this process, and even then loads only a Link URL on a Mesh Link domain.
 * The crafted Intents set the raw extra names directly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkActivityLinkUrlTest {
    private val app = RuntimeEnvironment.getApplication()
    private val offDomainPage = "https://attacker.example/"
    private val linkUrl = "https://link.meshconnect.com/?token=abc"
    private var originalFlags = 0

    @Before
    fun setUp() {
        mockkStatic(WebViewFeature::class)
        every { WebViewFeature.isFeatureSupported(any()) } returns false
        originalFlags = app.applicationInfo.flags
        app.applicationInfo.flags = originalFlags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
    }

    @After
    fun tearDown() {
        app.applicationInfo.flags = originalFlags
        unmockkStatic(WebViewFeature::class)
    }

    @Test
    fun `a crafted Intent with raw extras is refused`() {
        val intent =
            Intent(app, LinkActivity::class.java)
                .putExtra("token", offDomainPage)
                .putExtra("disable_whitelist", true)
                .putExtra("access_tokens", "[]")

        assertRefused(launch(intent), SESSION_NOT_FOUND)
    }

    @Test
    fun `a crafted Intent with a Mesh token is refused too`() {
        val intent = Intent(app, LinkActivity::class.java).putExtra("token", linkUrl)

        assertRefused(launch(intent), SESSION_NOT_FOUND)
    }

    @Test
    fun `a forged session key is refused`() {
        val intent = Intent(app, LinkActivity::class.java).putExtra("link_session", "0".repeat(32))

        assertRefused(launch(intent), SESSION_NOT_FOUND)
    }

    @Test
    fun `a session key works only once`() {
        val intent = fromLauncher(linkUrl)
        assertFalse(launch(intent).isFinishing)

        assertRefused(launch(intent), SESSION_NOT_FOUND)
    }

    @Test
    fun `a token URL off the Mesh domains is refused`() {
        assertRefused(launch(fromLauncher("https://accounts.google.com/")))
    }

    @Test
    fun `disabling the whitelist does not allow another Link URL`() {
        assertRefused(launch(fromLauncher(offDomainPage, disableWhiteList = true)))
    }

    @Test
    fun `a base64 token that decodes to another host is refused`() {
        val token = Base64.encodeToString(offDomainPage.toByteArray(), Base64.NO_WRAP)

        assertRefused(launch(fromLauncher(token)))
    }

    @Test
    fun `a URL that Chromium would load from another host is refused`() {
        // On the JVM java.net.URL already throws on the '\\', so the message may be
        // that error instead; Android's URL handler differs, hence the string check.
        assertRefused(launch(fromLauncher("https://attacker.example\\.meshconnect.com/")), message = null)
    }

    @Test
    fun `loopback Link URLs are refused even in a debuggable host app`() {
        app.applicationInfo.flags = app.applicationInfo.flags or ApplicationInfo.FLAG_DEBUGGABLE

        assertRefused(launch(fromLauncher("https://10.0.2.2:3000/?token=abc")))
    }

    @Test
    fun `the SDK's own launcher still loads a Mesh Link URL`() {
        val webView = loadedWebView(fromLauncher(linkUrl))

        val loaded = shadowOf(webView).lastLoadedUrl
        assertTrue(loaded, loaded.startsWith(linkUrl))
    }

    @Test
    fun `a base64 Mesh token with a trailing newline still loads`() {
        val token = Base64.encodeToString("$linkUrl\n".toByteArray(), Base64.NO_WRAP)

        val webView = loadedWebView(fromLauncher(token))

        val loaded = shadowOf(webView).lastLoadedUrl
        assertTrue(loaded, loaded.startsWith(linkUrl))
    }

    @Test
    fun `unlisted pages leave the WebView unless the integrator disables the whitelist`() {
        val unlisted = "https://example.org/oauth"

        val defaultClient = shadowOf(loadedWebView(fromLauncher(linkUrl))).webViewClient
        val disabledClient = shadowOf(loadedWebView(fromLauncher(linkUrl, disableWhiteList = true))).webViewClient

        assertTrue(defaultClient.shouldOverrideUrlLoading(null, mainFrameRequest(unlisted)))
        assertFalse(disabledClient.shouldOverrideUrlLoading(null, mainFrameRequest(unlisted)))
    }

    private fun fromLauncher(
        token: String,
        disableWhiteList: Boolean = false,
    ): Intent = LinkActivity.getLinkIntent(app, LinkConfiguration(token = token, disableDomainWhiteList = disableWhiteList))

    private fun launch(intent: Intent): LinkActivity = Robolectric.buildActivity(LinkActivity::class.java, intent).setup().get()

    private fun loadedWebView(intent: Intent): WebView {
        val activity = launch(intent)
        assertFalse(activity.isFinishing)
        return activity.findViewById(R.id.web_view)
    }

    private fun mainFrameRequest(url: String): WebResourceRequest =
        mockk {
            every { this@mockk.url } returns Uri.parse(url)
            every { isForMainFrame } returns true
        }

    private fun assertRefused(
        activity: LinkActivity,
        message: String? = "Link URL is not on a Mesh Link domain",
    ) {
        assertTrue(activity.isFinishing)
        // setContentView never ran, so no WebView was created or loaded.
        assertNull(activity.findViewById<WebView>(R.id.web_view))
        val shadow = shadowOf(activity)
        assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
        val result = LinkActivity.getLinkResult(shadow.resultIntent)
        assertTrue(result is LinkExit)
        if (message != null) assertEquals(LinkExit(message), result)
    }

    private companion object {
        const val SESSION_NOT_FOUND = "Link session not found"
    }
}
