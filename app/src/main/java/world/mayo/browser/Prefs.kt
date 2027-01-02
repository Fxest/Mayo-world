package world.mayo.browser

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalAnim = compositionLocalOf { true }

/** Springy press feedback that doesn't consume the click. */
@Composable
fun Modifier.bounce(): Modifier {
    var down by remember { mutableStateOf(false) }
    val size by animateFloatAsState(if (down && LocalAnim.current) .9f else 1f, spring(.4f, Spring.StiffnessMedium))
    return graphicsLayer { scaleX = size; scaleY = size }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            down = true
            waitForUpOrCancellation()
            down = false
        }
    }
}

@Composable
private fun Option(title: String, sub: String? = null, on: Boolean? = null, click: () -> Unit) {
    val buzz = haptic()
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().bounce().glass().clickable { buzz(); click() }.padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            sub?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f)) }
        }
        if (on == null) Icon(Icons.Default.KeyboardArrowRight, null) else Switch(on, null)
    }
}

@Composable
fun SettingsHub(s: Store, openFilters: () -> Unit, openLog: () -> Unit, openCenter: () -> Unit) {
    val context = LocalContext.current
    var page by remember { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val roles = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java) else null
    fun held() = Build.VERSION.SDK_INT >= 29 && roles?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
    var isDefault by remember { mutableStateOf(held()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isDefault = held() }
    BackHandler(page.isNotEmpty()) { page = "" }
    if (page == "Tema & tampilan") return SettingsPanel(s)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page.isNotEmpty()) IconButton({ page = "" }) { Icon(Icons.Default.ArrowBack, "Kembali") }
            Text(page.ifEmpty { "Pengaturan" }, fontSize = 22.sp)
        }
        when (page) {
            "Iklan" -> {
                Option("AdBlock Center", "Statistik, sakelar, dan daftar putih") { openCenter() }
                Option("Kelola filter", "EasyList, filter kustom, dan aturan manual") { openFilters() }
                Option("Blokir iklan", "Filter iklan dan pelacak", s.ads) { s.ads = !s.ads; s.save() }
                Option("Blokir popup & pengalihan", "Matikan jika login atau pembayaran lewat popup gagal", s.popups) { s.popups = !s.popups }
                Option("Log pemblokiran", "Lihat yang diblokir dan izinkan satu ketuk") { openLog() }
                Option("Blokir pihak ketiga (ketat)", "Script dan frame dari situs lain. Bisa merusak sebagian situs", s.strict) { s.strict = !s.strict }
                Option("Mode anti-deteksi", "Jawab iklan dengan isi kosong, bukan 204", s.shell) { s.shell = !s.shell }
                Option("Blokir lebih kuat", "Sembunyikan banner menempel dan tolak pengalihan iklan", s.strong) { s.strong = !s.strong }
            }
            "Penjelajahan" -> {
                var zoom by remember { mutableFloatStateOf(s.zoom) }
                Text("Ukuran teks halaman: ${zoom.toInt()}%")
                Slider(zoom, { zoom = it }, valueRange = 50f..200f, onValueChangeFinished = { s.zoom = zoom })
                Option("Gunakan native player", "Video MP4/WebM diputar di pemutar app", s.native) { s.native = !s.native }
                Option("Muat gambar", "Matikan untuk hemat data", s.images) { s.images = !s.images }
                Option("JavaScript", on = s.js) { s.js = !s.js; s.save() }
                Option("Cookie pihak ketiga", on = s.cookies3) { s.cookies3 = !s.cookies3 }
                Option("Mode desktop", on = s.desktop) { s.desktop = !s.desktop; s.save() }
                Option("Buka tab terakhir saat mulai", on = s.restore) { s.restore = !s.restore }
                Option("Tab sebagai daftar", "Matikan untuk tampilan kartu", s.tabList) { s.tabList = !s.tabList }
                Option("Tampilkan status bar", on = s.statusBar) { s.statusBar = !s.statusBar }
                Option("Animasi", on = s.anim) { s.anim = !s.anim }
            }
            "Unduhan" -> {
                Option("Tanya sebelum mengunduh", "Bisa ganti nama file", s.askDownload) { s.askDownload = !s.askDownload }
                Option("Hanya lewat Wi-Fi", on = s.wifiOnly) { s.wifiOnly = !s.wifiOnly }
                Option("Notifikasi saat selesai", on = s.notify) { s.notify = !s.notify }
                Option("Simpan di Download/Mayo", on = s.folder) { s.folder = !s.folder }
            }
            else -> {
                listOf("Iklan", "Penjelajahan", "Unduhan", "Tema & tampilan").forEach { name -> Option(name) { page = name } }
                Option("Mesin pencari", engines[s.engine].first) {
                    s.engine = (s.engine + 1) % engines.size
                    UrlInput.search = engines[s.engine].second
                    s.save()
                }
                Option("Jadikan browser default", on = isDefault) {
                    if (Build.VERSION.SDK_INT >= 29 && roles != null && !isDefault)
                        request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                    else context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }
                Option("Hapus rekaman", "Riwayat, cookie, cache") { clearing = true }
                Option("Tentang Mayo Browser", "Versi " + context.packageManager.getPackageInfo(context.packageName, 0).versionName) {}
                Option("Kembalikan ke default") { resetting = true }
            }
        }
        Spacer(Modifier.height(120.dp))
    }
    if (clearing) {
        val picks = remember { mutableStateListOf(true, true, true) }
        AlertDialog(
            onDismissRequest = { clearing = false }, title = { Text("Hapus rekaman") },
            text = {
                Column {
                    listOf("Riwayat", "Cookie & data situs", "Cache").forEachIndexed { i, n ->
                        Row(Modifier.fillMaxWidth().clickable { picks[i] = !picks[i] }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(picks[i], { picks[i] = it }); Text(n)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    if (picks[0]) {
                        s.history.clear(); s.save()
                        context.getSharedPreferences("positions", 0).edit().clear().apply()
                    }
                    if (picks[1]) { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData() }
                    if (picks[2]) WebView(context).apply { clearCache(true); destroy() }
                    clearing = false
                }) { Text("Hapus") }
            },
            dismissButton = { TextButton({ clearing = false }) { Text("Batal") } }
        )
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false }, title = { Text("Kembalikan semua pengaturan?") },
        confirmButton = { TextButton({ s.reset(); resetting = false }) { Text("Reset") } },
        dismissButton = { TextButton({ resetting = false }) { Text("Batal") } }
    )
}
