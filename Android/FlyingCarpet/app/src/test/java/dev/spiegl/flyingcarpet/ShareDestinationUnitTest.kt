package dev.spiegl.flyingcarpet

import org.junit.Assert.*
import org.junit.Test

class ShareDestinationUnitTest {
    @Test
    fun survivesTheRoundTrip() {
        for (hotspot in listOf(true, false)) {
            val d = ShareDestination("ab:12", hotspot)
            assertEquals(d, ShareDestination.parse(d.encode()))
        }
    }

    @Test
    fun refusesWhatItDidNotHandOut() {
        for (s in listOf(null, "", "abc", "v1:network:", "v2:network:ab", "v1:other:ab")) {
            assertNull(ShareDestination.parse(s))
        }
    }

    @Test
    fun onlyForeignContentIsSentUnasked() {
        val own = "shiroikuma.mahojutan"
        fun ok(scheme: String?, authority: String?) = ShareDestination.maySendUnasked(scheme, authority, own)
        assertTrue(ok("content", "shiroikuma.shoruikanri.file_provider"))
        assertTrue(ok("content", "shiroikuma.mahojutan2.files"))
        assertFalse(ok("file", null))
        assertFalse(ok(null, null))
        assertFalse(ok("content", null))
        assertFalse(ok("content", "$own.automation"))
        assertFalse(ok("content", "0@$own.automation"))
    }
}
