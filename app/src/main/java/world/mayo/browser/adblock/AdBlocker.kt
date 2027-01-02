package world.mayo.browser.adblock

import android.content.Context
import java.io.File
import kotlinx.coroutines.*
import world.mayo.browser.isAd

/** Streams, segments, keys and range requests are never blocked. */
fun isProtectedMedia(url: String, headers: Map<String, String>) =
    headers.keys.any { it.equals("Range", true) } || typeOf(url, false, headers) == Type.MEDIA ||
        url.substringBefore('?').endsWith(".key", true)

class Blocked(val url: String, val page: String, val reason: String)

/** CDN, sign-in, payment, captcha and player hosts that strict mode leaves alone. */
private val trusted = setOf("cloudflare.com", "jsdelivr.net", "unpkg.com", "googleapis.com", "gstatic.com", "jquery.com",
    "bootstrapcdn.com", "cloudfront.net", "akamaihd.net", "akamaized.net", "fastly.net", "accounts.google.com",
    "apis.google.com", "recaptcha.net", "www.google.com", "hcaptcha.com", "facebook.com", "facebook.net", "appleid.apple.com",
    "paypal.com", "paypalobjects.com", "stripe.com", "midtrans.com", "xendit.co", "doku.com",
    "jwplayer.com", "jwpcdn.com", "vimeo.com", "vimeocdn.com", "youtube.com", "ytimg.com")

/** Strict mode: code and frames from another site, unless trusted. Images, styles and fonts pass. */
fun isStrictBlock(url: String, pageHost: String, type: Type): Boolean {
    val host = hostOf(url)
    return pageHost.isNotEmpty() && type in setOf(Type.SCRIPT, Type.XHR, Type.SUBDOCUMENT, Type.OTHER) &&
        siteOf(host) != siteOf(pageHost) && suffixes(host).none { it in trusted }
}

/** Live engine built from the enabled lists. Safe to call from WebView's request threads. */
class AdBlocker(context: Context, private val scope: CoroutineScope, private val filters: FilterManager) {
    private val prefs = context.getSharedPreferences("filters", 0)
    private val dir = File(context.filesDir, "filters")
    @Volatile private var engine = Engine()
    @Volatile var sites: Set<String> = prefs.getStringSet("allowedSites", emptySet())!!.toSet()
        private set
    @Volatile var domains: Set<String> = prefs.getStringSet("allowedDomains", emptySet())!!.toSet()
        private set
    @Volatile var strict: () -> Boolean = { false }
    private val log = ArrayDeque<Blocked>()

    @Synchronized fun log(url: String, page: String, reason: String) {
        val count = today() + 1
        prefs.edit().putLong("day", day()).putInt("count", count).apply()
        log.addFirst(Blocked(url, page, reason))
        if (log.size > 200) log.removeLast()
    }
    @Synchronized fun entries(): List<Blocked> = log.toList()
    @Synchronized fun clearLog() = log.clear()

    private fun day() = System.currentTimeMillis().let { (it + java.util.TimeZone.getDefault().getOffset(it)) / 86_400_000 }
    fun today() = if (prefs.getLong("day", 0) == day()) prefs.getInt("count", 0) else 0
    fun ruleCount() = engine.rules

    fun allowDomain(host: String) = saveDomains(domains + host)
    fun disallowDomain(host: String) = saveDomains(domains - host)
    private fun saveDomains(next: Set<String>) {
        domains = next
        prefs.edit().putStringSet("allowedDomains", next).apply()
    }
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

    /** The rule that blocks this request, or null to let it through. */
    fun reason(url: String, pageHost: String, type: Type): String? {
        val host = hostOf(url)
        if (isAllowed(pageHost) || suffixes(host).any { it in domains }) return null
        val d = engine.matchNetwork(Request(url, pageHost, type))
        return when {
            d.verdict == Verdict.BLOCK -> d.rule
            d.verdict == Verdict.ALLOW -> null
            isAd(host) -> "daftar bawaan"
            strict() && isStrictBlock(url, pageHost, type) -> "pihak ketiga (mode ketat)"
            else -> null
        }
    }

    fun blocks(url: String, pageHost: String, type: Type) = reason(url, pageHost, type) != null

    fun cosmeticCss(host: String) = if (isAllowed(host)) "" else hideCss(engine.matchCosmetic(host))

    /** Rule tester: what would happen to this address on this page. */
    fun test(url: String, page: String): String {
        val host = hostOf("https://" + page.substringAfter("://"))
        return listOf(Type.SCRIPT, Type.IMAGE, Type.SUBDOCUMENT, Type.XHR, Type.POPUP).joinToString("\n") {
            "${it.name.lowercase()}: ${reason(url.trim(), host, it)?.let { r -> "diblokir oleh $r" } ?: "lolos"}"
        } + "\n${engine.matchCosmetic(host).size} aturan sembunyi elemen untuk $host"
    }

    fun blocksPopup(url: String, pageHost: String) =
        blocks(url, pageHost, Type.POPUP) || blocks(url, pageHost, Type.SUBDOCUMENT)
}
