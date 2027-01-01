package world.mayo.browser

import java.net.URLEncoder

val engines = listOf("Google" to "https://www.google.com/search?q=",
    "DuckDuckGo" to "https://duckduckgo.com/?q=", "Bing" to "https://www.bing.com/search?q=")

object UrlInput {
    var search = engines[0].second
    private val unsafe = Regex("^(javascript|data|file):", RegexOption.IGNORE_CASE)

    fun resolve(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("http://", true) || s.startsWith("https://", true)) return s
        val looksLikeHost = ' ' !in s && !unsafe.containsMatchIn(s) &&
            ('.' in s || s.startsWith("localhost"))
        return if (looksLikeHost) "https://$s"
        else search + URLEncoder.encode(s, "UTF-8")
    }
}

private val video = Regex("\\.(mp4|webm|m4v|mov|m3u8|mpd)(\\?|#|$)", RegexOption.IGNORE_CASE)
fun isVideo(url: String) = video.containsMatchIn(url)
fun isStream(url: String) = url.contains(".m3u8", true) || url.contains(".mpd", true)
private val adHosts = listOf("doubleclick.net", "googlesyndication.com", "googleadservices.com",
    "google-analytics.com", "adnxs.com", "popads.net", "propellerads.com", "taboola.com",
    "outbrain.com", "adsterra.com", "exoclick.com")
fun isAd(host: String) = adHosts.any { host == it || host.endsWith(".$it") }
