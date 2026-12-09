package com.meshconnect.link.utils

import com.google.gson.Gson
import com.meshconnect.link.entity.IntegrationAccessToken
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldNotContain
import org.junit.Test

class OnLoadedScriptTest {
    private val globals = """window.meshSdkPlatform="android";window.meshSdkVersion="1""""

    @Test
    fun `sets the platform and version`() {
        buildOnLoadedScript("3.4.12", null) shouldBeEqualTo
            """window.meshSdkPlatform="android";window.meshSdkVersion="3.4.12""""
    }

    @Test
    fun `sets the access tokens as a JSON string literal`() {
        buildOnLoadedScript("1", """[{"a":"b"}]""") shouldBeEqualTo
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
        ).forEach { buildOnLoadedScript("1", it) shouldBeEqualTo globals }
    }

    @Test
    fun `a quote in a token value cannot end the literal`() {
        val script = buildOnLoadedScript("1", """[{"a":"x';window.__marker=1;//"}]""")

        script shouldNotContain "'"
        script shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"x${uu("0027")};window.__marker${uu("003d")}1;//\"}]""""
    }

    @Test
    fun `escapes backslashes, line terminators and script tags in token values`() {
        val value = "\\ \n ${Char(0x2028)} ${Char(0x2029)} </script>"
        val raw = Gson().toJson(listOf(mapOf("a" to value)))

        buildOnLoadedScript("1", raw) shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"\\\\ \\n ${uu("2028")} ${uu("2029")} """ +
            """${uu("003c")}/script${uu("003e")}\"}]""""
    }

    @Test
    fun `the version is encoded too`() {
        buildOnLoadedScript("1';alert(1);//", null) shouldNotContain "'"
    }

    @Test
    fun `keeps a token list built by the SDK and its values`() {
        val token = IntegrationAccessToken("id", "name", "to'k\"en\\", "robinhood", "Robin'hood")

        val script = buildOnLoadedScript("1", Gson().toJson(listOf(token)))

        val literal = script.removePrefix("$globals;window.accessTokens=")
        val json = Gson().fromJson(literal, String::class.java)
        Gson().fromJson(json, Array<IntegrationAccessToken>::class.java).toList() shouldBeEqualTo listOf(token)
    }

    @Test
    fun `re-serializes lenient input as strict JSON`() {
        buildOnLoadedScript("1", "[{a:'b'}]") shouldBeEqualTo
            """$globals;window.accessTokens="[{\"a\":\"b\"}]""""
    }

    // A JSON `\uXXXX` escape inside the JS string literal, so its backslash is
    // escaped once more. Built so this file holds no literal backslash-u.
    private fun uu(hex: String) = "\\\\" + "u" + hex
}
