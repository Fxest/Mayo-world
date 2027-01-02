package world.mayo.browser.adblock

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineTest {
    private fun engine(vararg rules: String) = Engine().apply { load(rules.asSequence()) }
    private fun Engine.check(expected: Verdict, url: String, page: String = "news.com", type: Type = Type.SCRIPT) =
        assertEquals("$url on $page as $type", expected, matchNetwork(Request(url, page, type)).verdict)
    private val block = Verdict.BLOCK
    private val none = Verdict.NONE

    @Test fun domainsAndHosts() {
        val e = engine("||ads.com^", "0.0.0.0 tracker.net", "127.0.0.1 spy.org", "127.0.0.1 localhost", "# comment")
        e.check(block, "https://ads.com/a.js")
        e.check(block, "https://cdn.ads.com/a.js")
        e.check(none, "https://badads.com/a.js")
        e.check(none, "https://ads.com.safe.org/a.js")
        e.check(block, "https://tracker.net/p")
        e.check(block, "https://spy.org/p")
        e.check(none, "https://ads.com/", type = Type.DOCUMENT)
    }

    @Test fun patterns() {
        val e = engine("/banner/ad_", "|https://x.com/start", "swf|", "&adunit=", "/promo[0-9]+/", "||y.com/ads/*.gif")
        e.check(block, "https://a.com/banner/ad_1.png")
        e.check(block, "https://x.com/start?1")
        e.check(none, "https://a.com/?u=https://x.com/start")
        e.check(block, "https://a.com/movie.swf")
        e.check(none, "https://a.com/movie.swf?x")
        e.check(block, "https://a.com/p?x=1&adunit=2")
        e.check(block, "https://a.com/promo12")
        e.check(block, "https://img.y.com/ads/z.gif")
        e.check(none, "https://y.com/news/z.gif")
    }

    @Test fun options() {
        val e = engine("||t.com^\$third-party", "||s.com^\$script,domain=news.com|~sub.news.com",
            "||i.com^\$~image", "||p.com^\$popup", "||f.com^\$1p", "||u.com^\$redirect=noop", "||x.co.id^\$3p")
        e.check(block, "https://t.com/a")
        e.check(none, "https://t.com/a", page = "www.t.com")
        e.check(block, "https://s.com/a")
        e.check(none, "https://s.com/a", type = Type.IMAGE)
        e.check(none, "https://s.com/a", page = "other.com")
        e.check(none, "https://s.com/a", page = "sub.news.com")
        e.check(none, "https://i.com/a", type = Type.IMAGE)
        e.check(block, "https://p.com/", type = Type.POPUP)
        e.check(none, "https://p.com/a")
        e.check(none, "https://f.com/a")
        e.check(none, "https://u.com/a")
        e.check(none, "https://cdn.x.co.id/a", page = "www.x.co.id")
        e.check(block, "https://x.co.id/a", page = "y.co.id")
    }

    @Test fun exceptions() {
        val e = engine("||ads.com^", "@@||ads.com/ok/", "||bad.com^\$important", "@@||bad.com^", "@@||trusted.com^\$document")
        e.check(Verdict.ALLOW, "https://ads.com/ok/a.js")
        e.check(block, "https://bad.com/a.js")
        e.check(Verdict.ALLOW, "https://ads.com/a.js", page = "trusted.com")
        e.check(block, "https://ads.com/a.js")
        e.addException("news.com", Scope.SITE)
        e.check(Verdict.ALLOW, "https://ads.com/a.js", page = "m.news.com")
        e.addException("ads.com", Scope.DOMAIN)
        e.check(Verdict.ALLOW, "https://ads.com/a.js", page = "z.com")
    }

    @Test fun cosmetic() {
        val e = engine("##.ad", "news.com##.promo", "news.com#@#.ad", "~blog.com##.side", "a.com#?#.x")
        assertEquals(listOf(".promo", ".side"), e.matchCosmetic("m.news.com"))
        assertEquals(listOf(".ad"), e.matchCosmetic("blog.com"))
        assertEquals(1, e.skipped)
    }

    @Test fun resourceTypes() {
        assertEquals(Type.DOCUMENT, typeOf("https://a.com/x.js", true, emptyMap()))
        assertEquals(Type.SCRIPT, typeOf("https://a.com/x.js?v=1", false, emptyMap()))
        assertEquals(Type.MEDIA, typeOf("https://a.com/v.m3u8", false, emptyMap()))
        assertEquals(Type.IMAGE, typeOf("https://a.com/p", false, mapOf("Accept" to "image/webp")))
    }

    @Test fun manyRules() {
        val e = Engine().apply { load((1..10_000).asSequence().map { "/path$it/banner." }) }
        e.check(block, "https://a.com/path9999/banner.png")
        e.check(none, "https://a.com/path10001/banner.png")
    }
}
