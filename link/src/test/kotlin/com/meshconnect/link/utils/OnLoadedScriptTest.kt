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

    @Test
    fun `sets the globals only on the Link origin`() {
        buildOnLoadedScript("1", """[{"a":"b"}]""", origin) shouldBeEqualTo
            """$guard$globals;window.accessTokens="[{\"a\":\"b\"}]"}"""
    }

    @Test
    fun `the origin is encoded too`() {
        val script = buildOnLoadedScript("1", null, "https://a\"||1||\"")

        script shouldStartWith """if(location.origin==="https://a\"||1||\""){"""
    }

    @Test
    fun `sets the platform and version`() {
        build("3.4.12", null) shouldBeEqualTo
            """window.meshSdkPlatform="android";window.meshSdkVersion="3.4.12""""
    }

    @Test
    fun `sets the access tokens as a JSON string literal`() {
        build("1", """[{"a":"b"}]""") shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"b\"}]""""
    }

    @Test
    fun `leaves out access tokens that are not a JSON array of objects`() {
        listOf(
            "",
            "  ",
            "x';window.__marker=1;//",
            "'];alert(1);//",
            """{"a":"b"}""",
            """["a"]""",
            """[{"a":"b"}, 1]""",
            "[{",
        ).forEach { build("1", it) shouldBeEqualTo globals }
    }

    @Test
    fun `a quote in a token value cannot end the literal`() {
        val script = build("1", """[{"a":"x';window.__marker=1;//"}]""")

        script shouldNotContain "'"
        script shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"x${uu("0027")};window.__marker${uu("003d")}1;//\"}]""""
    }

    @Test
    fun `escapes backslashes, line terminators and script tags in token values`() {
        val value = "\\ \n ${Char(0x2028)} ${Char(0x2029)} </script>"
        val raw = Gson().toJson(listOf(mapOf("a" to value)))

        build("1", raw) shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"\\\\ \\n ${uu("2028")} ${uu("2029")} """ +
            """${uu("003c")}/script${uu("003e")}\"}]""""
    }

    @Test
    fun `the version is encoded too`() {
        build("1';alert(1);//", null) shouldNotContain "'"
    }

    @Test
    fun `keeps a token list built by the SDK and its values`() {
        val token = IntegrationAccessToken("id", "name", "to'k\"en\\", "robinhood", "Robin'hood")

        val script = build("1", Gson().toJson(listOf(token)))

        val literal = script.removePrefix("$globals;window.accessTokens=")
        val json = Gson().fromJson(literal, String::class.java)
        Gson().fromJson(json, Array<IntegrationAccessToken>::class.java).toList() shouldBeEqualTo listOf(token)
    }

    @Test
    fun `re-serializes lenient input as strict JSON`() {
        build("1", "[{a:'b'}]") shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"b\"}]""""
    }

    // Builds the script for [origin] and returns what runs inside the origin guard.
    private fun build(
        version: String,
        rawAccessTokens: String?,
    ): String {
        val script = buildOnLoadedScript(version, rawAccessTokens, origin)
        script shouldStartWith guard
        script shouldEndWith "}"
        return script.removePrefix(guard).removeSuffix("}")
    }

    // A JSON `\uXXXX` escape inside the JS string literal, so its backslash is
    // escaped once more. Built so this file holds no literal backslash-u.
    private fun uu(hex: String) = "\\\\" + "u" + hex
}
