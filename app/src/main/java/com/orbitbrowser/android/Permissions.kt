package com.orbitbrowser.android

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject
import java.io.File

/** What a page asked for: Orbit's own card over the page, never the system's or WebView's. */
sealed class Prompt(val id: Long, val tabId: Long, val origin: String) {
    class Password(id: Long, tabId: Long, origin: String, val user: String, val pass: String, val update: Boolean) : Prompt(id, tabId, origin)

    /** kinds: "camera", "mic", "location". answer(allow, remember) */
    class Permission(id: Long, tabId: Long, origin: String, val kinds: List<String>, val answer: (Boolean, Boolean) -> Unit) : Prompt(id, tabId, origin)
}

/** Per-site camera / microphone / location decisions (permissions.json). */
class SitePermissions(context: Context) {
    private val file = File(context.filesDir, "permissions.json")

    /** origin → kind → "allow" | "block" */
    val sites = mutableStateMapOf<String, Map<String, String>>()

    init {
        runCatching {
            val o = JSONObject(file.readText())
            for (origin in o.keys()) {
                val k = o.getJSONObject(origin)
                sites[origin] = k.keys().asSequence().associateWith { k.getString(it) }.filterValues { it == "allow" || it == "block" }
            }
        }
    }

    private fun save() {
        val o = JSONObject()
        sites.forEach { (origin, kinds) -> if (kinds.isNotEmpty()) o.put(origin, JSONObject(kinds)) }
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(file)
        }
    }

    fun get(origin: String, kind: String): String? = sites[origin]?.get(kind)

    fun set(origin: String, kind: String, value: String?) {
        val now = (sites[origin] ?: emptyMap()).toMutableMap()
        if (value == null) now.remove(kind) else now[kind] = value
        if (now.isEmpty()) sites.remove(origin) else sites[origin] = now
        save()
    }

    fun forget(origin: String) {
        sites.remove(origin)
        save()
    }

    fun clear() {
        sites.clear()
        save()
    }
}
