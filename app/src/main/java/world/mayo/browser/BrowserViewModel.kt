package world.mayo.browser

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import org.mozilla.geckoview.*

private var engine: GeckoRuntime? = null
private fun runtime(c: Context) = engine ?: GeckoRuntime.create(c.applicationContext).also { engine = it }

class Tab(val id: Int, private val runtime: GeckoRuntime) {
    val session = GeckoSession()
    var url by mutableStateOf("")
    var title by mutableStateOf("Beranda")
    var progress by mutableIntStateOf(100)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var home by mutableStateOf(true)

    init {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession, url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) { if (url != null && url != "about:blank") this@Tab.url = url }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { canBack = canGoBack }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { canForward = canGoForward }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onProgressChange(session: GeckoSession, progress: Int) { this@Tab.progress = progress }
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) this@Tab.title = title
            }
            override fun onCrash(session: GeckoSession) = recover()
            override fun onKill(session: GeckoSession) = recover()
        }
        session.open(runtime)
    }

    private fun recover() {
        session.open(runtime)
        if (url.isNotEmpty()) session.loadUri(url)
    }

    fun load(input: String) {
        val target = UrlInput.resolve(input) ?: return
        url = target
        home = false
        session.loadUri(target)
    }
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    private var nextId = 0
    val tabs = mutableStateListOf<Tab>()
    var current by mutableStateOf(create())
        private set

    private fun create() = Tab(nextId++, runtime(getApplication())).also { tabs.add(it) }

    fun select(tab: Tab) {
        current.session.setActive(false)
        current = tab
        tab.session.setActive(true)
    }

    fun newTab(url: String? = null) {
        val tab = create()
        select(tab)
        url?.let(tab::load)
    }

    fun close(tab: Tab) {
        val index = tabs.indexOf(tab)
        if (tabs.size == 1) newTab()
        tabs.remove(tab)
        if (current == tab) select(tabs[index.coerceIn(0, tabs.lastIndex)])
        tab.session.close()
    }

    override fun onCleared() = tabs.forEach { it.session.close() }
}
