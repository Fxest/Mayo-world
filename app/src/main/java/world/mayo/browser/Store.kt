package world.mayo.browser

import android.content.Context
import androidx.compose.runtime.*

class Page(val url: String, val title: String)

class Store(c: Context) {
    private val p = c.getSharedPreferences("mayo", 0)
    private fun read(k: String) = p.getString(k, "")!!.lines().filter { it.isNotBlank() }
        .map { Page(it.substringBefore('\t'), it.substringAfter('\t')) }.toMutableStateList()
    val history = read("history")
    val marks = read("marks")
    var js by mutableStateOf(p.getBoolean("js", true))
    var ads by mutableStateOf(p.getBoolean("ads", true))
    var desktop by mutableStateOf(p.getBoolean("desktop", false))
    var engine by mutableIntStateOf(p.getInt("engine", 0))
    var glass by mutableStateOf(p.getString("glass", null)?.split(",")?.map { it.toFloat() }
        ?.let { Glass(it[0], it[1], it[2], it[3], it[4].toInt()) } ?: presets.getValue("Default"))
    init { UrlInput.search = engines[engine].second }
    var blur by p.bool("blur", true)
    var theme by p.int("theme", 2)
    var progressive by p.bool("progressive", true)
    var radius by p.float("radius", 25f)
    var floating by p.bool("floating", true)
    var hz by p.int("hz", 0)
    var autoScale by p.bool("autoScale", true)
    var scale by p.float("scale", 1f)
    var font by p.float("font", 1f)
    var family by p.int("family", 0)
    var icon by p.int("icon", 0)
    var haptics by p.bool("haptics", true)
    var strong by p.bool("strong", false)
    var popups by p.bool("popups", true)
    var shell by p.bool("shell", false)
    var strict by p.bool("strict", false)
    var cosmetic by p.bool("cosmetic", true)
    var native by p.bool("native", true)
    var zoom by p.float("zoom", 100f)
    var images by p.bool("images", true)
    var restore by p.bool("restore", true)
    var statusBar by p.bool("statusBar", true)
    var tabList by p.bool("tabList", false)
    var anim by p.bool("anim", true)
    var cookies3 by p.bool("cookies3", true)
    var wifiOnly by p.bool("wifiOnly", false)
    var askDownload by p.bool("askDownload", true)
    var notify by p.bool("notify", true)
    var folder by p.bool("folder", false)

    fun reset() {
        js = true; ads = true; desktop = false; engine = 0; UrlInput.search = engines[0].second
        glass = presets.getValue("Default"); blur = true; theme = 2; progressive = true; radius = 25f
        floating = true; hz = 0; autoScale = true; scale = 1f; font = 1f; family = 0; haptics = true
        strong = false; popups = true; shell = false; strict = false; cosmetic = true; native = true; zoom = 100f; images = true; restore = true; statusBar = true; tabList = false
        anim = true; cookies3 = true; wifiOnly = false; askDownload = true; notify = true; folder = false
        save()
    }
    val session: List<String> get() = p.getString("tabs", "")!!.lines().filter { it.isNotBlank() }

    fun visit(url: String, title: String) {
        history.removeAll { it.url == url }
        history.add(0, Page(url, title.replace('\n', ' ')))
        while (history.size > 200) history.removeAt(history.lastIndex)
        save()
    }

    fun save(tabs: List<String>? = null) {
        fun List<Page>.text() = joinToString("\n") { "${it.url}\t${it.title}" }
        val e = p.edit().putString("history", history.text()).putString("marks", marks.text())
            .putBoolean("js", js).putBoolean("ads", ads).putBoolean("desktop", desktop).putBoolean("blur", blur)
            .putInt("engine", engine).putString("glass", glass.run { "$alpha,$radius,$border,$shine,$tint" })
        if (tabs != null) e.putString("tabs", tabs.joinToString("\n"))
        e.apply()
    }
}
