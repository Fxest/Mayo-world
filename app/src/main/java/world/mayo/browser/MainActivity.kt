package world.mayo.browser

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import android.app.Activity
import android.widget.Toast
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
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
        setContent { Root(vm, window) }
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
    var full by remember { mutableStateOf(false) }
    val activity = LocalView.current.context as Activity
    LaunchedEffect(full, store.statusBar) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (full) bars.hide(WindowInsetsCompat.Type.systemBars()) else {
            bars.show(WindowInsetsCompat.Type.systemBars())
            if (!store.statusBar) bars.hide(WindowInsetsCompat.Type.statusBars())
        }
    }
    var confirmClear by remember { mutableStateOf(false) }
    var text by remember(tab.id, tab.url) { mutableStateOf(tab.url) }
    fun open(input: String) { focus.clearFocus(); panel = null; vm.barVisible = true; tab.load(input) }
    fun closeFind() { tab.web?.clearMatches(); find = null }
    fun show(name: String) {
        if (name == "tabs" && panel == null && !tab.home) tab.preview = tab.web?.snapshot(.35f)
        panel = if (panel == name) null else name
    }
    LaunchedEffect(tab.id) { vm.barVisible = true; find = null; vm.scrolled = (tab.web?.scrollY ?: 0) > 0 }

    BackHandler(full || vm.fullscreen != null || panel != null || find != null || (!tab.home && tab.canBack)) {
        when {
            vm.fullscreen != null -> vm.exitFullscreen()
            panel != null -> panel = null
            full -> full = false
            find != null -> closeFind()
            else -> tab.web?.goBack()
        }
    }

    // Never blur over the WebView: re-rendering it every scroll frame flickers.
    val onWeb = !tab.home && panel == null
    val appear = remember { Animatable(1f) }
    LaunchedEffect(panel) {
        vm.tabs.forEach { t -> t.web?.let(vm::applySettings) }
        if (panel != null && store.anim) { appear.snapTo(0f); appear.animateTo(1f) } else appear.snapTo(1f)
    }

    BackHandler(vm.isPicking) { vm.finishPicker(false) }
    vm.picked?.let { selector ->
        AlertDialog(
            onDismissRequest = { vm.finishPicker(false) },
            title = { Text("Sembunyikan elemen ini?") },
            text = { Text(selector, maxLines = 5) },
            confirmButton = { TextButton({ vm.finishPicker(true) }) { Text("Sembunyikan") } },
            dismissButton = { TextButton({ vm.finishPicker(false) }) { Text("Batal") } }
        )
    }
    val player = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        vm.finishNative(result.data?.getLongExtra("position", 0) ?: 0, result.data?.getBooleanExtra("failed", false) ?: false)
    }
    LaunchedEffect(vm.nativeRequest) {
        val r = vm.nativeRequest ?: return@LaunchedEffect
        val intent = Intent(context, PlayerActivity::class.java).putExtra("url", r.url).putExtra("title", r.title)
            .putExtra("private", r.incognito).putExtra("handoff", true).putExtra("start", (r.seconds * 1000).toLong())
        r.headers.forEach { (k, v) -> intent.putExtra(k, v) }
        runCatching { player.launch(intent) }.onFailure { vm.finishNative(0, true) }
    }
    LaunchedEffect(vm.videoRequest) { if (vm.videoRequest > 0) panel = "videos" }
    var typing by remember { mutableStateOf(false) }
    var barPx by remember { mutableIntStateOf(0) }
    val onPage = !tab.home && panel == null && !full
    val barShown = onPage && (vm.barVisible || typing || find != null)
    val shift by animateIntAsState(if (barShown) barPx else 0, label = "bar")

    // Status bar takes the colour of the page being shown.
    val pageColor = tab.color.takeIf { onPage }
    val lightBars = (pageColor ?: MaterialTheme.colorScheme.background).luminance() > .5f
    LaunchedEffect(lightBars, store.theme) {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightStatusBars = lightBars
    }
    pageColor?.let { Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(it)) }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .background(Brush.linearGradient(listOf(Color(0x33F6C945), Color(0x18E53935), Color.Transparent)))
        ) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
              Box(Modifier.fillMaxSize().padding(bottom = if (store.floating) 0.dp else 70.dp)
                  .then(if (onWeb) Modifier else Modifier.hazeSource(haze)).background(MaterialTheme.colorScheme.background)
                  .then(if (panel != null) Modifier.graphicsLayer { alpha = appear.value; translationY = (1 - appear.value) * 80f } else Modifier)) {
                val pad = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp)
                when {
                    panel == "tabs" && !store.tabList -> TabCards(vm) { panel = null }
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
                    panel == "settings" -> SettingsHub(store, { panel = "filters" }, { panel = "blocklog" }) { panel = "center" }
                    panel == "center" -> world.mayo.browser.adblock.AdBlockCenter(
                        vm.adblock, vm.filters, store,
                        if (tab.home) null else world.mayo.browser.adblock.hostOf(tab.url).removePrefix("www."),
                        { tab.web?.let(vm::applySettings); tab.web?.reload() }, { panel = "filters" }, { panel = "blocklog" },
                        { panel = null; vm.startPicker() })
                    panel == "blocklog" -> world.mayo.browser.adblock.LogScreen(vm.adblock) { tab.web?.reload() }
                    panel == "filters" -> world.mayo.browser.adblock.FilterScreen(vm.filters)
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
                    tab.home -> UcHome(store, tab.incognito, ::open, { panel = it },
                        if (vm.privateSupported) ({ vm.newTab(incognito = true) }) else null)
                    else -> key(tab.id, tab.generation) {
                        AndroidView(
                            factory = { (tab.web ?: vm.createWeb(tab)).also { (it.parent as? ViewGroup)?.removeView(it) } },
                            // Moved, not resized, so the page never reflows while the bar hides.
                            modifier = Modifier.fillMaxSize().offset { IntOffset(0, shift) }
                        )
                    }
                }
            }
              Overlays(haze, store, panel != "tabs" && panel != null,
                  panel != "tabs" && !full && (vm.barVisible || panel != null || tab.home), onWeb, vm.tabs.size, listOf(
                Action("Kembali", Icons.AutoMirrored.Filled.ArrowBack, enabled = panel != null || (!tab.home && tab.canBack)) {
                    if (panel != null) panel = null else tab.web?.goBack()
                },
                Action("Maju", Icons.AutoMirrored.Filled.ArrowForward, enabled = panel == null && !tab.home && tab.canForward) { tab.web?.goForward() },
                Action("Menu", Icons.Default.Menu, on = menu) { menu = true },
                Action("Tab", null, on = tab.incognito) { show("tabs") },
                Action("Beranda", Icons.Default.Home, on = panel == null && tab.home) { panel = null; tab.home = true }
            ))
            }
        }
        AnimatedVisibility(
            barShown, Modifier.align(Alignment.TopCenter).clipToBounds(),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()
        ) {
            Column(Modifier.onSizeChanged { barPx = it.height }) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().glass().padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (tab.url.startsWith("https")) Icons.Default.Lock else Icons.Default.Info, null, Modifier.size(16.dp))
                    Field(text, { text = it }, "Cari atau ketik alamat", { open(text) }, Modifier.weight(1f).padding(horizontal = 10.dp).onFocusChanged { typing = it.isFocused })
                    if (tab.videos.isNotEmpty()) TextButton({ panel = "videos" }) { Text("▶ ${tab.videos.size}") }
                    IconButton({ if (tab.progress < 100) tab.web?.stopLoading() else tab.web?.reload() }) {
                        Icon(if (tab.progress < 100) Icons.Default.Close else Icons.Default.Refresh, "Muat ulang")
                    }
                }
                find?.let { q ->
                    Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth().glass().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field(q, { find = it; tab.web?.findAllAsync(it) }, "Cari di halaman", { tab.web?.findNext(true) }, Modifier.weight(1f))
                        TextButton({ tab.web?.findNext(true) }) { Text("↓") }
                        TextButton({ closeFind() }) { Text("✕") }
                    }
                }
                if (tab.progress < 100)
                    LinearProgressIndicator(progress = { tab.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                        }
        }
        if (!tab.home && panel == null && !full && tab.videos.isNotEmpty())
            FloatingActionButton({ panel = "videos" }, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 100.dp),
                shape = CircleShape) { Icon(Icons.Default.PlayArrow, "Video terdeteksi") }
        if (menu) {
            fun toggled() { store.save(); vm.tabs.forEach { t -> t.web?.let(vm::applySettings) }; tab.web?.reload() }
            fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
            val web = !tab.home && panel == null
            val saved = store.marks.any { it.url == tab.url }
            val dark = MaterialTheme.colorScheme.background.luminance() < .5f
            val main = listOfNotNull(
                Action("Bookmark", Icons.Default.Star) { panel = "marks" },
                Action("Riwayat", Icons.Default.DateRange) { panel = "history" },
                Action("Unduhan", Icons.Default.KeyboardArrowDown) { panel = "downloads" },
                if (vm.privateSupported) Action("Tab privat", Icons.Default.Lock) { panel = null; vm.newTab(incognito = true) } else null
            )
            val page = listOf(
                Action("Simpan", if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, on = saved && web, enabled = web) {
                    if (saved) store.marks.removeAll { it.url == tab.url } else store.marks.add(Page(tab.url, tab.title))
                    store.save()
                },
                Action("Malam", Icons.Default.Face, on = dark) { store.theme = if (dark) 1 else 0 },
                Action("Muat ulang", Icons.Default.Refresh, enabled = web) { tab.web?.reload() },
                Action("Bagikan", Icons.Default.Share, enabled = web) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url)
                    activity.startActivity(Intent.createChooser(send, null))
                },
                Action("Desktop", Icons.Default.AccountBox, on = store.desktop) { store.desktop = !store.desktop; toggled() }
            )
            val tools = listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 29) Action("Screenshot", Icons.Default.AddCircle, enabled = web) {
                    val shot = tab.web?.snapshot(1f)
                    toast(if (shot != null && activity.saveShot(shot)) "Tersimpan di Galeri" else "Gagal menyimpan")
                } else null,
                Action("Salin tautan", Icons.Default.Create, enabled = web) {
                    activity.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("url", tab.url))
                },
                Action("Terjemahkan", Icons.Default.Info, enabled = web) {
                    open("https://translate.google.com/translate?sl=auto&tl=id&u=" + android.net.Uri.encode(tab.url))
                },
                Action("Cari di halaman", Icons.Default.Search, enabled = web) { find = "" },
                Action("Layar penuh", Icons.Default.PlayArrow) { full = true; toast("Tekan kembali untuk keluar") },
                Action("Blokir iklan", Icons.Default.Warning, on = store.ads) { store.ads = !store.ads; toggled() },
                Action("AdBlock situs ini", Icons.Default.Check, enabled = web && store.ads,
                    on = web && !vm.adblock.isAllowed(world.mayo.browser.adblock.hostOf(tab.url))) {
                    vm.adblock.toggleSite(world.mayo.browser.adblock.hostOf(tab.url)); tab.web?.reload()
                },
                Action("Pilih elemen", Icons.Default.Clear, enabled = web && store.ads) { vm.startPicker() },
                Action("Batalkan sembunyi", Icons.Default.Refresh, enabled = vm.lastRule != null) { vm.undoRule() },
                Action("AdBlock Center", Icons.Default.Info) { panel = "center" },
                Action("JavaScript", Icons.Default.Edit, on = store.js) { store.js = !store.js; toggled() },
                Action("Hapus data", Icons.Default.Delete) { confirmClear = true }
            )
            GlassMenu(haze, store.blur && !onWeb, main, page, tools, { panel = "settings" },
                { vm.saveSession(); activity.finishAndRemoveTask() }) { menu = false }
        }
    }
    vm.pending?.let { p ->
        var name by remember(p) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { vm.pending = null }, title = { Text("Unduh file") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ vm.pending = null; p.start(name) }) { Text("Unduh") } },
            dismissButton = { TextButton({ vm.pending = null }) { Text("Batal") } }
        )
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
