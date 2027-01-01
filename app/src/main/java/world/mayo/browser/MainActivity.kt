package world.mayo.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.app.DownloadManager
import android.view.ViewGroup
import android.webkit.*

class MainActivity : ComponentActivity() {
    private val vm: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.context.baseContext = this
        if (savedInstanceState == null) intent.dataString?.let { if (vm.current.home) vm.current.load(it) else vm.newTab(it) }
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Browser(vm) }
            }
        }
    }

    override fun onStart() { super.onStart(); vm.current.web?.onResume() }
    override fun onStop() { vm.saveSession(); vm.current.web?.onPause(); super.onStop() }

    override fun onDestroy() {
        vm.exitFullscreen()
        vm.context.baseContext = applicationContext
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { vm.newTab(it) }
    }
}

/** Glass without backdrop blur: cheap on every device. */
@Composable
fun Modifier.glass(): Modifier {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val shape = RoundedCornerShape(24.dp)
    return background(Brush.verticalGradient(listOf(base.copy(alpha = .9f), base.copy(alpha = .6f))), shape)
        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), shape)
}

@Composable
fun Browser(vm: BrowserViewModel) {
    val tab = vm.current
    val store = vm.store
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var panel by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var text by remember(tab.id, tab.url, tab.home) { mutableStateOf(if (tab.home) "" else tab.url) }
    fun open(url: String) { panel = null; tab.load(url) }
    fun closeFind() { tab.web?.clearMatches(); find = null }

    BackHandler(vm.fullscreen != null || panel != null || find != null || (!tab.home && tab.canBack)) {
        when {
            vm.fullscreen != null -> vm.exitFullscreen()
            panel != null -> panel = null
            find != null -> closeFind()
            else -> tab.web?.goBack()
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                panel == "tabs" -> LazyColumn(Modifier.padding(12.dp)) {
                    items(vm.tabs, key = { it.id }) { t ->
                        Entry(t.title, t.url, { vm.select(t); panel = null }) { vm.close(t) }
                    }
                    item { Button({ vm.newTab(); panel = null }) { Text("+ Tab baru") } }
                }
                panel == "history" || panel == "marks" -> {
                    val list = if (panel == "history") store.history else store.marks
                    LazyColumn(Modifier.padding(12.dp)) {
                        item { Text(if (panel == "history") "Riwayat" else "Bookmark", fontSize = 22.sp) }
                        items(list) { p -> Entry(p.title, p.url, { open(p.url) }) { list.remove(p); store.save() } }
                    }
                }
                panel == "videos" -> LazyColumn(Modifier.padding(12.dp)) {
                    items(tab.videos) { url ->
                        Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(12.dp)) {
                            Text(url, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row {
                                TextButton({
                                    val i = Intent(context, PlayerActivity::class.java).putExtra("url", url)
                                    vm.headers(tab, url).forEach { (k, v) -> i.putExtra(k, v) }
                                    context.startActivity(i)
                                }) { Text("Putar") }
                                if (isStream(url)) Text("Streaming: hanya bisa diputar", Modifier.padding(12.dp))
                                else TextButton({ vm.download(url, vm.headers(tab, url)) }) { Text("Unduh") }
                            }
                        }
                    }
                }
                tab.home -> LazyColumn(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    item { Text("Mayo Browser", Modifier.padding(vertical = 32.dp), fontSize = 28.sp) }
                    items(listOf("google.com", "youtube.com", "wikipedia.org")) {
                        TextButton({ open(it) }, Modifier.padding(4.dp).glass()) { Text(it) }
                    }
                    items(store.marks) { p -> Entry(p.title, p.url, { open(p.url) }) }
                }
                else -> key(tab.id, tab.generation) {
                    AndroidView(
                        factory = { (tab.web ?: vm.createWeb(tab)).also { (it.parent as? ViewGroup)?.removeView(it) } },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        Column(Modifier.padding(8.dp).fillMaxWidth().glass().padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (!tab.home && tab.progress < 100)
                LinearProgressIndicator(progress = { tab.progress / 100f }, modifier = Modifier.fillMaxWidth())
            find?.let { q ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(q, { find = it; tab.web?.findAllAsync(it) }, Modifier.weight(1f),
                        singleLine = true, placeholder = { Text("Cari di halaman") })
                    TextButton({ tab.web?.findNext(true) }) { Text("↓") }
                    TextButton({ closeFind() }) { Text("✕") }
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("Cari atau ketik alamat") },
                shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { focus.clearFocus(); open(text) })
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                TextButton({ tab.web?.goBack() }, enabled = !tab.home && tab.canBack) { Text("‹", fontSize = 24.sp) }
                TextButton({ tab.web?.goForward() }, enabled = !tab.home && tab.canForward) { Text("›", fontSize = 24.sp) }
                TextButton({ panel = null; tab.home = true }) { Text("⌂", fontSize = 20.sp) }
                if (!tab.home && tab.videos.isNotEmpty())
                    TextButton({ panel = "videos" }) { Text("▶ ${tab.videos.size}") }
                TextButton({ panel = if (panel == "tabs") null else "tabs" }) { Text("Tab ${vm.tabs.size}") }
                Box {
                    TextButton({ menu = true }) { Text("⋮", fontSize = 20.sp) }
                    DropdownMenu(menu, { menu = false }) {
                        @Composable fun item(label: String, action: () -> Unit) =
                            DropdownMenuItem({ Text(label) }, { menu = false; action() })
                        fun check(on: Boolean) = if (on) " ✓" else ""
                        fun toggled() { store.save(); vm.tabs.forEach { t -> t.web?.let(vm::applySettings) }; tab.web?.reload() }
                        if (!tab.home) {
                            val saved = store.marks.any { it.url == tab.url }
                            item(if (tab.progress < 100) "Stop" else "Muat ulang") {
                                if (tab.progress < 100) tab.web?.stopLoading() else tab.web?.reload()
                            }
                            item(if (saved) "Hapus bookmark" else "Simpan bookmark") {
                                if (saved) store.marks.removeAll { it.url == tab.url }
                                else store.marks.add(Page(tab.url, tab.title))
                                store.save()
                            }
                            item("Cari di halaman") { panel = null; find = "" }
                            item("Bagikan") {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url)
                                context.startActivity(Intent.createChooser(send, null))
                            }
                        }
                        item("Bookmark") { panel = "marks" }
                        item("Riwayat") { panel = "history" }
                        item("Unduhan") { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                        item("Mode desktop" + check(store.desktop)) { store.desktop = !store.desktop; toggled() }
                        item("Blokir iklan" + check(store.ads)) { store.ads = !store.ads; toggled() }
                        item("JavaScript" + check(store.js)) { store.js = !store.js; toggled() }
                        item("Hapus data penjelajahan") { confirmClear = true }
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Hapus riwayat, cookie, dan cache?") },
        confirmButton = {
            TextButton({
                store.history.clear(); store.save()
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                vm.tabs.forEach { it.web?.clearCache(true); it.web?.clearHistory() }
                confirmClear = false
            }) { Text("Hapus") }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Batal") } }
    )
}

@Composable
fun Entry(title: String, url: String, onOpen: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().clickable(onClick = onOpen).padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
        }
        onRemove?.let { TextButton(it) { Text("✕") } }
    }
}
