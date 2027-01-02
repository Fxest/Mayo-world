package world.mayo.browser.adblock

import org.junit.Assert.*
import org.junit.Test

class FilterTest {
    @Test fun header() {
        val text = "[Adblock Plus 2.0]\n! Title: Daftar\n! Version: 2027\n||a.com^"
        assertEquals("Daftar", headerValue(text, "Title"))
        assertEquals("2027", headerValue(text, "Version"))
        assertEquals("", headerValue(text, "Expires"))
    }

    @Test fun rejectsPages() {
        assertFalse(looksLikeList("  <!DOCTYPE html>"))
        assertFalse(looksLikeList(""))
        assertTrue(looksLikeList("! x\n||a.com^"))
    }
}

class MediaTest {
    @org.junit.Test fun protection() {
        for (u in listOf("a.m3u8", "a.mpd", "a.mp4?x=1", "a.ts", "a.key?t=2"))
            org.junit.Assert.assertTrue(u, isProtectedMedia("https://ads.com/$u", emptyMap()))
        org.junit.Assert.assertTrue(isProtectedMedia("https://ads.com/v", mapOf("Range" to "bytes=0-")))
        org.junit.Assert.assertFalse(isProtectedMedia("https://ads.com/a.js", emptyMap()))
    }
}
