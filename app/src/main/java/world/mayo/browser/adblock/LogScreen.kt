package world.mayo.browser.adblock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import world.mayo.browser.glass

@Composable
fun LogScreen(a: AdBlocker, reload: () -> Unit) {
    var entries by remember { mutableStateOf(a.entries()) }
    var domains by remember { mutableStateOf(a.domains) }
    var sites by remember { mutableStateOf(a.sites) }
    var testUrl by remember { mutableStateOf("") }
    var testPage by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { delay(1000); entries = a.entries() } }
    fun changed() { domains = a.domains; sites = a.sites; reload() }
    LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp)) {
        item {
            Text("Log pemblokiran", fontSize = 22.sp)
            Text("${entries.size} terakhir. Hanya di memori, hilang saat app ditutup. Tab privat tidak dicatat.", fontSize = 12.sp)
            TextButton({ a.clearLog(); entries = emptyList() }) { Text("Bersihkan log") }
        }
        item {
            Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().glass().padding(12.dp)) {
                Text("Penguji aturan")
                OutlinedTextField(testUrl, { testUrl = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("URL request") })
                OutlinedTextField(testPage, { testPage = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Situs, mis. contoh.com") })
                TextButton({ result = a.test(testUrl, testPage) }) { Text("Uji") }
                if (result.isNotEmpty()) Text(result, fontSize = 12.sp)
            }
        }
        if (domains.isNotEmpty() || sites.isNotEmpty()) item { Text("Pengecualian (ketuk untuk hapus)") }
        items(domains.toList()) { d -> TextButton({ a.disallowDomain(d); changed() }) { Text("✕ domain $d") } }
        items(sites.toList()) { s -> TextButton({ a.toggleSite(s); changed() }) { Text("✕ situs $s") } }
        items(entries) { e ->
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(12.dp)) {
                Text(hostOf(e.url))
                Text(e.url, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("di ${e.page} · ${e.reason}", fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val host = hostOf(e.url)
                if (host in domains) Text("Diizinkan", fontSize = 12.sp)
                else TextButton({ a.allowDomain(host); changed() }) { Text("Izinkan domain ini") }
            }
        }
    }
}
