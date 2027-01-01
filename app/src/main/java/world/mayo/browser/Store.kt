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
            .putBoolean("js", js).putBoolean("ads", ads).putBoolean("desktop", desktop)
        if (tabs != null) e.putString("tabs", tabs.joinToString("\n"))
        e.apply()
    }
}
