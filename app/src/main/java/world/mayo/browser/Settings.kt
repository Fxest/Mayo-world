package world.mayo.browser

import androidx.compose.foundation.layout.ime

import android.content.*
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import dev.chrisbanes.haze.*
import kotlin.math.*
import kotlin.reflect.KProperty

class Pref<T>(private val p: SharedPreferences, private val key: String, start: T,
              private val write: SharedPreferences.Editor.(String, T) -> Unit) {
    private val state = mutableStateOf(start)
    operator fun getValue(owner: Any?, property: KProperty<*>): T = state.value
    operator fun setValue(owner: Any?, property: KProperty<*>, value: T) {
        state.value = value
        p.edit().apply { write(key, value) }.apply()
    }
}
fun SharedPreferences.int(k: String, d: Int) = Pref(this, k, getInt(k, d)) { n, v -> putInt(n, v) }
fun SharedPreferences.float(k: String, d: Float) = Pref(this, k, getFloat(k, d)) { n, v -> putFloat(n, v) }
fun SharedPreferences.bool(k: String, d: Boolean) = Pref(this, k, getBoolean(k, d)) { n, v -> putBoolean(n, v) }

private fun Context.display() = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

fun Window.applyRefresh(hz: Int) {
    val display = context.display()
    val mode = display.supportedModes.firstOrNull {
        it.physicalWidth == display.mode.physicalWidth && it.refreshRate.roundToInt() == hz
    }
    val id = mode?.modeId ?: 0
    if (attributes.preferredDisplayModeId != id) attributes = attributes.apply { preferredDisplayModeId = id }
}

private fun setIcon(context: Context, chosen: Int) {
    val names = listOf("IconDefault", "IconDark", "IconYellow")
    // Enable the new launcher entry before disabling the others.
    names.indices.sortedBy { it != chosen }.forEach {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, "world.mayo.browser.${names[it]}"),
            if (it == chosen) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}

val LocalHaptics = compositionLocalOf { true }

@Composable
fun haptic(): () -> Unit {
    val view = LocalView.current
    val on = LocalHaptics.current
    return { if (on) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
}

@Composable
fun Root(vm: BrowserViewModel, window: Window) {
    val s = vm.store
    val dark = when (s.theme) { 0 -> true; 1 -> false; else -> isSystemInDarkTheme() }
    val metrics = LocalContext.current.resources.displayMetrics
    val base = LocalDensity.current
    val density = if (s.autoScale) Density(min(metrics.widthPixels, metrics.heightPixels) / 392f, base.fontScale)
        else Density(base.density * s.scale, base.fontScale * s.font)
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        window.applyRefresh(s.hz)
    }
    LaunchedEffect(s.autoScale, s.font) { vm.tabs.forEach { t -> t.web?.let(vm::applySettings) } }
    MaterialTheme(if (dark) darkMayo else lightMayo) {
        Surface(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalGlass provides s.glass, LocalDensity provides density, LocalHaptics provides s.haptics, LocalAnim provides s.anim) {
                val family = listOf(FontFamily.Default, FontFamily.Serif, FontFamily.Monospace)[s.family]
                ProvideTextStyle(TextStyle(fontFamily = family)) { Browser(vm) }
            }
        }
    }
}

@Composable
fun BoxScope.Overlays(haze: HazeState, store: Store, edges: Boolean, visible: Boolean, web: Boolean, tabs: Int, actions: List<Action>) {
    val bg = MaterialTheme.colorScheme.background
    if (store.blur && store.progressive && edges) {
        listOf(Alignment.TopCenter to (1f to 0f), Alignment.BottomCenter to (0f to 1f)).forEach { (side, fade) ->
            Box(Modifier.align(side).fillMaxWidth().height(80.dp).hazeEffect(haze) {
                blurRadius = store.radius.dp
                backgroundColor = bg
                tints = listOf(HazeTint(bg.copy(alpha = .15f)))
                progressive = HazeProgressive.verticalGradient(startIntensity = fade.first, endIntensity = fade.second)
            })
        }
    }
    AnimatedVisibility((visible || !store.floating) && WindowInsets.ime.getBottom(LocalDensity.current) == 0, Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        NavBar(haze, store.blur && !web, store.floating, tabs, actions)
    }
}

private val Cookie = GenericShape { size, _ ->
    for (i in 0..120) {
        val a = i * PI.toFloat() / 60
        val r = size.minDimension / 2 * (.93f + .07f * cos(a * 9))
        val x = size.width / 2 + r * cos(a)
        val y = size.height / 2 + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun Item(icon: ImageVector, title: String, sub: String? = null, selected: Boolean = false, enabled: Boolean = true,
                 below: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val buzz = haptic()
    Column(Modifier.padding(top = 3.dp).fillMaxWidth().alpha(if (enabled) 1f else .4f)
        .background(if (selected) c.secondaryContainer else c.surfaceVariant, RoundedCornerShape(8.dp))
        .clickable(enabled = enabled) { buzz(); onClick() }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(c.onSurface.copy(alpha = .85f), Cookie), Alignment.Center) {
                Icon(icon, null, tint = c.surface)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, fontSize = 17.sp)
                sub?.let { Text(it, fontSize = 13.sp, color = c.onSurface.copy(alpha = .7f)) }
            }
            trailing?.invoke()
        }
        below?.invoke()
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, sub: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) =
    Item(icon, title, sub, enabled = enabled, trailing = { Switch(on, null) }) { set(!on) }

@Composable
private fun Section(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(true) }
    Column(Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(28.dp))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .05f)).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Text(title, Modifier.weight(1f).padding(horizontal = 14.dp), fontSize = 18.sp)
            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
        }
        if (open) Column(Modifier.clip(RoundedCornerShape(22.dp))) { content() }
    }
}

/** Applies on release, so resizing the UI doesn't move the slider under the finger. */
@Composable
private fun Pick(value: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Slider(v, { v = it }, valueRange = range, onValueChangeFinished = { set(v) })
}

@Composable
private fun Chips(names: List<String>, selected: Int, pick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        names.forEachIndexed { i, n -> FilterChip(i == selected, { pick(i) }, { Text(n) }, Modifier.padding(end = 6.dp)) }
    }
}

@Composable
private fun GlassControls(store: Store) {
    val g = store.glass
    fun set(v: Glass) { store.glass = v; store.save() }
    Chips(presets.keys.toList(), presets.values.indexOf(g)) { set(presets.values.elementAt(it)) }
    Text("Opasitas"); Pick(g.alpha, .1f..1f) { set(g.copy(alpha = it)) }
    Text("Sudut"); Pick(g.radius, 0f..36f) { set(g.copy(radius = it)) }
    Text("Garis tepi"); Pick(g.border, 0f..(.5f)) { set(g.copy(border = it)) }
    Text("Kilau"); Pick(g.shine, 0f..(.4f)) { set(g.copy(shine = it)) }
    Chips(listOf("Netral", "Gelap", "Mayo", "Merah"), g.tint) { set(g.copy(tint = it)) }
}

@Composable
fun SettingsPanel(store: Store) {
    val context = LocalContext.current
    val rates = remember { listOf(0) + context.display().supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted() }
    var bar by remember { mutableStateOf(false) }
    val fonts = listOf("Bawaan sistem", "Serif", "Monospace")
    val icons = listOf("Default", "Gelap", "Kuning")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Section("Mode malam", Icons.Default.Star) {
            listOf("Gelap" to Icons.Default.Star, "Terang" to Icons.Default.Face, "Sistem" to Icons.Default.Settings)
                .forEachIndexed { i, (name, icon) ->
                    Item(icon, name, selected = store.theme == i, trailing = { RadioButton(store.theme == i, null) }) { store.theme = i }
                }
        }
        Section("Efek visual", Icons.Default.Face) {
            Toggle(Icons.Default.Face, "Efek blur", "Aktifkan blur di aplikasi", store.blur) { store.blur = it }
            Item(Icons.Default.Home, "Efek bar", "Liquid glass untuk navigasi, toolbar, dan pencarian",
                below = if (bar) ({ GlassControls(store) }) else null) { bar = !bar }
            Toggle(Icons.Default.Menu, "Blur progresif", "Blur bertahap di tepi atas & bawah saat scroll",
                store.progressive, store.blur) { store.progressive = it }
            Item(Icons.Default.Build, "Radius blur progresif", "${store.radius.roundToInt()} dp",
                below = { Pick(store.radius, 5f..50f) { store.radius = it } })
        }
        Section("Tampilan & interaksi", Icons.Default.Settings) {
            Item(Icons.Default.Home, "Gaya bilah navigasi", if (store.floating) "Melayang" else "Menempel") {
                store.floating = !store.floating
            }
            Item(Icons.Default.Refresh, "Refresh rate", if (store.hz == 0) "Ikuti sistem" else "${store.hz} Hz") {
                store.hz = rates[(rates.indexOf(store.hz) + 1) % rates.size]
            }
            Toggle(Icons.Default.Build, "Skala otomatis", "Sesuaikan ukuran UI dengan lebar layar", store.autoScale) {
                store.autoScale = it
            }
            val off = "Nonaktif saat skala otomatis aktif"
            Item(Icons.Default.Search, "Skala tampilan", if (store.autoScale) off else "${(store.scale * 100).roundToInt()}%",
                enabled = !store.autoScale,
                below = if (store.autoScale) null else ({ Pick(store.scale, .8f..1.2f) { store.scale = it } }))
            Item(Icons.Default.Edit, "Ukuran font", if (store.autoScale) off else "${(store.font * 100).roundToInt()}%",
                enabled = !store.autoScale,
                below = if (store.autoScale) null else ({ Pick(store.font, .8f..1.4f) { store.font = it } }))
            Item(Icons.Default.Info, "Font aplikasi", fonts[store.family]) { store.family = (store.family + 1) % fonts.size }
            Item(Icons.Default.Favorite, "Ikon aplikasi", icons[store.icon]) {
                val next = (store.icon + 1) % icons.size
                setIcon(context, next)
                store.icon = next
            }
            Toggle(Icons.Default.Notifications, "Haptik", "Getaran halus saat mengetuk", store.haptics) { store.haptics = it }
            Item(Icons.Default.Search, "Mesin pencari", engines[store.engine].first) {
                store.engine = (store.engine + 1) % engines.size
                UrlInput.search = engines[store.engine].second
                store.save()
            }
        }
        Spacer(Modifier.height(120.dp))
    }
}
