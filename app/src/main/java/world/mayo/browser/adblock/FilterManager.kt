package world.mayo.browser.adblock

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class FilterList(
    val id: String, val name: String, val url: String, val on: Boolean, val custom: Boolean = false,
    val version: String = "", val updated: Long = 0, val rules: Int = 0, val error: String = ""
)

/** Reads "! Version: x" style metadata. */
fun headerValue(text: String, key: String) = text.lineSequence().take(40)
    .firstOrNull { it.startsWith("! $key:", true) }?.substringAfter(':')?.trim().orEmpty()

/** Rejects empty bodies and HTML error or login pages. */
fun looksLikeList(text: String) = text.trimStart().let { it.isNotEmpty() && !it.startsWith("<") }

private const val MAX_BYTES = 15 * 1024 * 1024
private const val DAY = 24 * 60 * 60 * 1000L

private val builtIn = listOf(
    FilterList("easylist", "EasyList", "https://easylist.to/easylist/easylist.txt", true),
    FilterList("easyprivacy", "EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt", true),
    FilterList("adguard", "AdGuard Base", "https://filters.adtidy.org/extension/ublock/filters/2.txt", true),
    FilterList("annoyances", "uBlock Annoyances", "https://ublockorigin.github.io/uAssets/filters/annoyances.txt", false)
)

class FilterManager(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("filters", 0)
    private val dir = File(context.filesDir, "filters").apply { mkdirs() }
    val lists = mutableStateListOf<FilterList>().apply { addAll(read()) }
    /** Called when the set of active rules may have changed. */
    var onChanged: () -> Unit = {}
    var busy by mutableStateOf(false)
        private set
    var manual by mutableStateOf(File(dir, "manual.txt").let { if (it.exists()) it.readText() else "" })
        private set
    var manualInfo by mutableStateOf("")
        private set

    private fun read(): List<FilterList> {
        val saved = prefs.getString("lists", null) ?: return builtIn
        return runCatching {
            val a = JSONArray(saved)
            List(a.length()) { a.getJSONObject(it) }.map {
                FilterList(it.getString("id"), it.getString("name"), it.getString("url"), it.getBoolean("on"),
                    it.optBoolean("custom"), it.optString("version"), it.optLong("updated"), it.optInt("rules"), it.optString("error"))
            }
        }.getOrDefault(builtIn)
    }

    private fun save() {
        val a = JSONArray()
        lists.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("on", it.on)
                .put("custom", it.custom).put("version", it.version).put("updated", it.updated)
                .put("rules", it.rules).put("error", it.error))
        }
        prefs.edit().putString("lists", a.toString()).apply()
    }

    private fun put(list: FilterList) {
        val i = lists.indexOfFirst { it.id == list.id }
        if (i >= 0) { lists[i] = list; save() }
    }

    fun toggle(list: FilterList) {
        put(list.copy(on = !list.on))
        onChanged()
        if (!list.on && list.updated == 0L) update(listOf(list.id))
    }

    /** Returns false when the address is not a usable, new HTTPS list. */
    fun add(url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("https://") || lists.any { it.url == u }) return false
        val list = FilterList("c${System.currentTimeMillis()}", u.substringAfterLast('/').ifEmpty { u }, u, true, custom = true)
        lists.add(list)
        save()
        update(listOf(list.id))
        return true
    }

    fun remove(list: FilterList) {
        lists.removeAll { it.id == list.id }
        File(dir, "${list.id}.txt").delete()
        save()
        onChanged()
    }

    fun saveManual(text: String) {
        manual = text
        scope.launch {
            manualInfo = withContext(Dispatchers.IO) {
                File(dir, "manual.txt").writeText(text)
                val e = Engine().apply { load(text.lineSequence()) }
                "${e.rules} aturan tersimpan, ${e.skipped} tidak didukung"
            }
            onChanged()
        }
    }

    /** On app start: lists older than a day, on unmetered networks only. */
    fun autoUpdate() {
        if (context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) return
        update(lists.filter { it.on && System.currentTimeMillis() - it.updated > DAY }.map { it.id })
    }

    fun update(ids: List<String> = lists.filter { it.on }.map { it.id }) {
        if (ids.isEmpty() || busy) return
        busy = true
        scope.launch {
            try {
                for (id in ids) {
                    val start = lists.firstOrNull { it.id == id } ?: continue
                    val result = withContext(Dispatchers.IO) { runCatching { download(start) } }
                    // Re-read: the list may have been switched or removed meanwhile.
                    val now = lists.firstOrNull { it.id == id } ?: continue
                    put(result.fold(
                        { now.copy(name = if (now.custom) it.name else now.name, version = it.version,
                            updated = it.updated, rules = it.rules, error = "") },
                        // The previous file is left in place.
                        { now.copy(error = it.message ?: "Gagal mengunduh") }
                    ))
                }
            } finally { busy = false; onChanged() }
        }
    }

    private fun download(list: FilterList): FilterList {
        val c = URL(list.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        val text = try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            check(c.url.protocol == "https") { "Dialihkan ke alamat tidak aman" }
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            c.inputStream.use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    check(out.size() <= MAX_BYTES) { "File terlalu besar" }
                }
            }
            out.toString("UTF-8")
        } finally { c.disconnect() }
        check(looksLikeList(text)) { "Bukan daftar filter" }
        val engine = Engine().apply { load(text.lineSequence()) }
        check(engine.rules > 0) { "Tidak ada aturan yang didukung" }
        val temp = File(dir, "${list.id}.tmp")
        temp.writeText(text)
        check(temp.renameTo(File(dir, "${list.id}.txt"))) { "Gagal menyimpan" }
        return list.copy(name = headerValue(text, "Title").ifEmpty { list.name }, version = headerValue(text, "Version"),
            updated = System.currentTimeMillis(), rules = engine.rules)
    }
}
