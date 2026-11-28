package com.orbitbrowser.android

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A page saved for later, readable without internet (a web archive in Orbit's storage). */
data class Saved(val id: String, val url: String, val title: String, val time: Long, val size: Long, val read: Boolean = false)

class ReadingList(context: Context) {
    val dir = File(context.filesDir, "offline").apply { mkdirs() }
    private val file = File(context.filesDir, "reading.json")
    val items = mutableStateListOf<Saved>()

    init {
        runCatching {
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val s = Saved(o.getString("id"), o.getString("url"), o.optString("title"), o.optLong("time"), o.optLong("size"), o.optBoolean("read"))
                if (fileOf(s).exists()) items.add(s)
            }
        }
    }

    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("url", it.url).put("title", it.title).put("time", it.time).put("size", it.size).put("read", it.read)) }
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(file)
        }
    }

    fun fileOf(s: Saved) = File(dir, s.id + ".mht")

    fun newFile(): Pair<String, File> {
        val id = UUID.randomUUID().toString()
        return id to File(dir, "$id.mht")
    }

    /** Only Orbit's own saved pages may be opened from local storage. */
    fun owns(path: String): Boolean = runCatching {
        File(path).canonicalFile.parentFile == dir.canonicalFile && path.endsWith(".mht")
    }.getOrDefault(false)

    fun added(id: String, url: String, title: String) {
        val f = File(dir, "$id.mht")
        if (!f.exists()) return
        // saved again: the newer copy replaces the old one
        items.filter { it.url == url }.forEach { fileOf(it).delete() }
        items.removeAll { it.url == url }
        items.add(0, Saved(id, url, title.ifBlank { url }, System.currentTimeMillis(), f.length()))
        save()
    }

    fun has(url: String) = items.any { it.url == url }

    fun markRead(s: Saved) {
        val i = items.indexOfFirst { it.id == s.id }
        if (i >= 0 && !items[i].read) {
            items[i] = items[i].copy(read = true)
            save()
        }
    }

    fun remove(s: Saved) {
        fileOf(s).delete()
        items.removeAll { it.id == s.id }
        save()
    }

    fun clear() {
        items.forEach { fileOf(it).delete() }
        items.clear()
        save()
    }
}
