package world.mayo.browser.adblock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import world.mayo.browser.glass

@Composable
fun FilterScreen(m: FilterManager) {
    var url by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var rules by remember { mutableStateOf(m.manual) }
    var doomed by remember { mutableStateOf<FilterList?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp)) {
        item {
            Text("Filter AdBlock", fontSize = 22.sp)
            Text("Aturan jaringan dari filter aktif dipakai untuk memblokir. Penyembunyian elemen menyusul di Fase 5.", fontSize = 13.sp)
            Button({ m.update() }, Modifier.padding(vertical = 8.dp), enabled = !m.busy) {
                Text(if (m.busy) "Memperbarui…" else "Update semua")
            }
            if (m.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
        items(m.lists, key = { it.id }) { l ->
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.name, Modifier.weight(1f))
                    Switch(l.on, { m.toggle(l) })
                }
                val date = if (l.updated == 0L) "Belum diunduh"
                    else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(l.updated)) + " · ${l.rules} aturan"
                Text(listOf(if (l.version.isEmpty()) "" else "v${l.version}", date).filter { it.isNotEmpty() }.joinToString(" · "), fontSize = 12.sp)
                Text(l.url, fontSize = 11.sp, maxLines = 1)
                if (l.error.isNotEmpty()) Text(l.error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                if (l.custom) TextButton({ doomed = l }) { Text("Hapus") }
            }
        }
        item {
            OutlinedTextField(url, { url = it; wrong = false }, Modifier.fillMaxWidth(), singleLine = true, isError = wrong,
                label = { Text("Impor filter dari URL https (.txt)") })
            TextButton({ if (m.add(url)) url = "" else wrong = true }, enabled = !m.busy) { Text("Tambahkan") }
            OutlinedTextField(rules, { rules = it }, Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 4, maxLines = 10,
                label = { Text("Aturan manual, satu per baris") })
            TextButton({ m.saveManual(rules) }) { Text("Simpan aturan") }
            if (m.manualInfo.isNotEmpty()) Text(m.manualInfo, fontSize = 12.sp)
        }
    }
    doomed?.let { l ->
        AlertDialog(
            onDismissRequest = { doomed = null },
            title = { Text("Hapus ${l.name}?") },
            confirmButton = { TextButton({ m.remove(l); doomed = null }) { Text("Hapus") } },
            dismissButton = { TextButton({ doomed = null }) { Text("Batal") } }
        )
    }
}
