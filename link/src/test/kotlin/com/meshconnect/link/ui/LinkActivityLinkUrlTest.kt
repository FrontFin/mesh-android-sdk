package com.meshconnect.link.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Base64
import android.webkit.WebView
import androidx.webkit.WebViewFeature
import com.meshconnect.link.R
import com.meshconnect.link.entity.LinkConfiguration
import io.mockk.every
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
 * LinkActivity refuses to load a Link URL that is not on a Mesh Link domain,
 * whoever built the Intent. The crafted Intents set the raw extra names
 * directly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkActivityLinkUrlTest {
    private val app = RuntimeEnvironment.getApplication()
    private val offDomainPage = "https://attacker.example/"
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
            craftedIntent(offDomainPage)
                .putExtra("disable_whitelist", true)
                .putExtra("access_tokens", "[]")

        assertRefused(launch(intent))
    }

    @Test
    fun `a token URL off the Mesh domains is refused`() {
        assertRefused(launch(craftedIntent("https://accounts.google.com/")))
    }

    @Test
    fun `a base64 token that decodes to another host is refused`() {
        val token = Base64.encodeToString(offDomainPage.toByteArray(), Base64.NO_WRAP)

        assertRefused(launch(craftedIntent(token)))
    }

    @Test
    fun `a URL that Chromium would load from another host is refused`() {
        // On the JVM java.net.URL already throws on the '\\', so the message may be
        // that error instead; Android's URL handler differs, hence the string check.
        assertRefused(launch(craftedIntent("https://attacker.example\\.meshconnect.com/")), message = null)
    }

    @Test
    fun `the SDK's own launcher still loads a Mesh Link URL`() {
        val config = LinkConfiguration(token = "https://link.meshconnect.com/?token=abc")

        val activity = launch(LinkActivity.getLinkIntent(app, config))

        assertFalse(activity.isFinishing)
        val loaded = shadowOf(activity.findViewById<WebView>(R.id.web_view)).lastLoadedUrl
        assertTrue(loaded, loaded.startsWith("https://link.meshconnect.com/?token=abc"))
    }

    @Test
    fun `loopback Link URLs are refused even in a debuggable host app`() {
        app.applicationInfo.flags = app.applicationInfo.flags or ApplicationInfo.FLAG_DEBUGGABLE

        assertRefused(launch(craftedIntent("https://10.0.2.2:3000/?token=abc")))
    }

    private fun craftedIntent(token: String) = Intent(app, LinkActivity::class.java).putExtra("token", token)

    private fun launch(intent: Intent): LinkActivity = Robolectric.buildActivity(LinkActivity::class.java, intent).setup().get()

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
}
