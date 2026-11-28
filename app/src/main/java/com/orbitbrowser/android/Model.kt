package com.orbitbrowser.android

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A bookmark or a history entry. */
data class Link(val url: String, val title: String, val time: Long = System.currentTimeMillis())

object Urls {
    const val NEW_TAB = "orbit://newtab"

    /** id → (name, search URL prefix) */
    val engines: Map<String, Pair<String, String>> = linkedMapOf(
        "google" to ("Google" to "https://www.google.com/search?q="),
        "duckduckgo" to ("DuckDuckGo" to "https://duckduckgo.com/?q="),
        "bing" to ("Bing" to "https://www.bing.com/search?q="),
        "brave" to ("Brave Search" to "https://search.brave.com/search?q="),
    )

    private val hostLike = Regex("^[\\p{L}\\d-]+(\\.[\\p{L}\\d-]+)+(:\\d{1,5})?([/?#].*)?$")
    private val localLike = Regex("^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d{1,5})?([/?#].*)?$")

    /** Address bar text → URL: a web address as is, anything else as a search. */
    fun resolve(input: String, engine: String): String {
        val text = input.trim()
        if (text.isEmpty()) return NEW_TAB
        val lower = text.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return text
        if (lower == "about:blank") return text
        if (!text.contains(' ')) {
            if (localLike.matches(lower)) return "http://$text"
            if (hostLike.matches(text)) return "https://$text"
        }
        return (engines[engine] ?: engines.getValue("google")).second + Uri.encode(text)
    }

    fun host(url: String): String =
        runCatching { Uri.parse(url).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")

    /** Short form for the address bar: the site's host. */
    fun display(url: String): String = if (url == NEW_TAB || url.isBlank()) "" else host(url).ifEmpty { url }

    /** "example.co.uk" style roots are rare enough to ignore: last two labels. */
    fun root(host: String): String {
        val parts = host.split('.')
        return if (parts.size <= 2) host else parts.takeLast(2).joinToString(".")
    }
}

/** A named, coloured set of tabs, like tab groups on the desktop. */
data class TabGroup(val id: Long, val name: String, val color: Int)

/** Where the desktop Orbit waits for this phone (from its QR code). */
data class Pairing(val host: String, val port: Int, val key: String, val name: String)

/** Bookmarks, history and settings, kept as small JSON files in the app's private storage. */
class Store(context: Context) {
    private val dir: File = context.filesDir
    val bookmarks = mutableStateListOf<Link>()
    val history = mutableStateListOf<Link>()
    var engine by mutableStateOf("google")
    var theme by mutableStateOf("system")
    var adblock by mutableStateOf(true)

    // 0.2: appearance
    var accent by mutableStateOf("blue")
    var barTop by mutableStateOf(false)
    var uiScale by mutableStateOf(1f)
    var wallpaper by mutableStateOf("none")
    var autoHide by mutableStateOf(true)

    // 0.2: features
    var backgroundPlay by mutableStateOf(true)
    var incognitoLock by mutableStateOf(true)
    var wifiOnly by mutableStateOf(false)
    var savePasswords by mutableStateOf(true)
    var autoUpdate by mutableStateOf(true)
    var lastUpdateCheck = 0L
    var pairing by mutableStateOf<Pairing?>(null)

    /** Tabs open in the desktop Orbit at the last sync. */
    val remoteTabs = mutableStateListOf<Link>()
    var remoteDevice by mutableStateOf("")
    var remoteTime by mutableStateOf(0L)

    init {
        bookmarks.addAll(readLinks("bookmarks.json"))
        history.addAll(readLinks("history.json"))
        runCatching {
            val s = JSONObject(File(dir, "settings.json").readText())
            engine = s.optString("engine", engine).takeIf { it in Urls.engines } ?: "google"
            theme = s.optString("theme", theme)
            adblock = s.optBoolean("adblock", adblock)
            accent = s.optString("accent", accent).takeIf { it in Accents.all } ?: "blue"
            barTop = s.optBoolean("barTop", barTop)
            uiScale = s.optDouble("uiScale", 1.0).toFloat().coerceIn(0.85f, 1.3f)
            wallpaper = s.optString("wallpaper", wallpaper)
            autoHide = s.optBoolean("autoHide", autoHide)
            backgroundPlay = s.optBoolean("backgroundPlay", backgroundPlay)
            incognitoLock = s.optBoolean("incognitoLock", incognitoLock)
            wifiOnly = s.optBoolean("wifiOnly", wifiOnly)
            savePasswords = s.optBoolean("savePasswords", savePasswords)
            autoUpdate = s.optBoolean("autoUpdate", autoUpdate)
            lastUpdateCheck = s.optLong("lastUpdateCheck")
            s.optJSONObject("pairing")?.let {
                pairing = Pairing(it.getString("host"), it.getInt("port"), it.getString("key"), it.optString("name"))
            }
        }
        runCatching {
            val r = JSONObject(File(dir, "remote.json").readText())
            remoteDevice = r.optString("device")
            remoteTime = r.optLong("time")
            val a = r.getJSONArray("tabs")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                remoteTabs.add(Link(o.getString("url"), o.optString("title")))
            }
        }
    }

    private fun readLinks(name: String): List<Link> = runCatching {
        val array = JSONArray(File(dir, name).readText())
        (0 until array.length()).map {
            val o = array.getJSONObject(it)
            Link(o.getString("url"), o.optString("title"), o.optLong("time"))
        }
    }.getOrDefault(emptyList())

    fun write(name: String, text: String) {
        runCatching {
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(dir, name))
        }
    }

    private fun links(list: List<Link>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("url", it.url).put("title", it.title).put("time", it.time)) }
    }.toString()

    fun saveBookmarks() = write("bookmarks.json", links(bookmarks))
    fun saveHistory() = write("history.json", links(history))
    fun saveSettings() = write(
        "settings.json",
        JSONObject().put("engine", engine).put("theme", theme).put("adblock", adblock)
            .put("accent", accent).put("barTop", barTop).put("uiScale", uiScale.toDouble())
            .put("wallpaper", wallpaper).put("autoHide", autoHide).put("backgroundPlay", backgroundPlay)
            .put("incognitoLock", incognitoLock).put("wifiOnly", wifiOnly).put("savePasswords", savePasswords)
            .put("autoUpdate", autoUpdate).put("lastUpdateCheck", lastUpdateCheck)
            .apply {
                pairing?.let { put("pairing", JSONObject().put("host", it.host).put("port", it.port).put("key", it.key).put("name", it.name)) }
            }
            .toString(),
    )

    fun saveRemote() = write(
        "remote.json",
        JSONObject().put("device", remoteDevice).put("time", remoteTime).put("tabs", JSONArray().apply {
            remoteTabs.forEach { put(JSONObject().put("url", it.url).put("title", it.title)) }
        }).toString(),
    )

    fun isBookmarked(url: String) = bookmarks.any { it.url == url }

    /** Adds or removes a bookmark; returns true when it was added. */
    fun toggleBookmark(url: String, title: String): Boolean {
        val existing = bookmarks.indexOfFirst { it.url == url }
        val added = existing < 0
        if (added) bookmarks.add(0, Link(url, title.ifBlank { url })) else bookmarks.removeAt(existing)
        saveBookmarks()
        return added
    }

    private var historyDirty = 0
    fun visit(url: String, title: String) {
        if (!url.startsWith("http")) return
        val i = history.indexOfFirst { it.url == url }
        if (i >= 0) history.removeAt(i)
        history.add(0, Link(url, title.ifBlank { url }))
        while (history.size > 5000) history.removeAt(history.lastIndex)
        if (++historyDirty >= 3) flush()
    }

    fun retitle(url: String, title: String) {
        val i = history.indexOfFirst { it.url == url }
        if (i >= 0 && title.isNotBlank() && history[i].title != title) history[i] = history[i].copy(title = title)
    }

    fun flush() {
        historyDirty = 0
        saveHistory()
    }

    /** Open tabs (url + group) and the groups themselves. */
    class Session(val tabs: List<Pair<String, Long?>>, val active: Int, val groups: List<TabGroup>)

    fun saveSession(tabs: List<Pair<String, Long?>>, active: Int, groups: List<TabGroup>) =
        write(
            "session.json",
            JSONObject()
                .put("tabs", JSONArray().apply { tabs.forEach { (u, g) -> put(JSONObject().put("url", u).put("group", g ?: 0L)) } })
                .put("active", active)
                .put("groups", JSONArray().apply { groups.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) } })
                .toString(),
        )

    fun readSession(): Session = runCatching {
        val o = JSONObject(File(dir, "session.json").readText())
        val a = o.getJSONArray("tabs")
        val tabs = (0 until a.length()).map { i ->
            // 0.1 kept plain addresses
            val item = a.get(i)
            if (item is JSONObject) item.getString("url") to item.optLong("group").takeIf { it > 0 } else a.getString(i) to null
        }
        val g = o.optJSONArray("groups") ?: JSONArray()
        val groups = (0 until g.length()).map { i ->
            val x = g.getJSONObject(i)
            TabGroup(x.getLong("id"), x.optString("name"), x.optInt("color"))
        }
        Session(tabs, o.optInt("active"), groups)
    }.getOrDefault(Session(emptyList(), 0, emptyList()))
}

/** Accent colours offered in Settings → Appearance: light and dark variants. */
object Accents {
    val all: Map<String, Pair<Long, Long>> = linkedMapOf(
        "blue" to (0xFF4778CF to 0xFF8CB4F3),
        "violet" to (0xFF7A5AD6 to 0xFFB59DF6),
        "teal" to (0xFF22897C to 0xFF6FD3C3),
        "green" to (0xFF4C8A2C to 0xFF9AD47A),
        "orange" to (0xFFC5622A to 0xFFF4A576),
        "pink" to (0xFFC2477A to 0xFFF29BBE),
    )
}

/** Tab group colours (index stored in the group). */
val GroupColors = listOf(0xFF4778CF, 0xFF8A63D2, 0xFF2F9E8F, 0xFFD2693C, 0xFFC2477A, 0xFF5C8F2F, 0xFFB8912E, 0xFF6B7280)

/**
 * Network ad and tracker blocking with the bundled EasyList and EasyPrivacy
 * lists ("||host^" rules and their "@@" exceptions). Page loads themselves
 * are never blocked and a site's own hosts are left alone.
 */
object AdBlock {
    @Volatile var enabled = true
    @Volatile private var always: Set<String> = emptySet()
    @Volatile private var thirdParty: Set<String> = emptySet()
    @Volatile private var allowed: Set<String> = emptySet()
    @Volatile var rules = 0
        private set

    private val rule = Regex("^(@@)?\\|\\|([a-z0-9.-]+)\\^(?:\\$(.*))?$")
    private val harmless = setOf(
        "third-party", "3p", "script", "image", "stylesheet", "xmlhttprequest", "subdocument",
        "media", "font", "other", "ping", "websocket", "object", "important",
    )

    fun load(context: Context) = thread(name = "orbit-adblock", isDaemon = true) {
        val block = HashSet<String>(90_000)
        val third = HashSet<String>(20_000)
        val allow = HashSet<String>(4_000)
        for (name in listOf("filters/easylist.txt", "filters/easyprivacy.txt")) {
            runCatching {
                context.assets.open(name).bufferedReader().useLines { lines ->
                    for (raw in lines) {
                        val line = raw.trim()
                        if (line.isEmpty() || line[0] == '!' || line[0] == '[' || line.contains("##") || line.contains("#@#")) continue
                        val m = rule.matchEntire(line.lowercase()) ?: continue
                        val host = m.groupValues[2].trim('.')
                        if (host.isEmpty() || !host.contains('.')) continue
                        val options = m.groupValues[3].split(',').filter { it.isNotBlank() }
                        // rules limited to some sites or with exotic options are skipped: never over-block
                        if (options.any { it !in harmless }) continue
                        when {
                            m.groupValues[1].isNotEmpty() -> allow += host
                            options.any { it == "third-party" || it == "3p" } -> third += host
                            else -> block += host
                        }
                    }
                }
            }
        }
        always = block
        thirdParty = third
        allowed = allow
        rules = block.size + third.size
    }

    private fun matches(set: Set<String>, host: String): Boolean {
        var h = host
        while (true) {
            if (h in set) return true
            val i = h.indexOf('.')
            if (i < 0 || i == h.lastIndex) return false
            h = h.substring(i + 1)
        }
    }

    fun shouldBlock(url: Uri, pageHost: String): Boolean {
        if (!enabled) return false
        val scheme = url.scheme ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = url.host?.lowercase() ?: return false
        if (matches(allowed, host)) return false
        val firstParty = pageHost.isNotEmpty() && Urls.root(host) == Urls.root(pageHost)
        if (firstParty) return false
        return matches(always, host) || matches(thirdParty, host)
    }
}

/** One browser tab; the WebView is created lazily and kept while the tab is open. */
class Tab(val id: Long, val incognito: Boolean, startUrl: String) {
    var url by mutableStateOf(startUrl)
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(100)
    var loading by mutableStateOf(false)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var favicon by mutableStateOf<Bitmap?>(null)
    var thumbnail by mutableStateOf<Bitmap?>(null)
    var blocked by mutableIntStateOf(0)
    var desktop by mutableStateOf(false)
    var group by mutableStateOf<Long?>(null)
    var parent: Long? = null

    /** Page reported a long article (reader mode is offered). */
    var readable by mutableStateOf(false)
    /** A video or audio element is playing. */
    var playing by mutableStateOf(false)
    /** Width / height of the playing video, 0 for sound only. */
    var videoRatio = 0f
    /** A sign-in form with saved logins for this site. */
    var logins by mutableStateOf<List<Login>>(emptyList())
    /** Opened from the offline reading list: local file access is allowed for this load. */
    var offline by mutableStateOf(false)
    /** The original address of a saved (offline) page. */
    var source = ""
    /** How far the page is scrolled, for the auto-hiding bar. */
    var scrollY by mutableIntStateOf(0)

    /** Host of the page, read by the blocker on WebView's network thread. */
    @Volatile var pageHost: String = ""
    var view: WebView? = null

    private val blockedNow = AtomicInteger()
    private val main = Handler(Looper.getMainLooper())

    fun countBlocked() {
        val n = blockedNow.incrementAndGet()
        main.post { blocked = n }
    }

    fun resetBlocked() {
        blockedNow.set(0)
        blocked = 0
    }

    val isNewTab: Boolean get() = url == Urls.NEW_TAB || url.isBlank()
}
