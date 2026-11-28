package com.orbitbrowser.android

import android.Manifest
import android.app.PictureInPictureParams
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import java.lang.ref.WeakReference

class MainActivity : FragmentActivity() {
    lateinit var store: Store
    lateinit var browser: Browser

    /** Bumped when a tab's WebView had to be recreated, so the page view is attached again. */
    var contentKey by mutableIntStateOf(0)

    /** Showing only the video, in a small window over other apps. */
    var inPip by mutableStateOf(false)

    /** A screen asked for from outside (notification, QR code…). */
    var requested by mutableStateOf<Screen?>(null)

    /** Text read from a QR code, waiting to be handled by the UI. */
    var scanned by mutableStateOf<String?>(null)

    var backgrounded = false
        private set

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val files = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }

    private var permissionDone: ((Boolean) -> Unit)? = null
    private val permissionAsk = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val done = permissionDone
        permissionDone = null
        // location: the approximate one is enough
        val ok = result.isNotEmpty() && result.entries.all { (perm, granted) ->
            granted || perm == Manifest.permission.ACCESS_FINE_LOCATION && result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        }
        done?.invoke(ok)
    }
    private val notificationAsk = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        store = Store(this)
        AdBlock.enabled = store.adblock
        AdBlock.load(this)
        Downloads.init(this, store)
        browser = Browser(this, store)
        MediaControl.browser = WeakReference(browser)
        browser.restore()
        handleIntent(intent)
        setContent { OrbitApp(this) }
        Updates.check(this, store, manual = false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (BuildConfig.DEBUG) {
            // automated tests only (debug builds): stand-ins for the camera and GitHub
            intent.getStringExtra("orbit_test_update_api")?.let { Updates.testApi = it }
            intent.getStringExtra("orbit_test_qr")?.let { scanned = it }
        }
        if (intent.action == ACTION_DOWNLOADS) requested = Screen.Downloads
        val target: String? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            Intent.ACTION_WEB_SEARCH -> intent.getStringExtra(SearchManager.QUERY)?.let { Urls.resolve(it, store.engine) }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                val link = Regex("https?://\\S+").find(text)?.value
                link ?: Urls.resolve(text, store.engine)
            }
            else -> null
        }
        if (target != null && target != Urls.NEW_TAB) browser.open(target)
        // an intent is consumed once, not again after a configuration change
        setIntent(Intent(Intent.ACTION_MAIN))
    }

    override fun onResume() {
        super.onResume()
        backgrounded = false
        browser.active?.view?.onResume()
        MediaService.stop(this)
    }

    override fun onPause() {
        browser.active?.let { browser.capture(it) }
        val keep = store.backgroundPlay && browser.active?.playing == true
        if (!keep && !isInPictureInPictureMode) browser.active?.view?.onPause()
        browser.saveSession()
        super.onPause()
    }

    private var pipClosed = false

    override fun onStop() {
        super.onStop()
        backgrounded = true
        if (isInPictureInPictureMode) return
        if (store.incognitoLock && browser.tabs.any { it.incognito } && Lock.available(this)) browser.incognitoLocked = true
        if (pipClosed) {
            pipClosed = false
            return
        }
        mediaChanged()
    }

    /** Keeps a page playing with a notification while Orbit is in the background. */
    fun mediaChanged() {
        if (!backgrounded || isInPictureInPictureMode) return
        val tab = browser.playingTab
        if (tab != null && store.backgroundPlay) MediaService.start(this, MediaControl.title.ifBlank { tab.title })
        else if (!MediaControl.paused) MediaService.stop(this)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val tab = browser.playingTab ?: return
        // a playing video goes on in a small window when the user leaves Orbit
        if (browser.fullscreen != null || tab.videoRatio > 0f && tab.id == browser.activeId) enterPip()
    }

    fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val r = browser.playingTab?.videoRatio?.takeIf { it > 0f } ?: (16f / 9f)
        runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational((r * 1000).toInt(), 1000)).build())
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (browser.fullscreen == null) browser.pip(isInPictureInPictureMode)
        // leaving the small window while Orbit is not on screen means it was closed:
        // the video stops, like in other browsers
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            pipClosed = true
            browser.media("pause")
        }
    }

    fun chooseFile(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        fileCallback?.onReceiveValue(null)
        fileCallback = callback
        return try {
            files.launch(params.createIntent())
            true
        } catch (_: Exception) {
            fileCallback = null
            false
        }
    }

    /** Android permissions Orbit itself needs for a site the user allowed. */
    fun askPermissions(perms: List<String>, done: (Boolean) -> Unit) {
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return done(true)
        // location: approximate access is enough
        if (missing == listOf(Manifest.permission.ACCESS_FINE_LOCATION)) return done(true)
        permissionDone?.invoke(false)
        permissionDone = done
        runCatching { permissionAsk.launch(missing.toTypedArray()) }.onFailure { permissionDone = null; done(false) }
    }

    /** Download and playback notifications (Android 13+ asks once). */
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notificationAsk.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    /** Hides the status and navigation bars while a video plays full screen. */
    fun immersive(on: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** No screenshots and a blank preview in recent apps while incognito tabs are on screen. */
    fun secure(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun refreshContent() {
        contentKey++
    }

    companion object {
        const val ACTION_DOWNLOADS = "com.orbitbrowser.android.DOWNLOADS"
    }
}
