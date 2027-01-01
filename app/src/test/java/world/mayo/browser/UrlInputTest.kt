package world.mayo.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlInputTest {
    @Test fun resolves() {
        assertNull(UrlInput.resolve("  "))
        assertEquals("https://example.com", UrlInput.resolve("example.com"))
        assertEquals("http://a.id/x", UrlInput.resolve("http://a.id/x"))
        assertEquals("https://www.google.com/search?q=resep+mayo", UrlInput.resolve("resep mayo"))
    }
}
