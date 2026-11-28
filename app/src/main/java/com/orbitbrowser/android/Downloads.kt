package com.orbitbrowser.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** One file Orbit downloads itself (pause, resume, Wi-Fi only). */
class Download(
    val id: Long,
    val url: String,
    var name: String,
    val mime: String,
    val agent: String,
    val cookie: String?,
    val time: Long,
) {
    var total by mutableLongStateOf(-1L)
    var done by mutableLongStateOf(0L)

    /** queued, running, paused, wifi, done, failed */
    var status by mutableStateOf("queued")
    var uri: String? = null
    @Volatile var stop = false

    val progress: Float get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
}

object Downloads {
    val list = mutableStateListOf<Download>()
    private lateinit var app: Context
    private lateinit var store: Store
    private val main = Handler(Looper.getMainLooper())
    private var nextId = 1L
    private var ready = false

    fun init(context: Context, store: Store) {
        if (ready) return
        ready = true
        app = context.applicationContext
        this.store = store
        runCatching {
            val a = JSONArray(File(app.filesDir, "downloads.json").readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val d = Download(o.getLong("id"), o.getString("url"), o.getString("name"), o.optString("mime"), o.optString("agent"), o.optString("cookie").ifEmpty { null }, o.optLong("time"))
                d.total = o.optLong("total", -1)
                d.done = o.optLong("done")
                d.uri = o.optString("uri").ifEmpty { null }
                // Orbit was closed during a download: it waits to be resumed
                d.status = o.optString("status").let { if (it == "running" || it == "queued") "paused" else it }
                list.add(d)
                nextId = maxOf(nextId, d.id + 1)
            }
        }
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
                    main.post { list.filter { it.status == "wifi" }.forEach { start(it) } }
                }
            }
        })
    }

    private fun metered(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return true
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun save() {
        val a = JSONArray()
        list.take(300).forEach { d ->
            a.put(
                JSONObject().put("id", d.id).put("url", d.url).put("name", d.name).put("mime", d.mime).put("agent", d.agent)
                    .put("cookie", d.cookie ?: "").put("time", d.time).put("total", d.total).put("done", d.done)
                    .put("uri", d.uri ?: "").put("status", d.status),
            )
        }
        store.write("downloads.json", a.toString())
    }

    fun add(url: String, name: String, mime: String, agent: String, cookie: String?): Download {
        val d = Download(nextId++, url, name.replace('/', '_').take(180), mime.ifBlank { "application/octet-stream" }, agent, cookie, System.currentTimeMillis())
        list.add(0, d)
        save()
        start(d)
        return d
    }

    val running: Int get() = list.count { it.status == "running" }

    fun start(d: Download) {
        if (d.status == "running" || d.status == "done") return
        if (store.wifiOnly && metered()) {
            d.status = "wifi"
            save()
            return
        }
        d.stop = false
        d.status = "running"
        save()
        DownloadService.update(app)
        thread(name = "orbit-download-${d.id}", isDaemon = true) { run(d) }
    }

    fun pause(d: Download) {
        if (d.status == "running") d.stop = true
        else if (d.status == "wifi" || d.status == "queued") { d.status = "paused"; save() }
    }

    fun remove(d: Download, deleteFile: Boolean) {
        d.stop = true
        if (deleteFile || d.status != "done") d.uri?.let { u -> runCatching { app.contentResolver.delete(Uri.parse(u), null, null) } }
        list.remove(d)
        save()
        DownloadService.update(app)
    }

    fun clearFinished() {
        list.removeAll { it.status == "done" || it.status == "failed" }
        save()
    }

    fun open(context: Context, d: Download): Boolean {
        val u = d.uri ?: return false
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), d.mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }

    private fun ui(block: () -> Unit) = main.post(block)

    private fun run(d: Download) {
        val resolver = app.contentResolver
        var conn: HttpURLConnection? = null
        try {
            var uri = d.uri?.let { Uri.parse(it) }
            if (uri == null) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, d.name)
                    put(MediaStore.Downloads.MIME_TYPE, d.mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no file")
                d.uri = uri.toString()
                // the system may rename it ("file (1).pdf")
                resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) { val n = c.getString(0); ui { d.name = n } }
                }
            }
            val start = d.done
            conn = (URL(d.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", d.agent)
                d.cookie?.let { setRequestProperty("Cookie", it) }
                if (start > 0) setRequestProperty("Range", "bytes=$start-")
            }
            val code = conn.responseCode
            if (code !in 200..299) error("http $code")
            val resume = start > 0 && code == 206
            val length = conn.contentLengthLong
            val total = if (length < 0) -1L else if (resume) start + length else length
            var done = if (resume) start else 0L
            ui { d.total = total; d.done = done }
            resolver.openOutputStream(uri, if (resume) "wa" else "wt")!!.use { out ->
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    var shown = 0L
                    while (!d.stop) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - shown > 250) {
                            shown = now
                            val v = done
                            ui { d.done = v }
                            DownloadService.update(app)
                        }
                    }
                }
            }
            val v = done
            if (d.stop) {
                ui { d.done = v; d.status = "paused"; save(); DownloadService.update(app) }
                return
            }
            if (total > 0 && done != total) error("short")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            ui {
                d.done = v
                if (d.total < 0) d.total = v
                d.status = "done"
                save()
                DownloadService.update(app)
                DownloadService.finished(app, d)
            }
        } catch (e: Exception) {
            ui {
                // lost Wi-Fi while "Wi-Fi only" is on: it continues on its own later
                d.status = if (store.wifiOnly && metered()) "wifi" else if (d.stop) "paused" else "failed"
                save()
                DownloadService.update(app)
            }
        } finally {
            conn?.disconnect()
        }
    }
}

/** Keeps Orbit alive while files download and shows their progress. */
class DownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        active = false
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val running = Downloads.list.filter { it.status == "running" }
        // a service started as "foreground" must say so first, even when it is about to stop
        val n = progress(this, running)
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n)
        }
        active = running.isNotEmpty()
        if (running.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 41
        private const val CHANNEL = "downloads"
        private var lastUpdate = 0L
        @Volatile private var active = false

        fun channel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW))
            }
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun progress(context: Context, running: List<Download>): Notification {
            channel(context)
            val total = running.sumOf { maxOf(it.total, 0L) }
            val done = running.sumOf { it.done }
            val title = if (running.size == 1) running[0].name else context.getString(R.string.downloading_n, running.size)
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(if (total > 0) "${Format.size(done)} / ${Format.size(total)}" else Format.size(done))
                .setProgress(100, if (total > 0) (done * 100 / total).toInt() else 0, total <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(context))
                .build()
        }

        fun update(context: Context) {
            val now = System.currentTimeMillis()
            val any = Downloads.list.any { it.status == "running" }
            if (!any && !active) return
            if (any && now - lastUpdate < 700) return
            lastUpdate = now
            runCatching {
                if (any) context.startForegroundService(Intent(context, DownloadService::class.java))
                else context.startService(Intent(context, DownloadService::class.java))
            }
        }

        fun finished(context: Context, d: Download) {
            channel(context)
            val n = Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(d.name)
                .setContentText(context.getString(R.string.download_done))
                .setAutoCancel(true)
                .setContentIntent(openApp(context))
                .build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(1000 + d.id.toInt(), n) }
        }
    }
}

object Format {
    /** "just now" for the last minute, then "5 minutes ago", "Yesterday"… */
    fun ago(context: Context, time: Long): String =
        if (System.currentTimeMillis() - time in 0 until 60_000) context.getString(R.string.just_now)
        else android.text.format.DateUtils.getRelativeTimeSpanString(time).toString()

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
        else -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    }
}
