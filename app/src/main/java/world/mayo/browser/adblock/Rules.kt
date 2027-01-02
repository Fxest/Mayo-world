package world.mayo.browser.adblock

enum class Type { DOCUMENT, SUBDOCUMENT, SCRIPT, IMAGE, STYLESHEET, FONT, MEDIA, XHR, PING, WEBSOCKET, POPUP, OTHER }

class Request(val url: String, val pageHost: String, val type: Type)

fun hostOf(url: String) = url.substringAfter("://", "").takeWhile { it != '/' && it != '?' && it != '#' }
    .substringAfterLast('@').substringBefore(':').lowercase()

/** "a.b.com" -> a.b.com, b.com, com */
fun suffixes(host: String) = generateSequence(host.ifEmpty { null }) { h -> h.substringAfter('.', "").ifEmpty { null } }

/** Registrable domain, approximated without the Public Suffix List. */
fun siteOf(host: String): String {
    val p = host.split('.')
    if (p.size <= 2 || p.last().all(Char::isDigit)) return host
    val second = p.last().length == 2 && p[p.size - 2] in setOf("co", "com", "net", "org", "ac", "go", "gov", "edu", "or", "web", "sch", "my", "biz")
    return p.takeLast(if (second) 3 else 2).joinToString(".")
}

fun typeOf(url: String, mainFrame: Boolean, headers: Map<String, String>): Type {
    if (mainFrame) return Type.DOCUMENT
    val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
    val accept = headers.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty()
    return when {
        ext == "js" || ext == "mjs" -> Type.SCRIPT
        ext == "css" || accept.startsWith("text/css") -> Type.STYLESHEET
        ext in setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "avif", "ico") || accept.startsWith("image/") -> Type.IMAGE
        ext in setOf("woff", "woff2", "ttf", "otf") -> Type.FONT
        ext in setOf("mp4", "webm", "m3u8", "mpd", "ts", "m4s", "mp3", "m4a") -> Type.MEDIA
        accept.startsWith("text/html") -> Type.SUBDOCUMENT
        accept.startsWith("application/json") -> Type.XHR
        else -> Type.OTHER
    }
}

private val domainRule = Regex("^\\|\\|([a-z0-9.-]+)\\^$")
private val spaces = Regex("\\s+")

class Rule(
    val raw: String, val pattern: String, val exception: Boolean = false, val important: Boolean = false,
    private val types: Set<Type> = emptySet(), private val notTypes: Set<Type> = emptySet(),
    private val thirdParty: Boolean? = null,
    private val domains: List<String> = emptyList(), private val notDomains: List<String> = emptyList()
) {
    /** Set for "||domain^" rules, which need no pattern test. */
    val domain: String? = domainRule.find(pattern)?.groupValues?.get(1)
    private val literal = if (domain != null || pattern.length > 2 && pattern.startsWith('/') && pattern.endsWith('/')) ""
        else pattern.split('*', '^', '|').maxByOrNull { it.length }.orEmpty()

    private val regex by lazy {
        if (pattern.length > 2 && pattern.startsWith('/') && pattern.endsWith('/'))
            return@lazy runCatching { Regex(pattern.substring(1, pattern.length - 1)) }.getOrNull()
        var body = pattern
        val start = when {
            body.startsWith("||") -> "^[a-z][a-z0-9+.-]*://([^/?#]*\\.)?".also { body = body.drop(2) }
            body.startsWith("|") -> "^".also { body = body.drop(1) }
            else -> ""
        }
        val end = if (body.endsWith("|")) "$".also { body = body.dropLast(1) } else ""
        val middle = body.map {
            when {
                it == '*' -> ".*"
                it == '^' -> "([^a-z0-9_.%-]|$)"
                it.isLetterOrDigit() -> it.toString()
                else -> "\\" + it
            }
        }.joinToString("")
        Regex(start + middle + end)
    }

    fun matches(r: Request, url: String, host: String): Boolean {
        // Without a type option a rule never blocks pages or popups.
        if (types.isEmpty()) { if (r.type == Type.DOCUMENT || r.type == Type.POPUP) return false }
        else if (r.type !in types) return false
        if (r.type in notTypes) return false
        if (thirdParty != null && thirdParty != (r.pageHost.isNotEmpty() && siteOf(host) != siteOf(r.pageHost))) return false
        if (domains.isNotEmpty() && suffixes(r.pageHost).none { it in domains }) return false
        if (suffixes(r.pageHost).any { it in notDomains }) return false
        return domain != null || literal in url && regex?.containsMatchIn(url) == true
    }
}

private val typeNames = mapOf(
    "script" to Type.SCRIPT, "image" to Type.IMAGE, "stylesheet" to Type.STYLESHEET, "css" to Type.STYLESHEET,
    "xmlhttprequest" to Type.XHR, "xhr" to Type.XHR, "document" to Type.DOCUMENT, "doc" to Type.DOCUMENT,
    "subdocument" to Type.SUBDOCUMENT, "frame" to Type.SUBDOCUMENT, "media" to Type.MEDIA, "font" to Type.FONT,
    "ping" to Type.PING, "websocket" to Type.WEBSOCKET, "popup" to Type.POPUP, "other" to Type.OTHER
)

/** Returns null for syntax we do not support: skipping is safer than guessing. */
fun parseNetwork(line: String): Rule? {
    val parts = line.split(spaces)
    if (parts.size > 1) {
        val host = parts[1].lowercase()
        val hosts = parts[0] in setOf("0.0.0.0", "127.0.0.1", "::", "::1") && '.' in host && host != "0.0.0.0" && !host.endsWith(".localdomain")
        return if (hosts) Rule(line, "||$host^") else null
    }
    val exception = line.startsWith("@@")
    var pattern = line.removePrefix("@@")
    val types = mutableSetOf<Type>()
    val notTypes = mutableSetOf<Type>()
    val domains = mutableListOf<String>()
    val notDomains = mutableListOf<String>()
    var third: Boolean? = null
    var important = false
    val dollar = pattern.lastIndexOf('$')
    if (dollar >= 0 && !pattern.endsWith('/')) {
        for (option in pattern.substring(dollar + 1).lowercase().split(',')) {
            val name = option.removePrefix("~")
            val negated = option.startsWith('~')
            when {
                name == "third-party" || name == "3p" -> third = !negated
                name == "first-party" || name == "1p" -> third = negated
                name == "important" -> important = true
                name.startsWith("domain=") -> name.removePrefix("domain=").split('|').forEach {
                    if (it.startsWith('~')) notDomains.add(it.drop(1)) else domains.add(it)
                }
                name in typeNames -> (if (negated) notTypes else types).add(typeNames.getValue(name))
                else -> return null
            }
        }
        pattern = pattern.substring(0, dollar)
    }
    if (pattern.isEmpty() || pattern == "*" && types.isEmpty() && domains.isEmpty()) return null
    return Rule(line, pattern.lowercase(), exception, important, types.ifEmpty { emptySet() }, notTypes.ifEmpty { emptySet() },
        third, domains.ifEmpty { emptyList() }, notDomains.ifEmpty { emptyList() })
}
