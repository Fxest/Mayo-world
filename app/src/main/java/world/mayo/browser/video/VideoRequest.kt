package world.mayo.browser.video

/** A hand-off from the page to the native player. Headers are built by the app, never taken from the page. */
class VideoRequest(val url: String, val title: String, val seconds: Double, val headers: Map<String, String>, val incognito: Boolean)

/** Phase 1 takes progressive files only; HLS and DASH stay in the site player until Phase 2. */
fun isPlayable(url: String, mimeType: String = ""): Boolean {
    if (url.length > 4096 || !(url.startsWith("https://") || url.startsWith("http://"))) return false
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    val type = mimeType.lowercase()
    return !path.endsWith(".m3u8") && !path.endsWith(".mpd") && "mpegurl" !in type && "dash" !in type
}
