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
