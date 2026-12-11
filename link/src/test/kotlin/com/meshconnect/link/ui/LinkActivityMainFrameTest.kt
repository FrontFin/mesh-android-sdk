package com.meshconnect.link.ui

import android.net.Uri
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.meshconnect.link.R
import com.meshconnect.link.entity.LinkConfiguration
import com.meshconnect.link.entity.TransferFinishedErrorPayload
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * A document outside the allowed pages that reaches the main frame (for example
 * through a POST form, which skips shouldOverrideUrlLoading) ends Link.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkActivityMainFrameTest {
    private val linkUrl = "https://link.meshconnect.com/?token=abc"
    private val offDomainPage = "https://attacker.example/"
    private val listener = slot<WebViewCompat.WebMessageListener>()

    @Before
    fun setUp() {
        mockkStatic(WebViewFeature::class, WebViewCompat::class)
        every { WebViewFeature.isFeatureSupported(any()) } returns true
        every { WebViewCompat.addWebMessageListener(any(), any(), any(), capture(listener)) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkStatic(WebViewFeature::class, WebViewCompat::class)
    }

    @Test
    fun `an off-domain document in the main frame ends Link`() {
        val activity = launch()
        val webView = activity.webView()

        webView.client().onPageStarted(webView, offDomainPage, null)

        assertTrue(activity.isFinishing)
        assertFalse(webView.isVisible)
        assertEquals(LinkExit("Link left the allowed pages (host: attacker.example)"), activity.result())
    }

    @Test
    fun `the history check catches it too`() {
        val activity = launch()
        val webView = activity.webView()

        webView.client().doUpdateVisitedHistory(webView, offDomainPage, false)

        assertTrue(activity.isFinishing)
    }

    @Test
    fun `cleartext and data documents end Link`() {
        mapOf(
            "http://link.meshconnect.com/" to "host: link.meshconnect.com",
            "data:text/html,x" to "scheme: data",
            "about:blank" to "scheme: about",
        ).forEach { (page, reported) ->
            val activity = launch()
            val webView = activity.webView()

            webView.client().onPageStarted(webView, page, null)

            assertTrue(page, waitUntil { activity.isFinishing })
            assertEquals(LinkExit("Link left the allowed pages ($reported)"), activity.result())
        }
    }

    @Test
    fun `a Link result still being handled is returned, not lost`() {
        val activity = launch()
        val webView = activity.webView()
        // The message is accepted but still parsing off the main thread: the main
        // looper has not run since, so the payload is not stored yet.
        sendFromLink(TRANSFER_ERROR)

        webView.client().onPageStarted(webView, offDomainPage, null)

        assertFalse(webView.isVisible)
        assertTrue(waitUntil { activity.isFinishing })
        assertEquals(LinkSuccess(listOf(TransferFinishedErrorPayload("declined"))), activity.result())
    }

    @Test
    fun `Link results sent before are still returned`() {
        val controller = Robolectric.buildActivity(LinkActivity::class.java, intent()).setup()
        val activity = controller.get()
        val webView = activity.webView()
        val viewModel = ViewModelProvider(activity, LinkViewModel.Factory())[LinkViewModel::class.java]
        sendFromLink(TRANSFER_ERROR)
        assertTrue(waitUntil { viewModel.payloads.isNotEmpty() })

        webView.client().onPageStarted(webView, offDomainPage, null)

        assertEquals(LinkSuccess(listOf(TransferFinishedErrorPayload("declined"))), activity.result())
    }

    @Test
    fun `the Link page and whitelisted pages stay`() {
        listOf(linkUrl, "https://www.coinbase.com/oauth/authorize").forEach { page ->
            val activity = launch()
            val webView = activity.webView()

            webView.client().onPageStarted(webView, page, null)
            webView.client().doUpdateVisitedHistory(webView, page, false)

            assertFalse(page, activity.isFinishing)
            assertTrue(page, webView.isVisible)
        }
    }

    @Test
    fun `with the whitelist disabled any https page stays`() {
        val activity = launch(disableWhiteList = true)
        val webView = activity.webView()

        webView.client().onPageStarted(webView, offDomainPage, null)

        assertFalse(activity.isFinishing)
    }

    private fun intent(disableWhiteList: Boolean = false) =
        LinkActivity.getLinkIntent(
            RuntimeEnvironment.getApplication(),
            LinkConfiguration(token = linkUrl, disableDomainWhiteList = disableWhiteList),
        )

    private fun launch(disableWhiteList: Boolean = false): LinkActivity =
        Robolectric.buildActivity(LinkActivity::class.java, intent(disableWhiteList)).setup().get()

    private fun LinkActivity.webView(): WebView = findViewById(R.id.web_view)

    private fun WebView.client(): WebViewClient = shadowOf(this).webViewClient

    private fun LinkActivity.result(): LinkResult = LinkActivity.getLinkResult(shadowOf(this).resultIntent)

    private fun sendFromLink(json: String) {
        listener.captured.onPostMessage(
            mockk<WebView>(),
            WebMessageCompat(json),
            Uri.parse("https://link.meshconnect.com"),
            true,
            mockk<JavaScriptReplyProxy>(),
        )
    }

    // The ViewModel parses on a background thread and posts to the main thread.
    private fun waitUntil(check: () -> Boolean): Boolean {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return true
            Thread.sleep(WAIT_STEP_MS)
        }
        return false
    }

    private companion object {
        const val WAIT_STEPS = 20
        const val WAIT_STEP_MS = 50L
        const val TRANSFER_ERROR =
            "{\"type\":\"transferFinished\",\"payload\":{\"status\":\"error\",\"errorMessage\":\"declined\"}}"
    }
}
