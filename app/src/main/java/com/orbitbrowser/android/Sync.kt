package com.orbitbrowser.android

import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Sync with Orbit on a computer in the same Wi-Fi. The computer shows a QR code
 * (orbit://pair?h=…&p=…&k=…&n=…) with its address and a one-time 256-bit key;
 * both sides send their bookmarks and open tabs encrypted with AES-256-GCM.
 * Nothing goes through a server.
 */
object Sync {
    const val AAD = "orbit-sync-v1"
    private val main = Handler(Looper.getMainLooper())

    fun parse(text: String): Pairing? {
        if (!text.startsWith("orbit://pair?")) return null
        val u = Uri.parse(text)
        val host = u.getQueryParameter("h")?.takeIf { Regex("^[0-9a-zA-Z.:\\[\\]-]{1,64}$").matches(it) } ?: return null
        val port = u.getQueryParameter("p")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val key = u.getQueryParameter("k") ?: return null
        if (runCatching { Base64.decode(key, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP).size }.getOrNull() != 32) return null
        val name = (u.getQueryParameter("n") ?: "").take(60)
        return Pairing(host, port, key, name)
    }

    fun seal(key: ByteArray, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(AAD.toByteArray())
        return iv + c.doFinal(plain)
    }

    fun open(key: ByteArray, sealed: ByteArray): ByteArray {
        require(sealed.size > 12 + 16)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        c.updateAAD(AAD.toByteArray())
        return c.doFinal(sealed, 12, sealed.size - 12)
    }

    /** Result shown to the user: bookmarks added here, tabs received. */
    class Outcome(val added: Int, val tabs: Int, val device: String)

    fun run(browser: Browser, pairing: Pairing, done: (Result<Outcome>) -> Unit) {
        val store = browser.store
        val key = Base64.decode(pairing.key, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val mine = JSONObject()
            .put("v", 1)
            .put("device", "Orbit · " + Build.MODEL.take(40))
            .put("time", System.currentTimeMillis() / 1000)
            .put("bookmarks", JSONArray().apply { store.bookmarks.take(5000).forEach { put(JSONObject().put("url", it.url).put("title", it.title)) } })
            .put("tabs", JSONArray().apply {
                browser.tabs.filter { !it.incognito && it.url.startsWith("http") }.take(500)
                    .forEach { put(JSONObject().put("url", it.url).put("title", it.title)) }
            })
        thread(name = "orbit-sync", isDaemon = true) {
            val result = runCatching {
                val host = if (pairing.host.contains(':') && !pairing.host.startsWith("[")) "[${pairing.host}]" else pairing.host
                val c = (URL("http://$host:${pairing.port}/orbit-sync").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/octet-stream")
                }
                try {
                    c.outputStream.use { it.write(seal(key, mine.toString().toByteArray())) }
                    if (c.responseCode != 200) error("http ${c.responseCode}")
                    val body = c.inputStream.use { it.readBytes() }
                    if (body.size > 16 * 1024 * 1024) error("too big")
                    JSONObject(String(open(key, body)))
                } finally {
                    c.disconnect()
                }
            }
            main.post {
                done(result.mapCatching { theirs -> merge(store, pairing, theirs) })
            }
        }
    }

    private fun merge(store: Store, pairing: Pairing, theirs: JSONObject): Outcome {
        val age = kotlin.math.abs(System.currentTimeMillis() / 1000 - theirs.optLong("time"))
        if (theirs.optInt("v") != 1 || age > 600) error("stale")
        val known = store.bookmarks.map { it.url }.toHashSet()
        var added = 0
        val b = theirs.optJSONArray("bookmarks") ?: JSONArray()
        for (i in 0 until b.length()) {
            val o = b.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (!(url.startsWith("https://") || url.startsWith("http://")) || url.length > 4000 || url in known) continue
            if (store.bookmarks.size >= 5000) break
            store.bookmarks.add(Link(url, o.optString("title").take(300).ifBlank { url }))
            known += url
            added++
        }
        if (added > 0) store.saveBookmarks()
        val t = theirs.optJSONArray("tabs") ?: JSONArray()
        val tabs = (0 until t.length()).mapNotNull { i ->
            val o = t.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (url.startsWith("https://") || url.startsWith("http://")) Link(url, o.optString("title").take(300)) else null
        }.take(500)
        store.remoteTabs.clear()
        store.remoteTabs.addAll(tabs)
        store.remoteDevice = theirs.optString("device").take(60).ifBlank { pairing.name }
        store.remoteTime = System.currentTimeMillis()
        store.saveRemote()
        store.pairing = pairing
        store.saveSettings()
        return Outcome(added, tabs.size, store.remoteDevice)
    }
}
