package world.mayo.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*

val darkMayo = darkColorScheme(primary = Color(0xFFF6C945), onPrimary = Color.Black, background = Color(0xFF0D0C0A),
    surface = Color(0xFF0D0C0A), surfaceVariant = Color(0xFF242119), secondaryContainer = Color(0xFF3A3420))
val lightMayo = lightColorScheme(primary = Color(0xFF8A6D00), background = Color(0xFFFBF7EC),
    surface = Color(0xFFFBF7EC), surfaceVariant = Color(0xFFEFE8D4), secondaryContainer = Color(0xFFF6E3A1))

class Action(val label: String, val icon: ImageVector?, val on: Boolean = false, val enabled: Boolean = true, val run: () -> Unit)

private fun host(url: String) = Uri.parse(url).host?.removePrefix("www.") ?: url

/** Floating pill with a blurred backdrop. An action without an icon draws the tab counter. */
@Composable
fun NavBar(haze: HazeState, blur: Boolean, floating: Boolean, tabCount: Int, items: List<Action>) {
    val g = LocalGlass.current
    val colors = MaterialTheme.colorScheme
    val base = if (g.tint == 0) colors.surfaceVariant else
        lerp(colors.surfaceVariant, listOf(Color.Black, Color(0xFFF6C945), Color(0xFFE53935))[g.tint - 1], .35f)
    val buzz = haptic()
    val shape = if (floating) CircleShape else RectangleShape
    Row(
        Modifier.padding(horizontal = if (floating) 16.dp else 0.dp, vertical = if (floating) 10.dp else 0.dp).fillMaxWidth().clip(shape)
            .then(if (!blur) Modifier.background(base.copy(alpha = g.alpha.coerceAtLeast(.85f))) else Modifier.hazeEffect(haze) {
                blurEnabled = blur
                blurRadius = 24.dp
                backgroundColor = colors.background
                tints = listOf(HazeTint(base.copy(alpha = g.alpha * .65f)))
            })
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = g.shine), Color.Transparent)))
            .border(1.dp, colors.onSurface.copy(alpha = g.border), shape).padding(6.dp)
    ) {
        items.forEach { item ->
            val tint = (if (item.on) colors.primary else colors.onSurface).copy(alpha = if (item.enabled) 1f else .35f)
            Column(
                Modifier.weight(1f).bounce().clip(CircleShape)
                    .background(if (item.on) colors.onSurface.copy(alpha = .12f) else Color.Transparent)
                    .clickable(enabled = item.enabled, onClick = { buzz(); item.run() }).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (item.icon != null) Icon(item.icon, null, tint = tint)
                else Box(Modifier.size(24.dp).border(2.dp, tint, RoundedCornerShape(6.dp)), Alignment.Center) {
                    Text("$tabCount", color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Text(item.label, color = tint, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, onGo: () -> Unit, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    BasicTextField(
        value, onChange, modifier, singleLine = true,
        textStyle = TextStyle(color = ink, fontSize = 15.sp), cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) Text(hint, color = ink.copy(alpha = .55f), fontSize = 15.sp)
                field()
            }
        }
    )
}

@Composable
fun Letter(text: String, size: Int) {
    Box(Modifier.size(size.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(18.dp)), Alignment.Center) {
        Text(text.take(1).uppercase(), fontSize = (size / 2.4f).sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun Entry(title: String, url: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().clickable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Letter(host(url).ifEmpty { title }, 40)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
        }
        IconButton(onRemove) { Icon(Icons.Default.Close, "Hapus") }
    }
}

private data class Download(val id: Long, val title: String, val status: Int, val done: Long, val total: Long, val speed: Long)

@Composable
fun Downloads(context: Context) {
    val manager = context.getSystemService(DownloadManager::class.java)
    var rows by remember { mutableStateOf(emptyList<Download>()) }
    var armed by remember { mutableStateOf(-1L) }
    LaunchedEffect(Unit) {
        val last = mutableMapOf<Long, Long>()
        while (true) {
            rows = withContext(Dispatchers.IO) {
                manager.query(DownloadManager.Query())?.use { c ->
                    fun long(k: String) = c.getLong(c.getColumnIndexOrThrow(k))
                    buildList {
                        while (c.moveToNext()) {
                            val id = long(DownloadManager.COLUMN_ID)
                            val done = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            add(Download(id, c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)).orEmpty(),
                                long(DownloadManager.COLUMN_STATUS).toInt(), done,
                                long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES), done - (last.put(id, done) ?: done)))
                        }
                    }.sortedByDescending { it.id }
                } ?: emptyList()
            }
            delay(1000)
        }
    }
    fun mb(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)
    LazyColumn(contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 120.dp)) {
        item { Text(if (rows.isEmpty()) "Belum ada unduhan" else "Unduhan", Modifier.padding(bottom = 12.dp), fontSize = 22.sp) }
        items(rows, key = { it.id }) { d ->
            val finished = d.status == DownloadManager.STATUS_SUCCESSFUL
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(14.dp)) {
                Text(d.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val state = when (d.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> "Selesai · ${mb(d.done)}"
                    DownloadManager.STATUS_FAILED -> "Gagal"
                    DownloadManager.STATUS_RUNNING -> mb(d.done) + (if (d.total > 0) " / ${mb(d.total)}" else "") + " · ${mb(d.speed)}/s"
                    else -> "Menunggu"
                }
                Text(state, fontSize = 12.sp)
                if (!finished && d.total > 0)
                    LinearProgressIndicator(progress = { d.done.toFloat() / d.total }, modifier = Modifier.fillMaxWidth())
                Row {
                    if (finished) TextButton({
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW)
                                .setDataAndType(manager.getUriForDownloadedFile(d.id), manager.getMimeTypeForDownloadedFile(d.id))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }
                    }) { Text("Buka") }
                    // remove() also deletes the file, so it takes two taps.
                    TextButton({ if (armed == d.id) manager.remove(d.id) else armed = d.id }) {
                        Text(if (armed == d.id) "Yakin hapus?" else if (finished) "Hapus file" else "Batalkan")
                    }
                }
            }
        }
    }
}
