package world.mayo.browser

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.core.view.*
import androidx.lifecycle.AndroidViewModel
import androidx.webkit.*

class Tab(val id: Int, val incognito: Boolean = false) {
    var url by mutableStateOf("")
    var title by mutableStateOf("Beranda")
    var progress by mutableIntStateOf(100)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var home by mutableStateOf(true)
    var generation by mutableIntStateOf(0)
    val videos = mutableStateListOf<String>()
    var web: WebView? = null
    var preview by mutableStateOf<android.graphics.Bitmap?>(null)

    fun load(input: String) {
        val target = UrlInput.resolve(input) ?: return
        url = target
        home = false
        web?.loadUrl(target)
    }
}

class BrowserViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    var scrolled by mutableStateOf(false)
    var barVisible by mutableStateOf(true)
    /** WebViews outlive the Activity, so its context is swapped in and out. */
    val context = MutableContextWrapper(app)
    private var nextId = 0
    val tabs = mutableStateListOf<Tab>()
    var fullscreen by mutableStateOf<View?>(null)
        private set
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null

    val privateSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    init { if (privateSupported) runCatching { ProfileStore.getInstance().deleteProfile("private") } }
    init { store.session.forEach { url -> add().load(url) } }
    var current by mutableStateOf(tabs.lastOrNull() ?: add())
        private set

    private fun add(incognito: Boolean = false) = Tab(nextId++, incognito).also { tabs.add(it) }
    fun select(tab: Tab) { current.web?.onPause(); current = tab; tab.web?.onResume() }
    fun newTab(url: String? = null, incognito: Boolean = false) { val t = add(incognito); select(t); url?.let(t::load) }

    fun close(tab: Tab) {
        val i = tabs.indexOf(tab)
        if (tabs.size == 1) newTab()
        tabs.remove(tab)
        if (current == tab) select(tabs[i.coerceIn(0, tabs.lastIndex)])
        if (tab.incognito) tab.web?.clearCache(true)
        tab.web?.destroy()
        if (tab.incognito && tabs.none { it.incognito }) ProfileStore.getInstance().getProfile("private")?.let {
            it.cookieManager.removeAllCookies(null)
            it.webStorage.deleteAllData()
        }
    }

    fun saveSession() = store.save(tabs.filter { !it.home && !it.incognito }.map { it.url })

    fun applySettings(w: WebView) {
        w.settings.textZoom = if (store.autoScale) 100 else (store.font * 100).toInt()
        w.settings.javaScriptEnabled = store.js
        val normal = WebSettings.getDefaultUserAgent(context)
        w.settings.userAgentString = if (!store.desktop) normal else
            normal.replaceFirst(Regex("\\(.*?\\)"), "(X11; Linux x86_64)").replace("Mobile ", "")
    }

    fun headers(tab: Tab, url: String) = mapOf(
        "User-Agent" to (tab.web?.settings?.userAgentString ?: ""),
        "Referer" to tab.url,
        "Cookie" to ((tab.web?.takeIf { tab.incognito }?.let { WebViewCompat.getProfile(it).cookieManager }
            ?: CookieManager.getInstance()).getCookie(url) ?: "")
    )

    fun download(url: String, headers: Map<String, String>, disposition: String? = null, mime: String? = null) {
        val app = getApplication<Application>()
        val ok = runCatching {
            val name = URLUtil.guessFileName(url, disposition, mime)
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            headers.forEach { (k, v) -> if (v.isNotEmpty()) request.addRequestHeader(k, v) }
            if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            else request.setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, name)
            app.getSystemService(DownloadManager::class.java).enqueue(request)
        }.isSuccess
        Toast.makeText(app, if (ok) "Unduhan dimulai" else "Tidak bisa diunduh", Toast.LENGTH_SHORT).show()
    }

    fun exitFullscreen() {
        val view = fullscreen ?: return
        val activity = context.baseContext as? Activity
        (view.parent as? ViewGroup)?.removeView(view)
        activity?.let {
            WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
        fullscreen = null
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
    }

    fun createWeb(tab: Tab): WebView = WebView(context).also { web ->
        if (tab.incognito) WebViewCompat.setProfile(web, "private")
        tab.web = web
        web.layoutParams = ViewGroup.LayoutParams(-1, -1)
        web.settings.apply {
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
        }
        applySettings(web)
        web.setOnScrollChangeListener { _, _, y, _, old ->
            scrolled = y > 0
            if (y == 0 || old - y > 12) barVisible = true else if (y - old > 12) barVisible = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
                tab.videos.clear()
                barVisible = true
                scrolled = false
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                tab.url = url
                tab.canBack = view.canGoBack()
                tab.canForward = view.canGoForward()
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (url.startsWith("http") && !tab.incognito) store.visit(url, view.title ?: url)
            }
            override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
                val url = r.url.toString()
                if (store.ads && !r.isForMainFrame && isAd(r.url.host ?: ""))
                    return WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
                if (isVideo(url)) view.post { if (url !in tab.videos) tab.videos.add(url) }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                val scheme = r.url.scheme
                if (scheme == "http" || scheme == "https") return false
                if (r.hasGesture() && (scheme == "mailto" || scheme == "tel")) runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, r.url))
                }
                return true
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
                tab.web = null
                tab.generation++
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { tab.progress = p }
            override fun onReceivedTitle(view: WebView, title: String) { tab.title = title }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val activity = context.baseContext as? Activity ?: return callback.onCustomViewHidden()
                (activity.window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(-1, -1))
                WindowCompat.getInsetsController(activity.window, view).hide(WindowInsetsCompat.Type.systemBars())
                fullscreen = view
                fullscreenDone = callback
            }
            override fun onHideCustomView() = exitFullscreen()
        }
        web.setDownloadListener { url, agent, disposition, mime, _ ->
            if (url.startsWith("http")) download(url, headers(tab, url) + ("User-Agent" to agent), disposition, mime)
        }
        if (tab.url.isNotEmpty()) web.loadUrl(tab.url)
    }

    override fun onCleared() { tabs.forEach { it.web?.destroy() } }
}
