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

