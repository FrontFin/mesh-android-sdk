package com.meshconnect.link.ui

import android.content.Context
import android.os.Process
import androidx.core.os.bundleOf
import com.meshconnect.link.entity.IntegrationAccessToken
import com.meshconnect.link.entity.LinkConfiguration
import com.meshconnect.link.entity.LinkTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LinkSessionProviderTest {
    private val app = RuntimeEnvironment.getApplication()
    private val config =
        LinkConfiguration(
            token = "https://link.meshconnect.com/?token=abc",
            accessTokens = listOf(IntegrationAccessToken("acc", "Main", "to'k\"en\\", "robinhood", "Robinhood")),
            disableDomainWhiteList = true,
            language = "fr-FR",
            displayFiatCurrency = "EUR",
            theme = LinkTheme.DARK,
        )

    @After
    fun tearDown() {
        ShadowBinder.reset()
    }

    @Test
    fun `put stores the whole configuration through the provider`() {
        val key = LinkSessionProvider.put(app, config)

        assertNotNull(key)
        assertEquals(config, LinkSession.take(key))
    }

    @Test
    fun `calls from another app are refused`() {
        val provider = Robolectric.setupContentProvider(LinkSessionProvider::class.java)
        ShadowBinder.setCallingUid(Process.myUid() + 1)

        assertNull(provider.call("put", null, bundleOf("config" to "{\"token\":\"x\"}")))
    }

    @Test
    fun `unknown methods and bad input are ignored`() {
        val provider = Robolectric.setupContentProvider(LinkSessionProvider::class.java)

        assertNull(provider.call("get", null, bundleOf("config" to "{\"token\":\"x\"}")))
        assertNull(provider.call("put", null, null))
        assertNull(provider.call("put", null, bundleOf("config" to "{not json")))
    }

    @Test
    fun `put falls back to this process when the provider can't be reached`() {
        val context =
            mockk<Context> {
                every { packageName } returns "com.example.other"
                every { contentResolver } throws SecurityException("no provider")
            }

        assertEquals(config, LinkSession.take(LinkSessionProvider.put(context, config)))
    }

    @Test
    fun `put falls back to this process when the provider is missing`() {
        val context =
            mockk<Context> {
                every { packageName } returns "com.example.other"
                every { contentResolver } returns app.contentResolver
            }

        assertEquals(config, LinkSession.take(LinkSessionProvider.put(context, config)))
    }
}
