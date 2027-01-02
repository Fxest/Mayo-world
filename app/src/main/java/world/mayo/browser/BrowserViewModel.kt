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
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import world.mayo.browser.adblock.*
import world.mayo.browser.video.*
import androidx.webkit.*

class Pending(val name: String, val start: (String) -> Unit)

class Tab(val id: Int, val incognito: Boolean = false) {
    var url by mutableStateOf("")
    var title by mutableStateOf("Beranda")
    var progress by mutableIntStateOf(100)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var home by mutableStateOf(true)
    @Volatile var pageHost = ""
    val autoJumps = ArrayDeque<Long>()
    var color by mutableStateOf<androidx.compose.ui.graphics.Color?>(null)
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
    val filters = world.mayo.browser.adblock.FilterManager(app, viewModelScope).also { it.autoUpdate() }
    val adblock = world.mayo.browser.adblock.AdBlocker(app, viewModelScope, filters).also { filters.onChanged = it::reload; it.strict = { store.strict }; it.reload() }
    /** Bumped when the in-page player asks for the video list. */
    /** Selector waiting for the user's confirmation, and the last rule added by the picker. */
    var picked by mutableStateOf<String?>(null)
    var lastRule by mutableStateOf<String?>(null)
    private var picking by mutableStateOf<Tab?>(null)
    var videoRequest by mutableIntStateOf(0)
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
    init { (if (store.restore) store.session else emptyList()).forEach { url -> add().load(url) } }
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
        w.settings.textZoom = (store.zoom * if (store.autoScale) 1f else store.font).toInt()
        w.settings.loadsImagesAutomatically = store.images
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, store.cookies3)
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

    var pending by mutableStateOf<Pending?>(null)

    fun download(url: String, headers: Map<String, String>, disposition: String? = null, mime: String? = null) {
        val name = URLUtil.guessFileName(url, disposition, mime)
        if (store.askDownload) pending = Pending(name) { enqueue(url, headers, it) } else enqueue(url, headers, name)
    }

    private fun enqueue(url: String, headers: Map<String, String>, file: String) {
        val app = getApplication<Application>()
        val ok = runCatching {
            val name = file.replace('/', '_').trim().ifEmpty { "unduhan" }
            val path = if (store.folder) "Mayo/$name" else name
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setAllowedOverMetered(!store.wifiOnly)
                .setNotificationVisibility(
                    if (store.notify) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                    else DownloadManager.Request.VISIBILITY_VISIBLE)
            headers.forEach { (k, v) -> if (v.isNotEmpty()) request.addRequestHeader(k, v) }
            if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, path)
            else request.setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, path)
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
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        fullscreen = null
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
    }

    private fun readColor(view: WebView, tab: Tab) = view.evaluateJavascript(PAGE_COLOR) { result ->
        val n = Regex("\\d+").findAll(result).map { it.value.toInt() }.toList()
        if (result.startsWith("\"rgb") && n.size >= 3) tab.color = androidx.compose.ui.graphics.Color(n[0], n[1], n[2])
    }

    var nativeRequest by mutableStateOf<VideoRequest?>(null)
    private var reply: JavaScriptReplyProxy? = null

    private fun addPlayer(web: WebView, tab: Tab) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(web, "NativeVideoBridge", setOf("*")) { _, message, origin, _, proxy ->
            val json = runCatching { org.json.JSONObject(message.data ?: "") }.getOrNull() ?: return@addWebMessageListener
            val url = json.optString("url")
            if (url.startsWith("http") && url !in tab.videos && tab.videos.size < 30) tab.videos.add(url)
            // Anything refused here simply keeps playing in the site's own player.
            if (json.optString("type") != "play" || !store.native || tab !== current || nativeRequest != null ||
                !isPlayable(url, json.optString("mimeType"))) return@addWebMessageListener
            reply = proxy
            proxy.postMessage("{\"type\":\"pause\"}")
            exitFullscreen()
            nativeRequest = VideoRequest(url, json.optString("title").take(200), json.optDouble("currentTime", 0.0),
                headers(tab, url) + ("Referer" to "$origin/"), tab.incognito)
        }
        val script = getApplication<Application>().assets.open("detector.js").bufferedReader().use { it.readText() }
        WebViewCompat.addDocumentStartJavaScript(web, script, setOf("*"))
    }

    /** Hands the position back to the page; after a failure the page resumes playing. */
    fun finishNative(positionMs: Long, failed: Boolean) {
        nativeRequest = null
        runCatching { reply?.postMessage("{\"type\":\"return\",\"position\":${positionMs / 1000.0},\"failed\":$failed}") }
        reply = null
    }

    private fun blockedResponse(type: Type): WebResourceResponse {
        val empty = "".byteInputStream()
        if (!store.shell) return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), empty)
        val mime = when (type) {
            Type.SCRIPT -> "application/javascript"
            Type.STYLESHEET -> "text/css"
            Type.SUBDOCUMENT -> "text/html"
            else -> "text/plain"
        }
        return WebResourceResponse(mime, "utf-8", 200, "OK", mapOf("Access-Control-Allow-Origin" to "*"), empty)
    }

    /** Script-driven jumps to another site: ad targets, or the third one within five seconds. */
    private fun isAdRedirect(tab: Tab, r: WebResourceRequest): Boolean {
        val url = r.url.toString()
        val from = tab.pageHost
        if (!store.ads || !store.popups || r.hasGesture() || from.isEmpty() || adblock.isAllowed(from) ||
            siteOf(r.url.host.orEmpty()) == siteOf(from)) return false
        if (adblock.blocks(url, from, Type.DOCUMENT) || adblock.blocksPopup(url, from)) return true
        // Server redirects are how sign-in and payment pages work, so they are not counted.
        if (r.isRedirect) return false
        val now = SystemClock.elapsedRealtime()
        tab.autoJumps.addLast(now)
        while (now - tab.autoJumps.first() > 5000) tab.autoJumps.removeFirst()
        return tab.autoJumps.size >= 3
    }

    /** With the blocker off for a page, WebView's default window handling is used. */
    private fun guardPopups(web: WebView, tab: Tab) =
        web.settings.setSupportMultipleWindows(store.ads && store.popups && !adblock.isAllowed(tab.pageHost))

    /** Reads the address a new window wants, then opens it in a tab unless it is an ad. */
    private fun openPopup(tab: Tab, result: Message) {
        val probe = WebView(context)
        var handled = false
        fun take(url: String) {
            if (handled || url == "about:blank") return
            handled = true
            if (url.startsWith("http") && !adblock.blocksPopup(url, tab.pageHost)) newTab(url, tab.incognito)
            else {
                if (!tab.incognito) adblock.log(url, tab.pageHost, "popup")
                Toast.makeText(getApplication(), "Popup diblokir", Toast.LENGTH_SHORT).show()
            }
            Handler(Looper.getMainLooper()).post { probe.destroy() }
        }
        probe.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                take(r.url.toString())
                return true
            }
            override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
                if (url != "about:blank") { view.stopLoading(); take(url) }
            }
        }
        (result.obj as WebView.WebViewTransport).webView = probe
        result.sendToTarget()
    }

    private fun hideElements(view: WebView, tab: Tab) {
        if (!store.ads || !store.cosmetic) return
        view.evaluateJavascript("!!document.getElementById('mayo-hide')") { present -> if (present != "true") viewModelScope.launch {
            val css = withContext(Dispatchers.Default) { adblock.cosmeticCss(tab.pageHost) }
            if (css.isNotEmpty()) view.evaluateJavascript(
                "(()=>{let s=document.getElementById('mayo-hide');if(!s){s=document.createElement('style');s.id='mayo-hide';" +
                    "(document.head||document.documentElement).appendChild(s)}s.textContent=" + org.json.JSONObject.quote(css) + "})()", null)
        } }
    }

    fun startPicker() {
        picking = current
        current.web?.evaluateJavascript(PICKER_JS, null)
        Toast.makeText(getApplication(), "Ketuk elemen yang mau disembunyikan. Tekan kembali untuk batal.", Toast.LENGTH_LONG).show()
    }

    fun finishPicker(hide: Boolean) {
        val tab = picking ?: return
        val selector = picked
        if (hide && selector != null) {
            val rule = hostOf(tab.url).removePrefix("www.") + "##" + selector
            filters.saveManual((filters.manual.trimEnd() + "\n" + rule).trim())
            lastRule = rule
        }
        tab.web?.evaluateJavascript("window.__mayoPick&&window.__mayoPick." + (if (hide) "hide()" else "stop()"), null)
        picked = null
        picking = null
    }

    val isPicking get() = picking != null

    fun undoRule() {
        val rule = lastRule ?: return
        filters.saveManual(filters.manual.lines().filter { it != rule }.joinToString("\n"))
        lastRule = null
        current.web?.reload()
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
        web.settings.javaScriptCanOpenWindowsAutomatically = false
        guardPopups(web, tab)
        addPlayer(web, tab)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
            WebViewCompat.addWebMessageListener(web, "mayoPick", setOf("*")) { _, message, _, mainFrame, _ ->
                // A page can post here too, so this only counts while picking and still needs a confirmation.
                val selector = message.data.orEmpty()
                if (mainFrame && picking === tab && selector.length in 1..300 && '{' !in selector && '\n' !in selector) picked = selector
            }
        // Flip the bar only after a sustained drag, so small reversals don't make it jitter.
        var travel = 0
        web.setOnScrollChangeListener { _, _, y, _, old ->
            val d = y - old
            travel = if ((d > 0) == (travel > 0)) travel + d else d
            scrolled = y > 0
            if (y == 0 || travel < -80) barVisible = true else if (travel > 80) barVisible = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
                tab.videos.clear()
                tab.pageHost = hostOf(url)
                guardPopups(view, tab)
                tab.color = null
                barVisible = true
                scrolled = false
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                tab.url = url
                tab.canBack = view.canGoBack()
                tab.canForward = view.canGoForward()
            }
            override fun onPageCommitVisible(view: WebView, url: String) {
                readColor(view, tab)
                hideElements(view, tab)
            }
            override fun onPageFinished(view: WebView, url: String) {
                readColor(view, tab)
                hideElements(view, tab)
                if (url.startsWith("http") && !tab.incognito) store.visit(url, view.title ?: url)
                if (store.ads && store.strong) view.evaluateJavascript(
                    "(()=>{const s=document.createElement('style');s.textContent='ins.adsbygoogle,[id^=div-gpt-ad],[id^=google_ads],iframe[src*=doubleclick],[class*=sticky-ad],[class*=ad-banner]{display:none!important}';document.head.appendChild(s)})()", null)
            }
            override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
                val url = r.url.toString()
                val headers = r.requestHeaders.orEmpty()
                if (r.isForMainFrame) tab.pageHost = r.url.host.orEmpty()
                else if (store.ads && (url.startsWith("http")) && !isProtectedMedia(url, headers)) {
                    val type = typeOf(url, false, headers)
                    val why = adblock.reason(url, tab.pageHost, type)
                    if (why != null) {
                        if (!tab.incognito) adblock.log(url, tab.pageHost, why)
                        return blockedResponse(type)
                    }
                }
                if (isVideo(url)) view.post { if (url !in tab.videos) tab.videos.add(url) }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                val scheme = r.url.scheme
                if (scheme == "http" || scheme == "https") return r.isForMainFrame && isAdRedirect(tab, r)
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
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                if (isUserGesture) openPopup(tab, resultMsg)
                return isUserGesture
            }
            override fun onProgressChanged(view: WebView, p: Int) { tab.progress = p }
            override fun onReceivedTitle(view: WebView, title: String) { tab.title = title }
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val activity = context.baseContext as? Activity ?: return callback.onCustomViewHidden()
                (activity.window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(-1, -1))
                WindowCompat.getInsetsController(activity.window, view).hide(WindowInsetsCompat.Type.systemBars())
                fullscreen = view
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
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

/** theme-color of the page, else the background found at its top edge. */
private const val PAGE_COLOR = """(function(){var m=document.querySelector('meta[name="theme-color"]'),c=m&&m.content;
if(c){var d=document.createElement('i');d.style.color=c;document.body.appendChild(d);c=getComputedStyle(d).color;d.remove()}
else{for(var e=document.elementFromPoint(innerWidth/2,1)||document.body;e;e=e.parentElement){
c=getComputedStyle(e).backgroundColor;if(!/, 0\)$|transparent/.test(c))break;c=''}}return c||'rgb(255,255,255)'})()"""
