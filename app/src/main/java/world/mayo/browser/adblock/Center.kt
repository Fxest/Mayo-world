package world.mayo.browser.adblock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import world.mayo.browser.Store
import world.mayo.browser.glass

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(bottom = 10.dp).fillMaxWidth().glass().padding(14.dp), content = content)

@Composable
private fun Flip(title: String, sub: String, on: Boolean, enabled: Boolean = true, change: () -> Unit) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title)
            Text(sub, fontSize = 12.sp)
        }
        Switch(on, { change() }, enabled = enabled)
    }
}

/** [host] is the page behind this screen, or null on the home page. */
@Composable
fun AdBlockCenter(
    a: AdBlocker, filters: FilterManager, store: Store, host: String?,
    reload: () -> Unit, openFilters: () -> Unit, openLog: () -> Unit, pick: () -> Unit
) {
    var today by remember { mutableIntStateOf(a.today()) }
    var rules by remember { mutableIntStateOf(a.ruleCount()) }
    var sites by remember { mutableStateOf(a.sites) }
    var domains by remember { mutableStateOf(a.domains) }
    var domain by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { delay(1000); today = a.today(); rules = a.ruleCount() } }
    fun changed() { sites = a.sites; domains = a.domains; reload() }
    fun saved() { store.save(); reload() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("AdBlock Center", Modifier.padding(bottom = 10.dp), fontSize = 22.sp)
        Card {
            Text("$today", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("diblokir hari ini (tab privat tidak dihitung)", fontSize = 12.sp)
            Text("$rules aturan aktif · ${filters.lists.count { it.on }} daftar filter", fontSize = 12.sp)
        }
        Card {
            Flip("Blokir iklan", "Sakelar utama", store.ads) { store.ads = !store.ads; saved() }
            if (host != null) Flip("Aktif di $host", "Matikan kalau situs ini rusak", store.ads && !a.isAllowed(host), store.ads) {
                a.toggleSite(host); changed()
            }
            Flip("Sembunyikan elemen", "Hilangkan kotak bekas iklan", store.cosmetic, store.ads) { store.cosmetic = !store.cosmetic; saved() }
            Flip("Blokir popup & pengalihan", "Matikan jika login popup gagal", store.popups, store.ads) { store.popups = !store.popups; saved() }
            Flip("Blokir pihak ketiga (ketat)", "Bisa merusak sebagian situs", store.strict, store.ads) { store.strict = !store.strict; saved() }
            Flip("Mode anti-deteksi", "Isi kosong, bukan 204", store.shell, store.ads) { store.shell = !store.shell; saved() }
        }
        Card {
            val dated = filters.lists.filter { it.on && it.updated > 0 }
            val failed = filters.lists.count { it.on && it.error.isNotEmpty() }
            Text(if (filters.busy) "Memperbarui filter…" else "${dated.size} daftar terunduh" + if (failed > 0) ", $failed gagal" else "")
            if (filters.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row {
                TextButton({ filters.update() }, enabled = !filters.busy) { Text("Update sekarang") }
                TextButton(openFilters) { Text("Kelola filter") }
            }
            Row {
                TextButton(openLog) { Text("Log & penguji") }
                if (host != null) TextButton(pick, enabled = store.ads) { Text("Pilih elemen") }
            }
        }
        Card {
            Text("Daftar putih")
            OutlinedTextField(domain, { domain = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Domain, mis. contoh.com") })
            TextButton({
                val value = hostOf("https://" + domain.trim().substringAfter("://"))
                if ('.' in value) { a.allowDomain(value); domain = ""; changed() }
            }) { Text("Izinkan domain") }
            sites.forEach { s -> TextButton({ a.toggleSite(s); changed() }) { Text("✕ situs $s") } }
            domains.forEach { d -> TextButton({ a.disallowDomain(d); changed() }) { Text("✕ domain $d") } }
        }
        Spacer(Modifier.height(120.dp))
    }
}
