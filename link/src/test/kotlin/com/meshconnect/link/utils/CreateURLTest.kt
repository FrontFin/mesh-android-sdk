import com.meshconnect.link.utils.createURL
import com.meshconnect.link.utils.decodeToken
import com.meshconnect.link.utils.isHttpsScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URL
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreateURLTest {
    @Test
    fun `createURL should return base URL when queryMap is empty`() {
        val url = createURL("https://example.com", emptyMap())
        assertEquals(URL("https://example.com"), url)
    }

    @Test
    fun `createURL should return base URL with queryMap default param`() {
        val url = createURL("https://example.com")
        assertEquals(URL("https://example.com"), url)
    }

    @Test
    fun `createURL should add a single query param`() {
        val url = createURL("https://example.com", mapOf("key" to "value"))
        assertEquals(URL("https://example.com?key=value"), url)
    }

    @Test
    fun `createURL should encode query params so values cannot add parameters`() {
        val url = createURL("https://example.com/?token=abc", mapOf("fiatCur" to "USD&th=dark#", "th" to "light"))
        assertEquals(URL("https://example.com/?token=abc&fiatCur=USD%26th%3Ddark%23&th=light"), url)
    }

    @Test
    fun `createURL should insert params before the fragment`() {
        val url = createURL("https://example.com/b2b-iframe/abc#step=1", mapOf("lng" to "en", "th" to "dark"))
        assertEquals(URL("https://example.com/b2b-iframe/abc?lng=en&th=dark#step=1"), url)
    }

    @Test
    fun `createURL should add to an existing query before the fragment`() {
        val url = createURL("https://example.com/?token=abc#step=1", mapOf("lng" to "en"))
        assertEquals(URL("https://example.com/?token=abc&lng=en#step=1"), url)
    }

    @Test
    fun `createURL should keep unescaped characters Link puts in the query and fragment`() {
        val url = createURL("https://example.com/?filter=a|b&x=`y`^#{\"a\":1}", mapOf("lng" to "en"))
        assertEquals("https://example.com/?filter=a|b&x=`y`^&lng=en#{\"a\":1}", url.toString())
    }

    @Test
    fun `createURL should leave plain Link params unchanged`() {
        val params = mapOf("lng" to "fr-FR", "fiatCur" to "USD", "th" to "dark", "platform" to "android")
        val url = createURL("https://example.com", params)
        assertEquals(URL("https://example.com?lng=fr-FR&fiatCur=USD&th=dark&platform=android"), url)
    }

    @Test
    fun `createURL should append multiple query params`() {
        val url = createURL("https://example.com", mapOf("a" to "1", "b" to "2"))
        assertEquals(URL("https://example.com?a=1&b=2"), url)
    }

    @Test
    fun `createURL should ignore null or empty values`() {
        val url = createURL("https://example.com", mapOf("b" to null, "c" to "", "d" to "2"))
        assertEquals(URL("https://example.com?d=2"), url)
    }

    @Test
    fun `createURL should append query to existing query string`() {
        val url = createURL("https://example.com?existing=1", mapOf("a" to "2"))
        assertEquals(URL("https://example.com?existing=1&a=2"), url)
    }

    @Test
    fun `createURL should throw error on malformed url`() {
        val error = assertThrows(IllegalStateException::class.java) { createURL("Dx") }
        assertEquals("Link URL is malformed", error.message)
    }

    @Test
    fun `createURL should keep the token out of the error for a url with no scheme`() {
        val token = base64("link.meshconnect.com/b2b-iframe?token=secret123")
        val error = assertThrows(IllegalStateException::class.java) { createURL(decodeToken(token)) }
        assertEquals("Link URL is malformed", error.message)
        assertNull(error.cause)
    }

    @Test
    fun `createURL should reject a raw http url`() {
        assertThrows(IllegalStateException::class.java) {
            createURL("http://example.com", mapOf("lng" to "en"))
        }
    }

    @Test
    fun `createURL should reject an uppercase HTTP url`() {
        assertThrows(IllegalStateException::class.java) {
            createURL("HTTP://example.com")
        }
    }

    @Test
    fun `createURL should reject a non http scheme`() {
        assertThrows(IllegalStateException::class.java) {
            createURL("ftp://example.com")
        }
    }

    @Test
    fun `createURL should reject a base64 token that decodes to http`() {
        val token = base64("http://example.com/b2b-iframe")
        assertThrows(IllegalStateException::class.java) {
            createURL(decodeToken(token))
        }
    }

    @Test
    fun `createURL should accept a base64 token that decodes to https`() {
        val token = base64("https://example.com/b2b-iframe")
        assertEquals(URL("https://example.com/b2b-iframe"), createURL(decodeToken(token)))
    }

    @Test
    fun `isHttpsScheme should accept only https`() {
        assertEquals(true, isHttpsScheme("https"))
        assertEquals(true, isHttpsScheme("HTTPS"))
        assertEquals(false, isHttpsScheme("http"))
        assertEquals(false, isHttpsScheme(null))
    }

    private fun base64(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray())
}
