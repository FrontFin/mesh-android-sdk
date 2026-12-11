package com.meshconnect.link.utils

import com.google.gson.Gson
import com.meshconnect.link.entity.IntegrationAccessToken
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldEndWith
import org.amshove.kluent.shouldNotContain
import org.amshove.kluent.shouldStartWith
import org.junit.Test

class OnLoadedScriptTest {
    private val globals = """window.meshSdkPlatform="android";window.meshSdkVersion="1""""
    private val origin = "https://link.meshconnect.com"
    private val guard = """if(location.origin==="https://link.meshconnect.com"){"""
    private val token = IntegrationAccessToken("acc", "Main", "tok", "robinhood", "Robinhood")
    private val tokenJson =
        """[{\"accountId\":\"acc\",\"accountName\":\"Main\",\"accessToken\":\"tok\",""" +
            """\"brokerType\":\"robinhood\",\"brokerName\":\"Robinhood\"}]"""

    @Test
    fun `sets the globals only on the Link origin`() {
        buildOnLoadedScript("1", listOf(token), origin) shouldBeEqualTo
            """$guard$globals;window.accessTokens="$tokenJson"}"""
    }

    @Test
    fun `sets the platform and version`() {
        build("3.4.12", null) shouldBeEqualTo
            """window.meshSdkPlatform="android";window.meshSdkVersion="3.4.12""""
    }

    @Test
    fun `leaves out an empty token list`() {
        build("1", emptyList()) shouldBeEqualTo globals
    }

    @Test
    fun `a quote in a token value cannot end the literal`() {
        val script = build("1", listOf(token(accessToken = "x';window.__marker=1;//")))

        script shouldNotContain "'"
        script shouldNotContain "window.__marker=1"
        roundTrip(script) shouldBeEqualTo listOf(token(accessToken = "x';window.__marker=1;//"))
    }

    @Test
    fun `escapes backslashes, line terminators and script tags in token values`() {
        val value = "\" \\ \n ${Char(0x2028)} ${Char(0x2029)} </script>"
        val tokens = listOf(token(accessToken = value, brokerName = value))

        val script = build("1", tokens)

        listOf("\n", Char(0x2028).toString(), Char(0x2029).toString(), "</script>").forEach {
            script shouldNotContain it
        }
        roundTrip(script) shouldBeEqualTo tokens
    }

    @Test
    fun `keeps every token and its values`() {
        val tokens =
            listOf(
                token(accessToken = "to'k\"en\\"),
                IntegrationAccessToken("acc-2", "Second", "tok-2", "coinbase", "Coin'base"),
            )

        roundTrip(build("1", tokens)) shouldBeEqualTo tokens
    }

    @Test
    fun `the version is encoded too`() {
        build("1';alert(1);//", null) shouldNotContain "'"
    }

    @Test
    fun `the origin is encoded too`() {
        val script = buildOnLoadedScript("1", null, "https://a\"||1||\"")

        script shouldStartWith """if(location.origin==="https://a\"||1||\""){"""
    }

    private fun token(
        accessToken: String = "tok",
        brokerName: String = "Robinhood",
    ) = IntegrationAccessToken("acc", "Main", accessToken, "robinhood", brokerName)

    // Builds the script for [origin] and returns what runs inside the origin guard.
    private fun build(
        version: String,
        accessTokens: List<IntegrationAccessToken>?,
    ): String {
        val script = buildOnLoadedScript(version, accessTokens, origin)
        script shouldStartWith guard
        script shouldEndWith "}"
        return script.removePrefix(guard).removeSuffix("}")
    }

    // Decodes window.accessTokens the way the page does: the JS string literal,
    // then JSON.parse of its value.
    private fun roundTrip(body: String): List<IntegrationAccessToken> {
        val literal = body.substringAfter(";window.accessTokens=")
        val json = Gson().fromJson(literal, String::class.java)
        return Gson().fromJson(json, Array<IntegrationAccessToken>::class.java).toList()
    }
}
