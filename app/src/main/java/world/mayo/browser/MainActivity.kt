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
import androidx.compose.animation.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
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
            MaterialTheme(if (isSystemInDarkTheme()) darkMayo else lightMayo) {
                Surface(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalGlass provides vm.store.glass) { Browser(vm) }
                }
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

@Composable
fun Browser(vm: BrowserViewModel) {
    val tab = vm.current
    val store = vm.store
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val haze = remember { HazeState() }
    var panel by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var text by remember(tab.id, tab.url) { mutableStateOf(tab.url) }
    fun open(input: String) { focus.clearFocus(); panel = null; vm.barVisible = true; tab.load(input) }
    fun closeFind() { tab.web?.clearMatches(); find = null }
    fun show(name: String) { panel = if (panel == name) null else name }
    LaunchedEffect(tab.id) { vm.barVisible = true; find = null }

    BackHandler(vm.fullscreen != null || panel != null || find != null || (!tab.home && tab.canBack)) {
        when {
            vm.fullscreen != null -> vm.exitFullscreen()
            panel != null -> panel = null
            find != null -> closeFind()
            else -> tab.web?.goBack()
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier.fillMaxSize().hazeSource(haze).background(MaterialTheme.colorScheme.background)
                .background(Brush.linearGradient(listOf(Color(0x33F6C945), Color(0x18E53935), Color.Transparent)))
        ) {
            if (!tab.home && panel == null) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().glass().padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (tab.url.startsWith("https")) Icons.Default.Lock else Icons.Default.Info, null, Modifier.size(16.dp))
                    Field(text, { text = it }, "Cari atau ketik alamat", { open(text) }, Modifier.weight(1f).padding(horizontal = 10.dp))
                    if (tab.videos.isNotEmpty()) TextButton({ panel = "videos" }) { Text("▶ ${tab.videos.size}") }
                    IconButton({ if (tab.progress < 100) tab.web?.stopLoading() else tab.web?.reload() }) {
                        Icon(if (tab.progress < 100) Icons.Default.Close else Icons.Default.Refresh, "Muat ulang")
                    }
                }
                find?.let { q ->
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field(q, { find = it; tab.web?.findAllAsync(it) }, "Cari di halaman", { tab.web?.findNext(true) }, Modifier.weight(1f))
                        TextButton({ tab.web?.findNext(true) }) { Text("↓") }
                        TextButton({ closeFind() }) { Text("✕") }
                    }
                }
                if (tab.progress < 100)
                    LinearProgressIndicator(progress = { tab.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val pad = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp)
                when {
                    panel == "tabs" -> LazyColumn(contentPadding = pad) {
                        items(vm.tabs, key = { it.id }) { t ->
                            Entry(if (t.incognito) "Privat · ${t.title}" else t.title, if (t.home) "" else t.url,
                                { vm.select(t); panel = null }) { vm.close(t) }
                        }
                        item { Button({ vm.newTab(); panel = null }) { Text("+ Tab baru") } }
                    }
                    panel == "history" || panel == "marks" -> {
                        val list = if (panel == "history") store.history else store.marks
                        LazyColumn(contentPadding = pad) {
                            item { Text(if (panel == "history") "Riwayat" else "Bookmark", Modifier.padding(bottom = 12.dp), fontSize = 22.sp) }
                            items(list) { p -> Entry(p.title, p.url, { open(p.url) }) { list.remove(p); store.save() } }
                        }
                    }
                    panel == "downloads" -> Downloads(context)
                    panel == "settings" -> SettingsPanel(store)
                    panel == "videos" -> LazyColumn(contentPadding = pad) {
                        items(tab.videos) { url ->
                            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(12.dp)) {
                                Text(url, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row {
                                    TextButton({
                                        val i = Intent(context, PlayerActivity::class.java).putExtra("url", url).putExtra("private", tab.incognito)
                                        vm.headers(tab, url).forEach { (k, v) -> i.putExtra(k, v) }
                                        context.startActivity(i)
                                    }) { Text("Putar") }
                                    if (isStream(url)) Text("Streaming: hanya bisa diputar", Modifier.padding(12.dp))
                                    else TextButton({ vm.download(url, vm.headers(tab, url)) }) { Text("Unduh") }
                                }
                            }
                        }
                    }
                    tab.home -> Home(store, tab.incognito, ::open)
                    else -> key(tab.id, tab.generation) {
                        AndroidView(
                            factory = { (tab.web ?: vm.createWeb(tab)).also { (it.parent as? ViewGroup)?.removeView(it) } },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            vm.barVisible || panel != null || tab.home, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it }, exit = slideOutVertically { it }
        ) {
            NavBar(haze, store.blur, vm.tabs.size, listOf(
                Action("Kembali", Icons.AutoMirrored.Filled.ArrowBack, enabled = panel != null || (!tab.home && tab.canBack)) {
                    if (panel != null) panel = null else tab.web?.goBack()
                },
                Action("Beranda", Icons.Default.Home, on = panel == null && tab.home) { panel = null; tab.home = true },
                Action("Bookmark", Icons.Default.Star, on = panel == "marks") { show("marks") },
                Action("Tab", null, on = panel == "tabs") { show("tabs") },
                Action("Menu", Icons.Default.Menu, on = menu) { menu = true }
            ))
        }
    }
    if (menu) {
        fun toggled() { store.save(); vm.tabs.forEach { t -> t.web?.let(vm::applySettings) }; tab.web?.reload() }
        val page = if (tab.home) emptyList() else {
            val saved = store.marks.any { it.url == tab.url }
            listOf(
                Action("Maju", Icons.AutoMirrored.Filled.ArrowForward) { tab.web?.goForward() },
                Action(if (saved) "Tersimpan" else "Simpan", if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, on = saved) {
                    if (saved) store.marks.removeAll { it.url == tab.url } else store.marks.add(Page(tab.url, tab.title))
                    store.save()
                },
                Action("Cari di halaman", Icons.Default.Search) { panel = null; find = "" },
                Action("Bagikan", Icons.Default.Share) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url)
                    context.startActivity(Intent.createChooser(send, null))
                }
            )
        }
        val private = if (!vm.privateSupported) emptyList() else
            listOf(Action("Tab privat", Icons.Default.Lock) { panel = null; vm.newTab(incognito = true) })
        MenuSheet(page + private + listOf(
            Action("Riwayat", Icons.Default.DateRange) { panel = "history" },
            Action("Unduhan", Icons.Default.KeyboardArrowDown) { panel = "downloads" },
            Action("Pengaturan", Icons.Default.Settings) { panel = "settings" },
            Action("Mode desktop", Icons.Default.Build, on = store.desktop) { store.desktop = !store.desktop; toggled() },
            Action("Blokir iklan", Icons.Default.Warning, on = store.ads) { store.ads = !store.ads; toggled() },
            Action("JavaScript", Icons.Default.Edit, on = store.js) { store.js = !store.js; toggled() },
            Action("Hapus data", Icons.Default.Delete) { confirmClear = true }
        )) { menu = false }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Hapus riwayat, cookie, dan cache?") },
        confirmButton = {
            TextButton({
                store.history.clear(); store.save()
                context.getSharedPreferences("positions", 0).edit().clear().apply()
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                vm.tabs.forEach { it.web?.clearCache(true); it.web?.clearHistory() }
                confirmClear = false
            }) { Text("Hapus") }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Batal") } }
    )
}
