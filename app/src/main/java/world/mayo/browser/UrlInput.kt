package world.mayo.browser

import java.net.URLEncoder

object UrlInput {
    private val unsafe = Regex("^(javascript|data|file):", RegexOption.IGNORE_CASE)

    fun resolve(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("http://", true) || s.startsWith("https://", true)) return s
        val looksLikeHost = ' ' !in s && !unsafe.containsMatchIn(s) &&
            ('.' in s || s.startsWith("localhost"))
        return if (looksLikeHost) "https://$s"
        else "https://www.google.com/search?q=" + URLEncoder.encode(s, "UTF-8")
    }
}
