package com.meshconnect.link.ui

import com.meshconnect.link.entity.LinkConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkSessionTest {
    @Test
    fun `take returns the stored configuration once`() {
        val config = LinkConfiguration(token = "https://link.meshconnect.com/?token=abc")
        val key = LinkSession.put(config)

        assertSame(config, LinkSession.take(key))
        assertNull(LinkSession.take(key))
    }

    @Test
    fun `keys are random 128-bit hex strings`() {
        val config = LinkConfiguration(token = "t")
        val first = LinkSession.put(config)
        val second = LinkSession.put(config)

        assertEquals(32, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertNotEquals(first, second)
        LinkSession.take(first)
        LinkSession.take(second)
    }

    @Test
    fun `unknown and missing keys return nothing`() {
        assertNull(LinkSession.take("0".repeat(32)))
        assertNull(LinkSession.take(""))
        assertNull(LinkSession.take(null))
    }
}
