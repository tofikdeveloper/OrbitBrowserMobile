package com.orbitbrowser.android

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/** A newer Orbit for Android found on GitHub. */
data class Release(val version: String, val url: String, val size: Long, val digest: String?, val page: String)

/**
 * Updates from the Orbit GitHub releases: the APK is downloaded, checked
 * (size, SHA-256, package name, same signing key, newer version) and handed to
 * Android's installer, which asks the user to confirm.
 */
object Updates {
    private const val API = "https://api.github.com/repos/tofikdeveloper/OrbitBrowserMobile/releases?per_page=30"
    private const val DOWNLOADS = "https://github.com/tofikdeveloper/OrbitBrowserMobile/releases/download/"
    private val asset = Regex("^Orbit-Browser-Mobile-(\\d+)\\.(\\d+)\\.(\\d+)\\.apk$")

    /** idle, checking, latest, available, downloading, permission, installing, error */
    var status by mutableStateOf("idle")
    var release by mutableStateOf<Release?>(null)
    var progress by mutableStateOf(0f)
    var error by mutableStateOf("")

    /** Debug builds only: a local stand-in for the GitHub API in tests. */
    var testApi: String? = null

    private val main = Handler(Looper.getMainLooper())

    fun parse(v: String): List<Int>? = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)").find(v)?.groupValues?.drop(1)?.map { it.toInt() }

    fun newer(a: String, b: String): Boolean {
        val x = parse(a) ?: return false
        val y = parse(b) ?: return true
        for (i in 0..2) if (x[i] != y[i]) return x[i] > y[i]
        return false
    }

    /** Newest Android asset in a GitHub releases listing (desktop releases are skipped). */
    fun pick(json: String, testHosts: Boolean): Release? {
        val releases = JSONArray(json)
        var best: Release? = null
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val assets = r.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val m = asset.matchEntire(a.optString("name")) ?: continue
                val url = a.optString("browser_download_url")
                val okUrl = url.startsWith(DOWNLOADS) || (testHosts && url.startsWith("http://10.0.2.2:"))
                val size = a.optLong("size")
                if (!okUrl || size <= 0 || size > 300L * 1024 * 1024) continue
                val version = m.groupValues.drop(1).joinToString(".")
                val digest = a.optString("digest").removePrefix("sha256:").lowercase().takeIf { it.length == 64 }
                if (best == null || newer(version, best.version)) best = Release(version, url, size, digest, r.optString("html_url"))
            }
        }
        return best
    }

    fun check(context: Context, store: Store, manual: Boolean) {
        if (status == "checking" || status == "downloading" || status == "installing") return
        if (!manual && (!store.autoUpdate || System.currentTimeMillis() - store.lastUpdateCheck < 12 * 3600_000L)) return
        status = "checking"
        val api = if (BuildConfig.DEBUG) testApi ?: API else API
        thread(name = "orbit-update-check", isDaemon = true) {
            val result = runCatching {
                val c = (URL(api).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Orbit-Browser-Mobile/" + BuildConfig.VERSION_NAME)
                }
                try {
                    if (c.responseCode != 200) error("http ${c.responseCode}")
                    pick(c.inputStream.bufferedReader().readText(), BuildConfig.DEBUG && testApi != null)
                } finally {
                    c.disconnect()
                }
            }
            main.post {
                store.lastUpdateCheck = System.currentTimeMillis()
                store.saveSettings()
                result.onSuccess { r ->
                    if (r != null && newer(r.version, BuildConfig.VERSION_NAME)) {
                        release = r
                        status = "available"
                    } else {
                        release = null
                        status = "latest"
                    }
                }.onFailure {
                    status = if (manual) "error" else "idle"
                    error = context.getString(R.string.update_error_net)
                }
            }
        }
    }

    fun install(activity: MainActivity) {
        val r = release ?: return
        if (status == "downloading" || status == "installing") return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            status = "permission"
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName)))
            }
            return
        }
        if (r.digest == null) {
            status = "error"
            error = activity.getString(R.string.update_error_digest)
            return
        }
        status = "downloading"
        progress = 0f
        val app = activity.applicationContext
        thread(name = "orbit-update", isDaemon = true) {
            val result = runCatching {
                val dir = File(app.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
                val file = File(dir, "Orbit-Browser-Mobile-${r.version}.apk")
                val c = (URL(r.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Orbit-Browser-Mobile/" + BuildConfig.VERSION_NAME)
                }
                val sha = MessageDigest.getInstance("SHA-256")
                var total = 0L
                try {
                    if (c.responseCode != 200) error(app.getString(R.string.update_error_net))
                    c.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > r.size) break
                                sha.update(buf, 0, n)
                                out.write(buf, 0, n)
                                val p = total.toFloat() / r.size
                                main.post { progress = p }
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                val hash = sha.digest().joinToString("") { "%02x".format(it) }
                if (total != r.size || hash != r.digest) {
                    file.delete()
                    error(app.getString(R.string.update_error_damaged))
                }
                verify(app, file)
                file
            }
            main.post {
                result.onSuccess { file -> commit(app, file) }
                    .onFailure { e ->
                        status = "error"
                        error = e.message ?: app.getString(R.string.update_error_damaged)
                    }
            }
        }
    }

    /** Same app, signed with the same key, and really newer. */
    private fun verify(context: Context, file: File) {
        val pm = context.packageManager
        val apk = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: error(context.getString(R.string.update_error_damaged))
        val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val theirs = apk.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        val ours = mine.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
        if (apk.packageName != context.packageName || theirs.isEmpty() || theirs != ours) {
            file.delete()
            error(context.getString(R.string.update_error_signature))
        }
        if (apk.longVersionCode <= mine.longVersionCode) {
            file.delete()
            error(context.getString(R.string.update_error_old))
        }
    }

    private fun commit(context: Context, file: File) {
        status = "installing"
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("orbit.apk", 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val intent = PendingIntent.getBroadcast(
                    context, 7, Intent(context, InstallReceiver::class.java),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(intent.intentSender)
            }
        }.onFailure {
            status = "error"
            error = context.getString(R.string.update_error_install)
        }
    }

    fun failed(message: String) {
        main.post {
            status = "error"
            error = message
        }
    }

    fun dismissed() {
        main.post { if (status == "installing") status = "available" }
    }
}

/** Android installer answers: ask the user to confirm, or report a failure. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updates.dismissed()
            else -> Updates.failed(context.getString(R.string.update_error_install))
        }
    }
}
