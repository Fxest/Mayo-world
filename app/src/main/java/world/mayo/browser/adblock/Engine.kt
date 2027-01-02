package world.mayo.browser.adblock

enum class Verdict { BLOCK, ALLOW, NONE }
data class Decision(val verdict: Verdict, val rule: String? = null)
enum class Scope { SITE, DOMAIN, URL }

private val word = Regex("[a-z0-9%]{3,}")
private val hideMark = Regex("#@?#")

/** Domain rules by hash, the rest by one token that must appear whole in the URL. */
private class Index {
    private val domains = HashMap<String, MutableList<Rule>>()
    private val tokens = HashMap<String, MutableList<Rule>>()
    private val generic = ArrayList<Rule>()

    fun add(rule: Rule) {
        val d = rule.domain
        if (d != null) { domains.getOrPut(d) { ArrayList(1) }.add(rule); return }
        val p = rule.pattern
        val token = if (p.startsWith('/') && p.endsWith('/')) null else word.findAll(p).filter {
            val before = p.getOrNull(it.range.first - 1)
            val after = p.getOrNull(it.range.last + 1)
            before != null && before != '*' && after != null && after != '*'
        }.maxByOrNull { it.value.length }?.value
        if (token == null) generic.add(rule) else tokens.getOrPut(token) { ArrayList(1) }.add(rule)
    }

    fun find(r: Request, url: String, host: String): Rule? {
        for (s in suffixes(host)) domains[s]?.firstOrNull { it.matches(r, url, host) }?.let { return it }
        for (t in word.findAll(url)) tokens[t.value]?.firstOrNull { it.matches(r, url, host) }?.let { return it }
        return generic.firstOrNull { it.matches(r, url, host) }
    }
}

private class Cosmetic(val selector: String, val domains: List<String>, val not: List<String>)

class Engine(private val cacheSize: Int = 2000) {
    private val important = Index()
    private val block = Index()
    private val allow = Index()
    private val hide = ArrayList<Cosmetic>()
    private val unhide = ArrayList<Cosmetic>()
    private val allowedSites = HashSet<String>()
    private val cache = object : LinkedHashMap<String, Decision>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Decision>) = size > cacheSize
    }
    var rules = 0
        private set
    var skipped = 0
        private set

    /** Call off the main thread for large lists. */
    @Synchronized
    fun load(lines: Sequence<String>) {
        lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith('!') && !it.startsWith('[') }.forEach(::add)
        cache.clear()
    }

    private fun add(line: String) {
        if (line.startsWith("## ") || line.startsWith('#') && !line.startsWith("##") && !line.startsWith("#@#")) return
        if (listOf("#?#", "#$#", "##+js", "#@?#", "#%#", "##^").any { it in line }) { skipped++; return }
        val cut = hideMark.find(line)
        if (cut != null) {
            val names = line.substring(0, cut.range.first).lowercase().split(',').filter { it.isNotEmpty() }
            val c = Cosmetic(line.substring(cut.range.last + 1), names.filter { !it.startsWith('~') },
                names.filter { it.startsWith('~') }.map { it.drop(1) })
            (if (cut.value == "##") hide else unhide).add(c)
            rules++
            return
        }
        val rule = parseNetwork(line) ?: run { skipped++; return }
        when {
            rule.exception -> allow.add(rule)
            rule.important -> important.add(rule)
            else -> block.add(rule)
        }
        rules++
    }

    @Synchronized
    fun matchNetwork(r: Request): Decision {
        if (isSiteAllowed(r.pageHost)) return Decision(Verdict.ALLOW, "allowlist")
        return cache.getOrPut("${r.type}|${r.pageHost}|${r.url}") { decide(r) }
    }

    private fun decide(r: Request): Decision {
        val url = r.url.lowercase()
        val host = hostOf(url)
        important.find(r, url, host)?.let { return Decision(Verdict.BLOCK, it.raw) }
        allow.find(r, url, host)?.let { return Decision(Verdict.ALLOW, it.raw) }
        // "@@||site^$document" switches blocking off for the whole page.
        if (r.pageHost.isNotEmpty()) {
            val page = Request("https://${r.pageHost}/", r.pageHost, Type.DOCUMENT)
            allow.find(page, page.url, r.pageHost)?.let { return Decision(Verdict.ALLOW, it.raw) }
        }
        block.find(r, url, host)?.let { return Decision(Verdict.BLOCK, it.raw) }
        return Decision(Verdict.NONE)
    }

    @Synchronized
    fun matchCosmetic(host: String): List<String> {
        val names = suffixes(host.lowercase()).toList()
        fun Cosmetic.applies() = (domains.isEmpty() || domains.any { it in names }) && not.none { it in names }
        val off = unhide.filter { it.applies() }.map { it.selector }.toSet()
        return hide.filter { it.applies() && it.selector !in off }.map { it.selector }.distinct()
    }

    @Synchronized
    fun addException(value: String, scope: Scope) {
        val v = value.lowercase()
        when (scope) {
            Scope.SITE -> allowedSites.add(v)
            Scope.DOMAIN -> add("@@||$v^")
            Scope.URL -> allow.add(Rule("@@|$v|", "|$v|", exception = true))
        }
        cache.clear()
    }

    @Synchronized
    fun isSiteAllowed(host: String) = suffixes(host.lowercase()).any { it in allowedSites }
}
