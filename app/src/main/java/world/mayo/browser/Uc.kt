package world.mayo.browser

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.MediaStore
import android.webkit.WebView
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.*

fun WebView.snapshot(scale: Float): Bitmap? = if (width == 0 || height == 0) null else
    Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.RGB_565).also {
        val c = Canvas(it)
        c.scale(scale, scale)
        c.translate(-scrollX.toFloat(), -scrollY.toFloat())
        draw(c)
    }

fun Context.saveShot(image: Bitmap): Boolean = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "mayo_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
    }
    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
    contentResolver.openOutputStream(uri)!!.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
}.isSuccess

@Composable
private fun Grid(items: List<Action>, columns: Int, icon: @Composable (Int, Action) -> Unit) {
    val buzz = haptic()
    items.chunked(columns).forEachIndexed { r, row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
            row.forEachIndexed { i, a ->
                Column(Modifier.weight(1f).bounce().alpha(if (a.enabled) 1f else .35f).clickable(enabled = a.enabled) { buzz(); a.run() },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    icon(r * columns + i, a)
                    Text(a.label, Modifier.padding(top = 6.dp), fontSize = 12.sp, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun UcHome(store: Store, incognito: Boolean, open: (String) -> Unit, show: (String) -> Unit, privateTab: (() -> Unit)?) {
    var query by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val sites = listOf("Google" to "google.com", "YouTube" to "youtube.com", "Wikipedia" to "wikipedia.org", "GitHub" to "github.com")
        .map { Page("https://${it.second}", it.first) } + store.marks
    Column(
        Modifier.fillMaxSize().background(if (incognito) Color(0x338A5CFF) else Color.Transparent)
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Mayo Browser", Modifier.padding(top = 72.dp, bottom = 32.dp), fontSize = 38.sp, color = colors.onBackground.copy(alpha = .8f))
        Row(Modifier.fillMaxWidth().glass().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(colors.primary, CircleShape).clickable {
                store.engine = (store.engine + 1) % engines.size
                UrlInput.search = engines[store.engine].second
                store.save()
            }, Alignment.Center) { Text(engines[store.engine].first.take(1), color = colors.onPrimary, fontWeight = FontWeight.Bold) }
            Field(query, { query = it }, "Cari atau ketik alamat", { open(query) }, Modifier.weight(1f).padding(horizontal = 12.dp))
        }
        Spacer(Modifier.height(28.dp))
        Grid(listOfNotNull(
            Action("Riwayat", Icons.Default.DateRange) { show("history") },
            Action("Bookmark", Icons.Default.Star) { show("marks") },
            Action("Unduhan", Icons.Default.KeyboardArrowDown) { show("downloads") },
            privateTab?.let { Action("Privat", Icons.Default.Lock, run = it) }
        ), 4) { _, a -> Icon(a.icon!!, null, Modifier.size(32.dp)) }
        Grid(sites.map { Action(it.title, null) { open(it.url) } }, 5) { _, a -> Letter(a.label, 52) }
        if (incognito) Column(Modifier.fillMaxWidth().glass().padding(18.dp)) {
            Text("Mode privat aktif", fontSize = 16.sp)
            Text("Riwayat tidak dicatat. File unduhan dan bookmark tetap disimpan, dan alamat IP kamu tidak disembunyikan.",
                fontSize = 12.sp, color = colors.onSurface.copy(alpha = .65f))
        }
        Spacer(Modifier.height(130.dp))
    }
}

@Composable
fun BoxScope.GlassMenu(haze: HazeState, blur: Boolean, main: List<Action>, page: List<Action>, tools: List<Action>,
                       settings: () -> Unit, exit: () -> Unit, dismiss: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    fun closing(list: List<Action>) = list.map { a -> Action(a.label, a.icon, a.on, a.enabled) { dismiss(); a.run() } }
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .45f)).clickable(onClick = dismiss))
    Column(
        Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().clip(shape)
            .then(if (!blur) Modifier.background(colors.surfaceVariant.copy(alpha = .97f)) else Modifier.hazeEffect(haze) {
                blurEnabled = blur
                blurRadius = 30.dp
                backgroundColor = colors.background
                tints = listOf(HazeTint(colors.surfaceVariant.copy(alpha = .72f)))
            })
            .border(1.dp, colors.onSurface.copy(alpha = .16f), shape)
            .pointerInput(Unit) { detectTapGestures { } }.padding(horizontal = 8.dp, vertical = 18.dp)
    ) {
        val circles = listOf(0xFF12B89A, 0xFFE8A900, 0xFF4A8CFF, 0xFF8A5CFF, 0xFFFF8A30)
        if (more) Grid(closing(tools), 5) { _, a -> Icon(a.icon!!, null, Modifier.size(28.dp), if (a.on) colors.primary else colors.onSurface) }
        else {
            Grid(closing(main) + Action("Alat lain", Icons.Default.Build) { more = true }, 5) { i, a ->
                Box(Modifier.size(50.dp).background(Color(circles[i % 5]), CircleShape), Alignment.Center) { Icon(a.icon!!, null, tint = Color.White) }
            }
            Grid(closing(page), 5) { _, a -> Icon(a.icon!!, null, Modifier.size(28.dp), if (a.on) colors.primary else colors.onSurface) }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            IconButton({ dismiss(); settings() }) { Icon(Icons.Default.Settings, "Pengaturan") }
            IconButton({ if (more) more = false else dismiss() }) { Icon(Icons.Default.KeyboardArrowDown, "Tutup menu") }
            IconButton(exit) { Icon(Icons.Default.ExitToApp, "Keluar") }
        }
    }
}

@Composable
fun TabCards(vm: BrowserViewModel, done: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var armed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton({ if (armed) { vm.tabs.toList().forEach(vm::close); done() } else armed = true }, Modifier.align(Alignment.End)) {
            Text(if (armed) "Yakin tutup semua?" else "Tutup semua")
        }
        if (vm.current.incognito) Text("Mode privat aktif", fontSize = 18.sp)
        LazyRow(Modifier.weight(1f), rememberLazyListState(vm.tabs.indexOf(vm.current).coerceAtLeast(0)),
            PaddingValues(horizontal = 56.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(vm.tabs, key = { it.id }) { t ->
                Column(Modifier.width(240.dp).fillMaxHeight()) {
                    Text((if (t.incognito) "Privat · " else "") + (if (t.home) "Beranda" else t.title), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = if (t == vm.current) colors.primary else colors.onSurface)
                    Box(Modifier.padding(top = 8.dp).weight(1f).fillMaxWidth().glass().clip(RoundedCornerShape(20.dp))
                        .clickable { vm.select(t); done() }) {
                        val image = t.preview
                        if (image != null && !t.home) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(),
                            alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
                        else Text(if (t.home) "Mayo Browser" else t.url, Modifier.align(Alignment.Center).padding(16.dp))
                        FilledTonalIconButton({ vm.close(t) }, Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                            Icon(Icons.Default.Close, "Tutup tab")
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton({ vm.newTab(incognito = true); done() }, enabled = vm.privateSupported) { Icon(Icons.Default.Lock, "Tab privat") }
            FilledIconButton({ vm.newTab(); done() }, Modifier.size(60.dp)) { Icon(Icons.Default.Add, "Tab baru") }
            IconButton(done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
        }
    }
}
