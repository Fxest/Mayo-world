package world.mayo.browser

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class Glass(val alpha: Float, val radius: Float, val border: Float, val shine: Float, val tint: Int)

val presets = mapOf(
    "Default" to Glass(.8f, 24f, .12f, .08f, 0), "Clear" to Glass(.45f, 24f, .25f, .12f, 0),
    "Frosted" to Glass(.92f, 28f, .18f, .2f, 0), "Dark" to Glass(.9f, 20f, .08f, .03f, 1),
    "Ultra Transparent" to Glass(.15f, 24f, .2f, .05f, 0)
)
val LocalGlass = compositionLocalOf { presets.getValue("Default") }

@Composable
fun Modifier.glass(): Modifier {
    val g = LocalGlass.current
    val surface = MaterialTheme.colorScheme.surfaceVariant
    val base = if (g.tint == 0) surface else
        lerp(surface, listOf(Color.Black, Color(0xFFF6C945), Color(0xFFE53935))[g.tint - 1], .35f)
    val shape = RoundedCornerShape(g.radius.dp)
    return background(base.copy(alpha = g.alpha), shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = g.shine), Color.Transparent)), shape)
        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = g.border), shape)
}

@Composable
fun Chips(names: List<String>, selected: Int, pick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        names.forEachIndexed { i, n -> FilterChip(i == selected, { pick(i) }, { Text(n) }, Modifier.padding(end = 6.dp)) }
    }
}

@Composable
fun SettingsPanel(store: Store) {
    val g = store.glass
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Liquid Glass", fontSize = 22.sp)
        Chips(presets.keys.toList(), presets.values.indexOf(g)) { store.glass = presets.values.elementAt(it); store.save() }
        @Composable
        fun slide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, change: (Float) -> Glass) {
            Text(label)
            Slider(value, { store.glass = change(it) }, valueRange = range, onValueChangeFinished = { store.save() })
        }
        slide("Opasitas", g.alpha, .1f..1f) { g.copy(alpha = it) }
        slide("Sudut", g.radius, 0f..36f) { g.copy(radius = it) }
        slide("Garis tepi", g.border, 0f..(.5f)) { g.copy(border = it) }
        slide("Kilau", g.shine, 0f..(.4f)) { g.copy(shine = it) }
        Text("Blur navigasi")
        Chips(listOf("Aktif", "Mati"), if (store.blur) 0 else 1) { store.blur = it == 0; store.save() }
        Text("Warna kaca")
        Chips(listOf("Netral", "Gelap", "Mayo", "Merah"), g.tint) { store.glass = g.copy(tint = it); store.save() }
        Spacer(Modifier.height(16.dp))
        Text("Mesin pencari", fontSize = 22.sp)
        Chips(engines.map { it.first }, store.engine) {
            store.engine = it; UrlInput.search = engines[it].second; store.save()
        }
        Spacer(Modifier.height(120.dp))
    }
}
