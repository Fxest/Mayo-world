package world.mayo.browser

import android.content.Intent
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {
    private val vm: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) intent.dataString?.let { vm.current.load(it) }
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Browser(vm) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { vm.newTab(it) }
    }
}

/** Glass without backdrop blur: cheap on every device. */
@Composable
fun Modifier.glass(): Modifier {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val shape = RoundedCornerShape(24.dp)
    return background(Brush.verticalGradient(listOf(base.copy(alpha = .9f), base.copy(alpha = .6f))), shape)
        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), shape)
}

@Composable
fun Browser(vm: BrowserViewModel) {
    val tab = vm.current
    var showTabs by remember { mutableStateOf(false) }
    var text by remember(tab.id, tab.url, tab.home) { mutableStateOf(if (tab.home) "" else tab.url) }
    val focus = LocalFocusManager.current

    BackHandler(showTabs || (!tab.home && tab.canBack)) {
        if (showTabs) showTabs = false else tab.session.goBack()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                showTabs -> LazyColumn(Modifier.padding(12.dp)) {
                    items(vm.tabs, key = { it.id }) { t ->
                        Row(
                            Modifier.padding(bottom = 8.dp).fillMaxWidth().glass()
                                .clickable { vm.select(t); showTabs = false }.padding(start = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            TextButton({ vm.close(t) }) { Text("✕") }
                        }
                    }
                    item { Button({ vm.newTab(); showTabs = false }) { Text("+ Tab baru") } }
                }
                tab.home -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    Arrangement.Center, Alignment.CenterHorizontally
                ) {
                    Text("Mayo Browser", fontSize = 28.sp)
                    Spacer(Modifier.height(24.dp))
                    listOf("google.com", "wikipedia.org", "github.com").forEach {
                        TextButton({ tab.load(it) }, Modifier.padding(4.dp).glass()) { Text(it) }
                    }
                }
                else -> key(tab.id) {
                    AndroidView(
                        factory = { GeckoView(it).apply { setSession(tab.session) } },
                        modifier = Modifier.fillMaxSize(),
                        onRelease = { it.releaseSession() }
                    )
                }
            }
        }
        Column(Modifier.padding(8.dp).fillMaxWidth().glass().padding(8.dp)) {
            if (!tab.home && tab.progress < 100)
                LinearProgressIndicator(progress = { tab.progress / 100f }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("Cari atau ketik alamat") },
                shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { focus.clearFocus(); showTabs = false; tab.load(text) })
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                TextButton({ tab.session.goBack() }, enabled = !tab.home && tab.canBack) { Text("‹") }
                TextButton({ tab.session.goForward() }, enabled = !tab.home && tab.canForward) { Text("›") }
                TextButton(
                    { if (tab.progress < 100) { tab.session.stop(); tab.progress = 100 } else tab.session.reload() },
                    enabled = !tab.home
                ) { Text(if (tab.progress < 100) "Stop" else "⟳") }
                TextButton({ tab.home = true; showTabs = false }) { Text("⌂") }
                TextButton({ showTabs = !showTabs }) { Text("Tab ${vm.tabs.size}") }
            }
        }
    }
}
