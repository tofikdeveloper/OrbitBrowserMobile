package com.orbitbrowser.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.ByteArrayInputStream

class Browser(val activity: MainActivity, val store: Store) {
    val tabs = mutableStateListOf<Tab>()
    val groups = mutableStateListOf<TabGroup>()
    var activeId by mutableLongStateOf(-1L)
    private var nextId = 1L
    private var nextPrompt = 1L

    val vault = Vault(activity)
    val permissions = SitePermissions(activity)
    val reading = ReadingList(activity)

    /** Orbit's own cards over the page (save password, camera…). */
    val prompts = mutableStateListOf<Prompt>()

    /** Element (video) shown full screen by a page. */
    var fullscreen by mutableStateOf<View?>(null)
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null

    var findCount by mutableIntStateOf(0)
    var findIndex by mutableIntStateOf(0)

    /** The bar slid away while reading down a page. */
    var barHidden by mutableStateOf(false)
    private var scrollRun = 0

    /** The tab grid opens on the computer's tabs (after a sync). */
    var showRemote by mutableStateOf(false)

    /** Incognito tabs wait for the fingerprint or screen lock after Orbit was in the background. */
    var incognitoLocked by mutableStateOf(false)

    val active: Tab? get() = tabs.firstOrNull { it.id == activeId }

    /** Separate cookie/storage profile that is wiped when the last incognito tab closes. */
    val incognitoSupported: Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    private val pageScript: String by lazy { activity.assets.open("orbit-page.js").bufferedReader().readText() }
    private val backgroundScript: String by lazy { activity.assets.open("orbit-background.js").bufferedReader().readText() }
    private val backgroundHandles = HashMap<Long, ScriptHandler>()
    private val fillers = HashMap<Long, Pair<String, JavaScriptReplyProxy>>()
    private val permissionPrompts = HashMap<Any, Long>()

    private val mobileAgent: String by lazy {
        WebSettings.getDefaultUserAgent(activity).replace("; wv)", ")").replace(Regex(" Version/[\\d.]+"), "")
    }
    private val desktopAgent: String by lazy {
        val chrome = Regex("Chrome/[\\d.]+").find(mobileAgent)?.value ?: "Chrome/131.0.0.0"
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }

    fun restore() {
        val session = store.readSession()
        groups.addAll(session.groups)
        val known = groups.map { it.id }.toSet()
        session.tabs.filter { (u, _) -> u.startsWith("http") || u == Urls.NEW_TAB }.forEach { (url, group) ->
            val tab = Tab(nextId++, false, url)
            tab.group = group?.takeIf { it in known }
            tabs.add(tab)
        }
        // groups nobody is in any more
        groups.removeAll { g -> tabs.none { it.group == g.id } }
        if (tabs.isEmpty()) tabs.add(Tab(nextId++, false, Urls.NEW_TAB))
        activeId = tabs[session.active.coerceIn(0, tabs.lastIndex)].id
    }

    /** WebView of a tab, loading the tab's address the first time it is shown. */
    fun ensure(tab: Tab): WebView {
        tab.view?.let { return it }
        val v = view(tab)
        if (!tab.isNewTab) v.loadUrl(tab.url)
        return v
    }

    fun saveSession() {
        val normal = tabs.filter { !it.incognito }
        val index = normal.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
        store.saveSession(
            normal.map { (if (it.isNewTab) Urls.NEW_TAB else if (it.offline) it.source else it.url) to it.group },
            index,
            groups.filter { g -> normal.any { it.group == g.id } },
        )
        store.flush()
        CookieManager.getInstance().flush()
    }

    fun open(url: String, incognito: Boolean = false, parent: Long? = null, background: Boolean = false, group: Long? = null): Tab {
        val tab = Tab(nextId++, incognito && incognitoSupported, url)
        tab.parent = parent
        // a link opened from a grouped tab joins its group, like on the desktop
        tab.group = group ?: parent?.let { p -> tabs.firstOrNull { it.id == p }?.group }
        val after = active?.let { tabs.indexOf(it) + 1 } ?: tabs.size
        tabs.add(after.coerceIn(0, tabs.size), tab)
        if (!background) select(tab.id)
        if (!tab.isNewTab) load(tab, url)
        if (incognito && !incognitoSupported) toast(R.string.incognito_unsupported)
        return tab
    }

    fun select(id: Long) {
        if (id == activeId) return
        active?.let { capture(it) }
        active?.let { if (!it.playing || !store.backgroundPlay) it.view?.onPause() }
        activeId = id
        barHidden = false
        active?.let { tab ->
            tab.view?.onResume()
            // a restored tab loads only when it is first shown
            if (!tab.isNewTab) ensure(tab)
        }
        findCount = 0
    }

    /** Next or previous tab of the same kind (swipe on the address bar). */
    fun neighbour(step: Int): Tab? {
        val tab = active ?: return null
        val same = tabs.filter { it.incognito == tab.incognito }
        val i = same.indexOf(tab)
        return same.getOrNull(i + step)
    }

    fun view(tab: Tab): WebView = tab.view ?: create(tab).also { tab.view = it }

    fun load(tab: Tab, url: String) {
        tab.url = url
        if (url == Urls.NEW_TAB) {
            tab.title = ""
            tab.loading = false
            tab.readable = false
            tab.resetBlocked()
            return
        }
        view(tab).loadUrl(url)
    }

    fun navigate(input: String) {
        val url = Urls.resolve(input, store.engine)
        val tab = active ?: open(Urls.NEW_TAB)
        load(tab, url)
    }

    fun goHome() {
        active?.let { load(it, Urls.NEW_TAB) }
    }

    fun canBack(tab: Tab?): Boolean =
        tab != null && (tab.canBack || tab.parent != null || tab.isNewTab && tab.view?.canGoBack() == true)

    fun back() {
        val tab = active ?: return
        when {
            tab.isNewTab && tab.view?.canGoBack() == true -> {
                // from the start page back to the last site of this tab
                tab.url = tab.view?.url ?: return
            }
            tab.view?.canGoBack() == true -> tab.view?.goBack()
            tab.parent != null && tabs.any { it.id == tab.parent } -> {
                val parent = tab.parent!!
                close(tab)
                select(parent)
            }
            else -> activity.moveTaskToBack(true)
        }
    }

    fun forward() {
        active?.view?.takeIf { it.canGoForward() }?.goForward()
    }

    fun close(tab: Tab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        tabs.removeAt(index)
        destroy(tab)
        prompts.filter { it.tabId == tab.id }.forEach { dismiss(it) }
        if (activeId == tab.id) {
            val same = tabs.filter { it.incognito == tab.incognito }
            val next = same.getOrNull((index - 1).coerceAtLeast(0).coerceAtMost(same.lastIndex))
                ?: tabs.lastOrNull()
            if (next != null) {
                activeId = -1
                select(next.id)
            } else {
                activeId = -1
                open(Urls.NEW_TAB)
            }
        }
        cleanGroups()
        if (tab.incognito && tabs.none { it.incognito }) wipeIncognito()
    }

    fun closeAll(incognito: Boolean) {
        tabs.filter { it.incognito == incognito }.forEach { tabs.remove(it); destroy(it) }
        if (incognito) wipeIncognito()
        cleanGroups()
        if (tabs.none { it.id == activeId }) {
            activeId = -1
            if (tabs.isEmpty()) open(Urls.NEW_TAB) else select(tabs.last().id)
        }
    }

    /* ---------------- tab groups and order ---------------- */

    /** Moves a tab to the place of another one (drag in the tab grid). */
    fun move(id: Long, toId: Long) {
        val from = tabs.indexOfFirst { it.id == id }
        val to = tabs.indexOfFirst { it.id == toId }
        if (from < 0 || to < 0 || from == to) return
        tabs.add(to, tabs.removeAt(from))
    }

    fun newGroup(name: String, tab: Tab?): TabGroup {
        val used = groups.map { it.color }.toSet()
        val color = GroupColors.indices.firstOrNull { it !in used } ?: (groups.size % GroupColors.size)
        val g = TabGroup(System.currentTimeMillis(), name.trim().take(40).ifBlank { activity.getString(R.string.group_default) }, color)
        groups.add(g)
        tab?.group = g.id
        saveSession()
        return g
    }

    fun setGroup(tab: Tab, group: Long?) {
        tab.group = group
        cleanGroups()
        saveSession()
    }

    fun editGroup(g: TabGroup, name: String, color: Int) {
        val i = groups.indexOfFirst { it.id == g.id }
        if (i >= 0) groups[i] = g.copy(name = name.trim().take(40).ifBlank { g.name }, color = color)
        saveSession()
    }

    fun ungroup(g: TabGroup) {
        tabs.filter { it.group == g.id }.forEach { it.group = null }
        groups.removeAll { it.id == g.id }
        saveSession()
    }

    fun closeGroup(g: TabGroup) {
        tabs.filter { it.group == g.id }.forEach { close(it) }
        groups.removeAll { it.id == g.id }
        saveSession()
    }

    private fun cleanGroups() {
        groups.removeAll { g -> tabs.none { it.group == g.id } }
    }

    private fun destroy(tab: Tab) {
        backgroundHandles.remove(tab.id)
        fillers.remove(tab.id)
        tab.view?.let { v ->
            v.stopLoading()
            (v.parent as? ViewGroup)?.removeView(v)
            v.destroy()
        }
        tab.view = null
    }

    private fun wipeIncognito() {
        incognitoLocked = false
        if (!incognitoSupported) return
        runCatching { ProfileStore.getInstance().deleteProfile(INCOGNITO) }
    }

    /** Small preview of the page for the tab switcher. */
    fun capture(tab: Tab) {
        val v = tab.view ?: return
        if (tab.isNewTab || v.width <= 0 || v.height <= 0) return
        runCatching {
            val scale = 0.4f
            val bmp = Bitmap.createBitmap((v.width * scale).toInt(), (v.height * scale).toInt(), Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            canvas.translate(-v.scrollX.toFloat(), -v.scrollY.toFloat())
            v.draw(canvas)
            tab.thumbnail = bmp
        }
    }

    fun setDesktop(tab: Tab, on: Boolean) {
        tab.desktop = on
        tab.view?.settings?.apply {
            userAgentString = if (on) desktopAgent else mobileAgent
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        tab.view?.reload()
    }

    fun find(text: String) {
        val v = active?.view ?: return
        if (text.isEmpty()) {
            v.clearMatches()
            findCount = 0
            findIndex = 0
        } else {
            v.findAllAsync(text)
        }
    }

    fun clearData() {
        store.history.clear()
        store.flush()
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        tabs.forEach { it.view?.clearCache(true); it.view?.clearHistory() }
        toast(R.string.cleared)
    }

    fun exitFullscreen() {
        fullscreenDone?.onCustomViewHidden()
        fullscreenDone = null
        fullscreen = null
        activity.immersive(false)
    }

    fun toast(id: Int, vararg args: Any) =
        Toast.makeText(activity, activity.getString(id, *args), Toast.LENGTH_SHORT).show()

    private fun updateNav(tab: Tab, v: WebView) {
        tab.canBack = v.canGoBack()
        tab.canForward = v.canGoForward()
    }

    /* ---------------- auto-hiding bar ---------------- */

    private fun scrolled(tab: Tab, y: Int, dy: Int) {
        tab.scrollY = y
        if (tab.id != activeId) return
        if (!store.autoHide || y < 60) {
            barHidden = false
            scrollRun = 0
            return
        }
        if (dy == 0) return
        if ((dy > 0) != (scrollRun > 0)) scrollRun = 0
        scrollRun += dy
        if (scrollRun > 60) barHidden = true
        else if (scrollRun < -40) barHidden = false
    }

    /* ---------------- passwords ---------------- */

    private fun originOf(url: String): String = runCatching {
        val u = Uri.parse(url)
        val port = if (u.port > 0) ":" + u.port else ""
        "${u.scheme}://${u.host}$port".lowercase()
    }.getOrDefault("")

    private fun message(tab: Tab, raw: String, origin: String, mainFrame: Boolean, reply: JavaScriptReplyProxy) {
        val m = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val web = origin.startsWith("https://") || origin.startsWith("http://")
        when (m.optString("t")) {
            "form" -> if (mainFrame && web) {
                if (m.optBoolean("has")) {
                    fillers[tab.id] = origin to reply
                    tab.logins = vault.forOrigin(origin)
                } else {
                    fillers.remove(tab.id)
                    tab.logins = emptyList()
                }
            }
            "save" -> {
                val user = m.optString("user").trim().take(200)
                val pass = m.optString("pass").take(500)
                if (!mainFrame || !web || tab.incognito || !store.savePasswords || pass.isEmpty()) return
                if (origin in vault.never || vault.knows(origin, user, pass)) return
                if (prompts.any { it is Prompt.Password && it.tabId == tab.id && it.user == user && it.pass == pass }) return
                prompts.removeAll { it is Prompt.Password && it.tabId == tab.id }
                prompts.add(Prompt.Password(nextPrompt++, tab.id, origin, user, pass, vault.hasUser(origin, user)))
            }
            "readable" -> if (mainFrame) tab.readable = m.optBoolean("v")
            "media" -> {
                val playing = m.optBoolean("playing")
                if (playing || mainFrame) tab.playing = playing
                val w = m.optInt("w")
                val h = m.optInt("h")
                if (playing) tab.videoRatio = if (w > 0 && h > 0) (w.toFloat() / h).coerceIn(0.42f, 2.39f) else 0f
                if (playing) MediaControl.title = m.optString("title").ifBlank { tab.title }.take(120)
                activity.mediaChanged()
            }
        }
    }

    fun answerPassword(p: Prompt.Password, save: Boolean, never: Boolean, user: String = p.user) {
        prompts.remove(p)
        when {
            never -> vault.neverFor(p.origin)
            save -> {
                if (vault.put(p.origin, user.trim().take(200), p.pass)) {
                    toast(R.string.password_saved)
                    tabs.firstOrNull { it.id == p.tabId }?.let { t ->
                        if (fillers[t.id]?.first == p.origin) t.logins = vault.forOrigin(p.origin)
                    }
                }
            }
        }
    }

    /** Fills a saved login into the page that asked; the screen lock is checked first. */
    fun fill(tab: Tab, login: Login) {
        val (origin, proxy) = fillers[tab.id] ?: return
        if (origin != login.origin) return
        Lock.ask(activity, activity.getString(R.string.fill_title, Urls.host(origin))) {
            val pass = vault.open(login) ?: return@ask
            runCatching { proxy.postMessage(JSONObject().put("t", "fill").put("user", login.user).put("pass", pass).toString()) }
            vault.used(login)
            tab.logins = emptyList()
        }
    }

    /* ---------------- site permissions ---------------- */

    private fun ask(tab: Tab, origin: String, kinds: List<String>, key: Any, grant: () -> Unit, deny: () -> Unit) {
        val remembered = if (tab.incognito) emptyList() else kinds.map { permissions.get(origin, it) }
        when {
            remembered.isNotEmpty() && remembered.all { it == "allow" } -> runtime(kinds, grant, deny)
            remembered.any { it == "block" } -> deny()
            else -> {
                val p = Prompt.Permission(nextPrompt++, tab.id, origin, kinds) { allow, remember ->
                    permissionPrompts.remove(key)
                    if (remember && !tab.incognito) kinds.forEach { permissions.set(origin, it, if (allow) "allow" else "block") }
                    if (allow) runtime(kinds, grant, deny) else deny()
                }
                permissionPrompts[key] = p.id
                prompts.add(p)
            }
        }
    }

    /** Android's own permission for Orbit, asked only after the user allowed the site. */
    private fun runtime(kinds: List<String>, grant: () -> Unit, deny: () -> Unit) {
        val needed = kinds.flatMap {
            when (it) {
                "camera" -> listOf(Manifest.permission.CAMERA)
                "mic" -> listOf(Manifest.permission.RECORD_AUDIO)
                "location" -> listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                else -> emptyList()
            }
        }
        activity.askPermissions(needed) { ok ->
            if (ok) grant() else {
                deny()
                toast(R.string.permission_android_denied)
            }
        }
    }

    fun answer(p: Prompt.Permission, allow: Boolean, remember: Boolean) {
        prompts.remove(p)
        p.answer(allow, remember)
    }

    fun dismiss(p: Prompt) {
        prompts.remove(p)
        if (p is Prompt.Permission) p.answer(false, false)
    }

    private fun cancelPrompt(key: Any) {
        val id = permissionPrompts.remove(key) ?: return
        prompts.removeAll { it.id == id }
    }

    /* ---------------- reader, offline pages, media ---------------- */

    fun reader(tab: Tab, done: (Article?) -> Unit) {
        val v = tab.view ?: return done(null)
        v.evaluateJavascript("window.__orbit && window.__orbit.reader()") { done(parseArticle(it)) }
    }

    fun saveOffline(tab: Tab) {
        val v = tab.view ?: return
        if (!tab.url.startsWith("http")) return
        val (id, file) = reading.newFile()
        val url = tab.url
        val title = tab.title
        v.saveWebArchive(file.path, false) { path ->
            if (path != null && file.exists() && file.length() > 0) {
                reading.added(id, url, title)
                toast(R.string.offline_saved)
            } else {
                file.delete()
                toast(R.string.offline_failed)
            }
        }
    }

    fun openOffline(s: Saved) {
        val file = reading.fileOf(s)
        if (!reading.owns(file.path) || !file.exists()) return
        val tab = open(Urls.NEW_TAB)
        tab.offline = true
        tab.source = s.url
        tab.title = s.title
        val v = view(tab)
        v.settings.allowFileAccess = true
        tab.url = "file://" + file.path
        v.loadUrl(tab.url)
        reading.markRead(s)
    }

    private var lastMedia = -1L

    private fun mediaTab(): Tab? = tabs.firstOrNull { it.playing && it.id == activeId } ?: tabs.firstOrNull { it.playing }

    val playingTab: Tab? get() = mediaTab()?.also { lastMedia = it.id }

    fun media(cmd: String) {
        val tab = mediaTab() ?: tabs.firstOrNull { it.id == lastMedia } ?: return
        lastMedia = tab.id
        tab.view?.evaluateJavascript("window.__orbit && window.__orbit.media('$cmd')", null)
    }

    fun pip(on: Boolean) {
        val tab = (if (on) mediaTab() else tabs.firstOrNull { it.id == lastMedia }) ?: return
        lastMedia = tab.id
        tab.view?.evaluateJavascript("window.__orbit && window.__orbit.pip($on)", null)
    }

    /** Pages keep playing in the background only while the setting is on. */
    fun applyBackgroundPlay() {
        tabs.forEach { t -> t.view?.let { scripts(t, it) } }
    }

    @SuppressLint("RequiresFeature")
    private fun scripts(tab: Tab, v: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val has = backgroundHandles.containsKey(tab.id)
        if (store.backgroundPlay && !has) {
            backgroundHandles[tab.id] = WebViewCompat.addDocumentStartJavaScript(v, backgroundScript, setOf("*"))
        } else if (!store.backgroundPlay && has) {
            backgroundHandles.remove(tab.id)?.remove()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    private fun create(tab: Tab): WebView {
        val v = object : WebView(activity) {
            // the system hides a stopped app's window, and WebView then pauses
            // its media; a tab that plays with "keep playing" on stays visible
            override fun onWindowVisibilityChanged(visibility: Int) {
                val keep = visibility != android.view.View.VISIBLE && tab.playing && store.backgroundPlay
                super.onWindowVisibilityChanged(if (keep) android.view.View.VISIBLE else visibility)
            }
        }
        if (tab.incognito && incognitoSupported) {
            ProfileStore.getInstance().getOrCreateProfile(INCOGNITO)
            WebViewCompat.setProfile(v, INCOGNITO)
        }
        v.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (tab.desktop) desktopAgent else mobileAgent
            // sites ask through Orbit's own prompt
            setGeolocationEnabled(true)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(v.settings, true)
        }
        if (!tab.incognito) CookieManager.getInstance().setAcceptThirdPartyCookies(v, true)
        v.setBackgroundColor(android.graphics.Color.WHITE)
        v.isFocusable = true
        v.isFocusableInTouchMode = true

        // Orbit's page script and its private message channel
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(v, "orbitNative", setOf("*")) { _: WebView, msg: WebMessageCompat, origin: Uri, main: Boolean, reply: JavaScriptReplyProxy ->
                msg.data?.let { message(tab, it, originOf(origin.toString()), main, reply) }
            }
        }
        val startScripts = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        if (startScripts) WebViewCompat.addDocumentStartJavaScript(v, pageScript, setOf("*"))
        scripts(tab, v)

        v.setOnScrollChangeListener { _, _, y, _, oldY -> scrolled(tab, y, y - oldY) }

        v.webViewClient = object : WebViewClient() {
            private val empty get() = WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.isForMainFrame) return null
                if (AdBlock.shouldBlock(request.url, tab.pageHost)) {
                    tab.countBlocked()
                    return empty
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase() ?: return false
                // local files: only Orbit's own saved pages, opened from the reading list
                if (scheme == "file") return !(tab.offline && reading.owns(request.url.path.orEmpty()))
                if (scheme in setOf("http", "https", "about", "data", "blob", "javascript")) return false
                // other apps (mail, maps, intent://…) only on a real tap, never from redirects
                if (request.hasGesture() || request.isRedirect.not()) openExternal(view, request.url)
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (tab.offline && !url.startsWith("file:")) {
                    // left the saved copy: back to the normal web, no local files
                    tab.offline = false
                    view.settings.allowFileAccess = false
                }
                tab.url = url
                tab.pageHost = Urls.host(url)
                tab.loading = true
                tab.favicon = favicon
                tab.readable = false
                tab.logins = emptyList()
                fillers.remove(tab.id)
                tab.resetBlocked()
                if (tab.id == activeId) barHidden = false
                updateNav(tab, view)
                if (!startScripts) view.evaluateJavascript(pageScript, null)
            }

            override fun onPageFinished(view: WebView, url: String) {
                tab.loading = false
                if (!tab.isNewTab) tab.url = url
                updateNav(tab, view)
                if (!tab.incognito && !tab.offline) store.visit(url, view.title ?: url)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (!tab.isNewTab) tab.url = url
                updateNav(tab, view)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // the page crashed: recreate the tab's WebView instead of closing Orbit
                val url = tab.url
                if (tab.view === view) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    tab.view = null
                    backgroundHandles.remove(tab.id)
                    view.destroy()
                    if (tab.id == activeId) activity.refreshContent()
                    if (url.startsWith("file:")) {
                        tab.offline = false
                        load(tab, tab.source.ifEmpty { Urls.NEW_TAB })
                    } else {
                        load(tab, url)
                    }
                }
                return true
            }
        }

        v.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                tab.progress = newProgress
                if (newProgress >= 100) tab.loading = false
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                tab.title = title.orEmpty()
                if (!tab.incognito && !tab.offline) store.retitle(view.url.orEmpty(), tab.title)
            }

            override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
                tab.favicon = icon
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                fullscreenDone?.onCustomViewHidden()
                fullscreenDone = callback
                fullscreen = view
                activity.immersive(true)
            }

            override fun onHideCustomView() = exitFullscreen()

            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                if (!isUserGesture) return false // pop-up blocker
                val child = open("", tab.incognito, parent = tab.id)
                child.url = "about:blank"
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                transport.webView = view(child)
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView) {
                tabs.firstOrNull { it.view === window }?.let { close(it) }
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
                activity.chooseFile(callback, params)

            override fun onPermissionRequest(request: PermissionRequest) {
                val kinds = request.resources.mapNotNull {
                    when (it) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "camera"
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "mic"
                        else -> null
                    }
                }.distinct()
                val resources = request.resources.filter {
                    it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                }.toTypedArray()
                val origin = originOf(request.origin.toString())
                if (kinds.isEmpty() || !origin.startsWith("http")) {
                    request.deny()
                    return
                }
                ask(tab, origin, kinds, request, { request.grant(resources) }, { request.deny() })
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) = cancelPrompt(request)

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                val o = originOf(origin)
                if (!o.startsWith("http")) {
                    callback.invoke(origin, false, false)
                    return
                }
                ask(tab, o, listOf("location"), callback, { callback.invoke(origin, true, false) }, { callback.invoke(origin, false, false) })
            }

            override fun onGeolocationPermissionsHidePrompt() {
                permissionPrompts.keys.filterIsInstance<GeolocationPermissions.Callback>().forEach { cancelPrompt(it) }
            }

            override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }

        v.setFindListener { active, count, _ ->
            findIndex = if (count == 0) 0 else active + 1
            findCount = count
        }

        v.setDownloadListener { url, agent, disposition, mime, _ -> download(url, agent, disposition, mime, tab.incognito) }
        return v
    }

    private fun openExternal(view: WebView, uri: Uri) {
        val intent = if (uri.scheme == "intent") {
            runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull()?.apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = null
                selector = null
            }
        } else {
            Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        } ?: return
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) {
                view.loadUrl(fallback)
            } else {
                toast(R.string.no_app)
            }
        } catch (_: SecurityException) {
            toast(R.string.no_app)
        }
    }

    private fun download(url: String, agent: String, disposition: String?, mime: String?, incognito: Boolean) {
        if (!url.startsWith("http")) {
            toast(R.string.download_unsupported)
            return
        }
        val name = URLUtil.guessFileName(url, disposition, mime)
        val cookie = if (incognito) null else CookieManager.getInstance().getCookie(url)
        activity.askNotifications()
        val d = Downloads.add(url, name, mime.orEmpty(), agent, cookie)
        toast(if (d.status == "wifi") R.string.download_wifi_wait else R.string.download_started, d.name)
    }

    companion object {
        const val INCOGNITO = "orbit-incognito"
    }
}
