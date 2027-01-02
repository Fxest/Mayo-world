package world.mayo.browser.adblock

import android.content.Context
import java.io.File
import kotlinx.coroutines.*
import world.mayo.browser.isAd

/** Streams, segments, keys and range requests are never blocked. */
fun isProtectedMedia(url: String, headers: Map<String, String>) =
    headers.keys.any { it.equals("Range", true) } || typeOf(url, false, headers) == Type.MEDIA ||
        url.substringBefore('?').endsWith(".key", true)

/** Live engine built from the enabled lists. Safe to call from WebView's request threads. */
class AdBlocker(context: Context, private val scope: CoroutineScope, private val filters: FilterManager) {
    private val prefs = context.getSharedPreferences("filters", 0)
    private val dir = File(context.filesDir, "filters")
    @Volatile private var engine = Engine()
    @Volatile private var sites: Set<String> = prefs.getStringSet("allowedSites", emptySet())!!.toSet()
    private var job: Job? = null

    fun reload() {
        val files = filters.lists.filter { it.on }.map { File(dir, "${it.id}.txt") } + File(dir, "manual.txt")
        job?.cancel()
        job = scope.launch(Dispatchers.Default) {
            try {
                val next = Engine()
                for (f in files) {
                    ensureActive()
                    if (f.exists()) f.useLines { next.load(it) }
                }
                ensureActive()
                engine = next
            } catch (e: OutOfMemoryError) {
                // Keep the previous engine; the small built-in list still applies.
            }
        }
    }

    fun isAllowed(host: String) = suffixes(host).any { it in sites }

    fun toggleSite(host: String) {
        val site = host.removePrefix("www.")
        sites = if (isAllowed(host)) sites - suffixes(host).toSet() else sites + site
        prefs.edit().putStringSet("allowedSites", sites).apply()
    }

    fun blocks(url: String, pageHost: String, type: Type): Boolean {
        if (isAllowed(pageHost)) return false
        return when (engine.matchNetwork(Request(url, pageHost, type)).verdict) {
            Verdict.BLOCK -> true
            Verdict.ALLOW -> false
            Verdict.NONE -> isAd(hostOf(url))
        }
    }

    fun blocksPopup(url: String, pageHost: String) =
        blocks(url, pageHost, Type.POPUP) || blocks(url, pageHost, Type.SUBDOCUMENT)
}
