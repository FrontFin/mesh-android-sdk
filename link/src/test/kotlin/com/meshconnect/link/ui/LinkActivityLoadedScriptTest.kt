package com.meshconnect.link.ui

import android.net.Uri
import android.os.Looper
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.gson.Gson
import com.meshconnect.link.R
import com.meshconnect.link.entity.IntegrationAccessToken
import com.meshconnect.link.entity.LinkConfiguration
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import org.junit.After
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
 * The SDK globals, including the host's access tokens, are injected only while
 * the main frame is on the Link page, and the script re-checks the origin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkActivityLoadedScriptTest {
    private val token = IntegrationAccessToken("acc", "Main", "secret", "robinhood", "Robinhood")

    private val listener = slot<WebViewCompat.WebMessageListener>()

    @Before
    fun setUp() {
        // The WebMessageListener path, as on current WebViews. The listener delivers
        // `loaded` as if the Link page sent it, so these tests reach the pre-check in
        // onLinkLoaded (the old-WebView bridge would drop it earlier).
        mockkStatic(WebViewFeature::class, WebViewCompat::class)
        every { WebViewFeature.isFeatureSupported(any()) } returns true
        every { WebViewCompat.addWebMessageListener(any(), any(), any(), capture(listener)) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkStatic(WebViewFeature::class, WebViewCompat::class)
    }

    @Test
    fun `loaded on the Link page injects the guarded globals`() {
        val webView = launch("https://link.meshconnect.com/?token=abc")

        sendLoaded()

        val script = waitForScript(webView)
        assertTrue(script, script.startsWith("if(location.origin===\"https://link.meshconnect.com\"){"))
        assertTrue(script, script.contains("window.accessTokens="))
    }

    @Test
    fun `loaded after the main frame left the Link page injects nothing`() {
        val webView = launch("https://link.meshconnect.com/?token=abc")
        webView.loadUrl("https://accounts.google.com/o/oauth2/auth")

        sendLoaded()

        idleFor()
        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    @Test
    fun `the default port in the token does not break the origin`() {
        val webView = launch("https://link.dev.meshpay.com:443/?token=abc")

        sendLoaded()

        val script = waitForScript(webView)
        assertTrue(script, script.startsWith("if(location.origin===\"https://link.dev.meshpay.com\"){"))
    }

    @Test
    fun `the guard uses the origin of the token, not of the current page`() {
        val webView = launch("https://link.meshconnect.com/?token=abc")
        // Another Mesh origin passes the URL check but is not this session's Link page.
        webView.loadUrl("https://web.meshconnect.com/other")

        sendLoaded()

        idleFor()
        assertNull(shadowOf(webView).lastEvaluatedJavascript)
    }

    private fun launch(link: String): WebView {
        val config = LinkConfiguration(token = link, accessTokens = listOf(token))
        val intent = LinkActivity.getLinkIntent(RuntimeEnvironment.getApplication(), config)
        val activity = Robolectric.buildActivity(LinkActivity::class.java, intent).setup().get()
        return activity.findViewById(R.id.web_view)
    }

    private fun sendLoaded() {
        listener.captured.onPostMessage(
            mockk<WebView>(),
            WebMessageCompat(Gson().toJson(mapOf("type" to "loaded"))),
            Uri.parse("https://link.meshconnect.com"),
            true,
            mockk<JavaScriptReplyProxy>(),
        )
    }

    // The ViewModel parses on a background thread and posts to the main thread.
    private fun waitForScript(webView: WebView): String {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(webView).lastEvaluatedJavascript?.let { return it }
            Thread.sleep(WAIT_STEP_MS)
        }
        error("No script was evaluated")
    }

    private fun idleFor() {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(WAIT_STEP_MS)
        }
    }

    private companion object {
        const val WAIT_STEPS = 20
        const val WAIT_STEP_MS = 50L
    }
}
