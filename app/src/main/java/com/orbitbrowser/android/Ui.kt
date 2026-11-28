package com.orbitbrowser.android

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.File
import kotlin.math.abs

/** Orbit's desktop palette, carried over to Android. */
data class OrbitColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentInk: Color,
    val border: Color,
    val dark: Boolean,
)

val LightColors = OrbitColors(
    bg = Color(0xFFF5F5F7), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFECEDF1),
    text = Color(0xFF1B1D21), muted = Color(0xFF656B76), accent = Color(0xFF4778CF),
    accentInk = Color.White, border = Color(0x1F1B1D21), dark = false,
)
val DarkColors = OrbitColors(
    bg = Color(0xFF1B1D21), surface = Color(0xFF24272D), surface2 = Color(0xFF30343B),
    text = Color(0xFFECEEF2), muted = Color(0xFF9EA5B0), accent = Color(0xFF8CB4F3),
    accentInk = Color(0xFF101722), border = Color(0x24FFFFFF), dark = true,
)
val IncognitoColors = OrbitColors(
    bg = Color(0xFF17141F), surface = Color(0xFF221D2E), surface2 = Color(0xFF2E2840),
    text = Color(0xFFEDE9F6), muted = Color(0xFFA69EBB), accent = Color(0xFFB59DF6),
    accentInk = Color(0xFF17121F), border = Color(0x26FFFFFF), dark = true,
)

/** The palette with the accent colour picked in Settings → Appearance. */
fun OrbitColors.accented(key: String): OrbitColors {
    val pair = Accents.all[key] ?: return this
    return copy(accent = Color(if (dark) pair.second else pair.first), accentInk = if (dark) Color(0xFF101722) else Color.White)
}

val LocalOrbit = staticCompositionLocalOf { LightColors }

enum class Screen { Browser, Tabs, Bookmarks, History, Settings, Downloads, Passwords, Permissions, Reading, Reader, Scanner }

@Composable
fun OrbitTheme(colors: OrbitColors, content: @Composable () -> Unit) {
    val scheme = if (colors.dark) {
        darkColorScheme(
            primary = colors.accent, onPrimary = colors.accentInk, background = colors.bg, surface = colors.surface,
            onSurface = colors.text, onBackground = colors.text, surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.muted, surfaceContainerLow = colors.surface, surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface2, surfaceContainerHighest = colors.surface2, outline = colors.border,
        )
    } else {
        lightColorScheme(
            primary = colors.accent, onPrimary = colors.accentInk, background = colors.bg, surface = colors.surface,
            onSurface = colors.text, onBackground = colors.text, surfaceVariant = colors.surface2,
            onSurfaceVariant = colors.muted, surfaceContainerLow = colors.surface, surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface2, surfaceContainerHighest = colors.surface2, outline = colors.border,
        )
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !colors.dark
            isAppearanceLightNavigationBars = !colors.dark
        }
    }
    CompositionLocalProvider(LocalOrbit provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
fun OrbitApp(activity: MainActivity) {
    val browser = activity.browser
    val store = activity.store
    val tab = browser.active
    val dark = when (store.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    var screen by rememberSaveable { mutableStateOf(Screen.Browser) }
    var omnibox by remember { mutableStateOf(false) }
    // the Enter that submits an address must not "click" the bar again once the editor closes
    var omniboxClosed by remember { mutableLongStateOf(0L) }
    var menu by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var switcherIncognito by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf<Article?>(null) }
    var syncState by remember { mutableStateOf<String?>(null) }
    var syncRunning by remember { mutableStateOf(false) }
    var scanText by remember { mutableStateOf<String?>(null) }
    val base = if (dark) DarkColors else LightColors
    val colors = when {
        tab?.incognito == true && screen == Screen.Browser -> IncognitoColors
        screen == Screen.Tabs && switcherIncognito -> IncognitoColors
        else -> base.accented(store.accent)
    }
    val incognitoOnScreen = colors == IncognitoColors
    SideEffect { activity.secure(incognitoOnScreen) }

    LaunchedEffect(activity.requested) {
        activity.requested?.let { screen = it; activity.requested = null }
    }

    fun syncWith(pairing: Pairing) {
        syncState = activity.getString(R.string.sync_running, pairing.name.ifBlank { pairing.host })
        syncRunning = true
        Sync.run(browser, pairing) { result ->
            syncRunning = false
            syncState = result.fold(
                onSuccess = { activity.getString(R.string.sync_done, it.device, it.added, it.tabs) },
                onFailure = { activity.getString(R.string.sync_failed) },
            )
        }
    }

    fun scannedText(text: String) {
        val pairing = Sync.parse(text.trim())
        when {
            pairing != null -> { screen = Screen.Browser; syncWith(pairing) }
            text.startsWith("https://") || text.startsWith("http://") -> { screen = Screen.Browser; browser.open(text.trim()) }
            else -> { screen = Screen.Browser; scanText = text }
        }
    }

    LaunchedEffect(activity.scanned) {
        activity.scanned?.let { activity.scanned = null; scannedText(it) }
    }

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * store.uiScale)) {
        OrbitTheme(colors) {
            val c = LocalOrbit.current
            if (activity.inPip) {
                // only the video, in the small window
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    val full = browser.fullscreen
                    if (full != null) FullscreenView(full) else if (tab != null && !tab.isNewTab) key(tab.id, activity.contentKey) { WebContent(browser, tab, gestures = false) }
                }
                return@OrbitTheme
            }
            Box(Modifier.fillMaxSize().background(c.bg)) {
                when (screen) {
                    Screen.Browser -> BrowserScreen(
                        activity, tab, dark,
                        finding = finding,
                        onFindClose = { finding = false; browser.find("") },
                        onAddress = { if (SystemClock.uptimeMillis() - omniboxClosed > 600) omnibox = true },
                        onTabs = {
                            tab?.let { browser.capture(it) }
                            switcherIncognito = tab?.incognito == true
                            screen = Screen.Tabs
                        },
                        onMenu = { menu = true },
                        onReader = { t ->
                            browser.reader(t) { a ->
                                if (a != null) { article = a; screen = Screen.Reader } else browser.toast(R.string.reader_unavailable)
                            }
                        },
                        blocked = omnibox || menu,
                    )
                    Screen.Tabs -> TabSwitcher(activity, switcherIncognito, { switcherIncognito = it }) { screen = Screen.Browser }
                    Screen.Bookmarks -> LinkList(
                        title = stringResource(R.string.bookmarks),
                        links = store.bookmarks,
                        empty = stringResource(R.string.empty_bookmarks),
                        onOpen = { browser.navigate(it.url); screen = Screen.Browser },
                        onRemove = { store.toggleBookmark(it.url, it.title) },
                        onBack = { screen = Screen.Browser },
                    )
                    Screen.History -> LinkList(
                        title = stringResource(R.string.history),
                        links = store.history,
                        empty = stringResource(R.string.empty_history),
                        onOpen = { browser.navigate(it.url); screen = Screen.Browser },
                        onRemove = { link -> store.history.remove(link); store.flush() },
                        onBack = { screen = Screen.Browser },
                        clear = stringResource(R.string.clear_history) to { store.history.clear(); store.flush() },
                        icon = Icons.Filled.History,
                    )
                    Screen.Settings -> SettingsPage(activity, onScreen = { screen = it }, onSync = { p -> syncWith(p) }) { screen = Screen.Browser }
                    Screen.Downloads -> DownloadsPage(activity) { screen = Screen.Browser }
                    Screen.Passwords -> PasswordsPage(activity) { screen = Screen.Settings }
                    Screen.Permissions -> PermissionsPage(activity) { screen = Screen.Settings }
                    Screen.Reading -> ReadingPage(activity, onOpen = { browser.openOffline(it); screen = Screen.Browser }) { screen = Screen.Browser }
                    Screen.Reader -> article?.let { ReaderScreen(it, dark) { screen = Screen.Browser } } ?: run { screen = Screen.Browser }
                    Screen.Scanner -> ScannerScreen(activity, onResult = { scannedText(it) }) { screen = Screen.Browser }
                }
                if (screen != Screen.Browser) {
                    BackHandler {
                        screen = when (screen) {
                            Screen.Passwords, Screen.Permissions -> Screen.Settings
                            else -> Screen.Browser
                        }
                    }
                }

                if (omnibox) {
                    Omnibox(browser, store, tab, top = store.barTop, onScan = { omnibox = false; screen = Screen.Scanner }) {
                        omnibox = false
                        omniboxClosed = SystemClock.uptimeMillis()
                    }
                }
                if (menu && tab != null) {
                    MenuSheet(
                        activity = activity,
                        tab = tab,
                        onDismiss = { menu = false },
                        onScreen = { menu = false; screen = it },
                        onFind = { menu = false; finding = true },
                        onReader = {
                            menu = false
                            browser.reader(tab) { a ->
                                if (a != null) { article = a; screen = Screen.Reader } else browser.toast(R.string.reader_unavailable)
                            }
                        },
                    )
                }
                browser.fullscreen?.let { view ->
                    FullscreenView(view)
                    BackHandler { browser.exitFullscreen() }
                }
                syncState?.let { text ->
                    val running = syncRunning
                    AlertDialog(
                        onDismissRequest = { syncState = null },
                        title = { Text(stringResource(R.string.sync_title)) },
                        text = { Text(text) },
                        confirmButton = {
                            TextButton(onClick = { syncState = null }) { Text(stringResource(R.string.ok), color = c.accent) }
                        },
                        dismissButton = if (!running && store.remoteTabs.isNotEmpty()) {
                            {
                                TextButton(onClick = { syncState = null; switcherIncognito = false; screen = Screen.Tabs; browser.showRemote = true }) {
                                    Text(stringResource(R.string.sync_show_tabs), color = c.muted)
                                }
                            }
                        } else null,
                        containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
                    )
                }
                scanText?.let { text ->
                    AlertDialog(
                        onDismissRequest = { scanText = null },
                        title = { Text(stringResource(R.string.scan_qr)) },
                        text = { Text(text.take(600)) },
                        confirmButton = {
                            TextButton(onClick = { scanText = null; browser.open(Urls.resolve(text, store.engine)) }) {
                                Text(stringResource(R.string.scan_search), color = c.accent)
                            }
                        },
                        dismissButton = { TextButton(onClick = { scanText = null }) { Text(stringResource(R.string.close), color = c.muted) } },
                        containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun FullscreenView(view: android.view.View) {
    AndroidView(
        factory = { ctx -> FrameLayout(ctx).apply { setBackgroundColor(android.graphics.Color.BLACK) } },
        update = { frame ->
            if (view.parent !== frame) {
                (view.parent as? ViewGroup)?.removeView(view)
                frame.removeAllViews()
                frame.addView(view, FrameLayout.LayoutParams(-1, -1))
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun BrowserScreen(
    activity: MainActivity,
    tab: Tab?,
    dark: Boolean,
    finding: Boolean,
    onFindClose: () -> Unit,
    onAddress: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    onReader: (Tab) -> Unit,
    blocked: Boolean,
) {
    val browser = activity.browser
    val store = activity.store
    val top = store.barTop
    val showBar = !(browser.barHidden && store.autoHide) || finding || tab == null || tab.isNewTab || tab.loading
    Column(Modifier.fillMaxSize().imePadding()) {
        val bar: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = showBar,
                enter = expandVertically(expandFrom = if (top) Alignment.Bottom else Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = if (top) Alignment.Bottom else Alignment.Top) + fadeOut(),
            ) {
                Toolbar(browser, tab, top, onAddress, onTabs, onMenu, onReader)
            }
            if (!showBar) Spacer(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
        }
        if (top) bar()
        if (top && finding && tab != null && !tab.isNewTab) FindBar(browser, onFindClose)
        Box(
            Modifier.weight(1f).fillMaxWidth().then(if (top) Modifier else Modifier.statusBarsPadding()),
        ) {
            when {
                tab != null && tab.incognito && browser.incognitoLocked -> LockedPane(activity)
                tab == null || tab.isNewTab -> NewTabPage(activity, tab?.incognito == true, dark, onAddress)
                else -> key(tab.id, activity.contentKey) { WebContent(browser, tab, gestures = true) }
            }
            val prompt = tab?.let { t -> browser.prompts.firstOrNull { it.tabId == t.id } }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp)) {
                if (prompt != null && !(tab.incognito && browser.incognitoLocked)) {
                    PromptCard(browser, prompt)
                } else if (tab != null && tab.logins.isNotEmpty()) {
                    FillChip(browser, tab)
                }
            }
        }
        if (!top && finding && tab != null && !tab.isNewTab) FindBar(browser, onFindClose)
        if (!top) bar()
    }
    BackHandler(enabled = !blocked && browser.fullscreen == null) {
        if (finding) onFindClose() else browser.back()
    }
}

@Composable
private fun LockedPane(activity: MainActivity) {
    val c = LocalOrbit.current
    val title = stringResource(R.string.incognito_unlock_title)
    LaunchedEffect(Unit) { Lock.ask(activity, title) { activity.browser.incognitoLocked = false } }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(c.surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Lock, null, tint = c.accent, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.incognito_locked), color = c.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.incognito_locked_desc), color = c.muted, fontSize = 14.sp)
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.clip(RoundedCornerShape(22.dp)).background(c.accent)
                .clickable { Lock.ask(activity, title) { activity.browser.incognitoLocked = false } }
                .padding(horizontal = 22.dp, vertical = 12.dp),
        ) { Text(stringResource(R.string.unlock), color = c.accentInk, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun PromptCard(browser: Browser, prompt: Prompt) {
    val c = LocalOrbit.current
    val host = Urls.host(prompt.origin).ifEmpty { prompt.origin }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface)
            .border(1.dp, c.border, RoundedCornerShape(20.dp)).padding(16.dp),
    ) {
        when (prompt) {
            is Prompt.Password -> {
                var user by remember(prompt.id) { mutableStateOf(prompt.user) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Key, null, tint = c.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(if (prompt.update) R.string.password_update_q else R.string.password_save_q, host),
                        color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (user.isEmpty()) Text(stringResource(R.string.password_user), color = c.muted, fontSize = 15.sp)
                    BasicTextField(
                        value = user, onValueChange = { user = it.take(200) }, singleLine = true,
                        textStyle = TextStyle(color = c.text, fontSize = 15.sp), cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("•".repeat(prompt.pass.length.coerceAtMost(16)), color = c.muted, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp, top = 4.dp))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { browser.answerPassword(prompt, save = false, never = true) }) {
                        Text(stringResource(R.string.password_never), color = c.muted)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { browser.answerPassword(prompt, save = false, never = false) }) {
                        Text(stringResource(R.string.not_now), color = c.muted)
                    }
                    AccentButton(stringResource(if (prompt.update) R.string.password_update else R.string.password_save)) {
                        browser.answerPassword(prompt, save = true, never = false, user = user)
                    }
                }
            }
            is Prompt.Permission -> {
                var remember by remember(prompt.id) { mutableStateOf(true) }
                val incognito = browser.tabs.firstOrNull { it.id == prompt.tabId }?.incognito == true
                val what = prompt.kinds.map {
                    stringResource(
                        when (it) {
                            "camera" -> R.string.perm_camera
                            "mic" -> R.string.perm_mic
                            else -> R.string.perm_location
                        },
                    )
                }.joinToString(stringResource(R.string.and_sep))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (prompt.kinds.first()) {
                            "camera" -> Icons.Filled.Videocam
                            "mic" -> Icons.Filled.Mic
                            else -> Icons.Filled.LocationOn
                        },
                        null, tint = c.accent, modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.perm_question, host, what), color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                if (!incognito) {
                    Row(Modifier.clickable { remember = !remember }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(remember, { remember = it }, colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.accentInk))
                        Text(stringResource(R.string.perm_remember), color = c.muted, fontSize = 14.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { browser.answer(prompt, false, remember && !incognito) }) {
                        Text(stringResource(R.string.perm_block), color = c.muted)
                    }
                    AccentButton(stringResource(R.string.perm_allow)) { browser.answer(prompt, true, remember && !incognito) }
                }
            }
        }
    }
}

@Composable
fun AccentButton(label: String, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.clip(RoundedCornerShape(20.dp)).background(c.accent).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
    ) { Text(label, color = c.accentInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
}

@Composable
private fun FillChip(browser: Browser, tab: Tab) {
    val c = LocalOrbit.current
    var open by remember { mutableStateOf(false) }
    val first = tab.logins.first()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
        Row(
            Modifier.clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(22.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clickable { browser.fill(tab, first) }.padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Key, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.fill_as, first.user.ifBlank { stringResource(R.string.password_no_user) }),
                    color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (tab.logins.size > 1) {
                Box(Modifier.size(40.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.more), tint = c.muted)
                }
            }
            Box(Modifier.size(40.dp).clickable { tab.logins = emptyList() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, stringResource(R.string.close), tint = c.muted, modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(open, { open = false }, containerColor = c.surface) {
            tab.logins.forEach { l ->
                DropdownMenuItem(
                    text = { Text(l.user.ifBlank { stringResource(R.string.password_no_user) }, color = c.text) },
                    onClick = { open = false; browser.fill(tab, l) },
                )
            }
        }
    }
}

@Composable
private fun WebContent(browser: Browser, tab: Tab, gestures: Boolean) {
    val c = LocalOrbit.current
    val accent = c.accent.toArgb()
    val surface = c.surface.toArgb()
    val loading = tab.loading
    AndroidView(
        factory = { ctx ->
            SwipeRefreshLayout(ctx).apply {
                addView(EdgeFrame(ctx), ViewGroup.LayoutParams(-1, -1))
                setOnRefreshListener { tab.view?.reload() }
            }
        },
        update = { swipe ->
            val frame = (0 until swipe.childCount).firstNotNullOf { swipe.getChildAt(it) as? EdgeFrame }
            val v = browser.ensure(tab)
            if (v.parent !== frame) {
                (v.parent as? ViewGroup)?.removeView(v)
                frame.removeAllViews()
                frame.addView(v, FrameLayout.LayoutParams(-1, -1))
            }
            frame.onBack = { browser.back() }
            frame.onForward = { browser.forward() }
            frame.canBack = { gestures && (tab.canBack || tab.parent != null) }
            frame.canForward = { gestures && tab.canForward }
            frame.accent = accent
            frame.surface = surface
            swipe.isEnabled = gestures
            swipe.setColorSchemeColors(accent)
            swipe.setProgressBackgroundColorSchemeColor(surface)
            swipe.setOnChildScrollUpCallback { _, _ -> (tab.view?.scrollY ?: 0) > 0 }
            if (!loading) swipe.isRefreshing = false
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
fun IconAction(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color? = null, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = (tint ?: c.text).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun Toolbar(
    browser: Browser,
    tab: Tab?,
    top: Boolean,
    onAddress: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    onReader: (Tab) -> Unit,
) {
    val c = LocalOrbit.current
    val loading = tab?.loading == true && tab.progress < 100
    val progress by animateFloatAsState(if (loading) (tab?.progress ?: 0) / 100f else 1f, label = "progress")
    val line: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(2.dp).background(c.border)) {
            if (loading) Box(Modifier.fillMaxWidth(progress.coerceIn(0.05f, 1f)).fillMaxHeight().background(c.accent))
        }
    }
    val locked = tab?.incognito == true && browser.incognitoLocked
    Column(Modifier.fillMaxWidth().background(c.surface).then(if (top) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())) {
        if (!top) line()
        Row(
            Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction(
                Icons.AutoMirrored.Filled.ArrowBack,
                stringResource(R.string.back),
                enabled = browser.canBack(tab) && !locked,
            ) { browser.back() }
            AddressPill(browser, tab, top, Modifier.weight(1f), onAddress, onTabs, onReader)
            Spacer(Modifier.width(4.dp))
            TabCount(browser.tabs.count { it.incognito == (tab?.incognito == true) }, tab?.incognito == true, onTabs)
            Box {
                // a locked incognito tab shows nothing of its page until it is unlocked
                IconAction(Icons.Filled.MoreVert, stringResource(R.string.menu), enabled = !locked, onClick = onMenu)
                if (Updates.status == "available") {
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp).size(8.dp).clip(CircleShape).background(c.accent))
                }
            }
        }
        if (top) line()
    }
}

@Composable
private fun AddressPill(
    browser: Browser,
    tab: Tab?,
    top: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onTabs: () -> Unit,
    onReader: (Tab) -> Unit,
) {
    val c = LocalOrbit.current
    val locked = tab?.incognito == true && browser.incognitoLocked
    val url = if (locked) "" else tab?.url.orEmpty()
    val newTab = locked || tab == null || tab.isNewTab
    val density = LocalDensity.current
    val goal = with(density) { 72.dp.toPx() }
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    var axis by remember { mutableIntStateOf(0) }
    val shift by animateFloatAsState(if (axis == 1) dx * 0.45f else 0f, label = "pill")
    Row(
        modifier.height(42.dp)
            .graphicsLayer { translationX = shift; alpha = 1f - (abs(shift) / (goal * 1.6f)).coerceIn(0f, 0.5f) }
            .clip(RoundedCornerShape(21.dp)).background(c.surface2)
            // swipe sideways: next / previous tab; swipe away from the edge: all tabs
            .pointerInput(tab?.id) {
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f; axis = 0 },
                    onDragEnd = {
                        if (axis == 1 && abs(dx) > goal) browser.neighbour(if (dx < 0) 1 else -1)?.let { browser.select(it.id) }
                        if (axis == 2 && (if (top) dy > goal * 0.7f else dy < -goal * 0.7f)) onTabs()
                        dx = 0f; dy = 0f; axis = 0
                    },
                    onDragCancel = { dx = 0f; dy = 0f; axis = 0 },
                ) { change, drag ->
                    change.consume()
                    dx += drag.x
                    dy += drag.y
                    if (axis == 0 && (abs(dx) > 18 || abs(dy) > 18)) axis = if (abs(dx) >= abs(dy)) 1 else 2
                }
            }
            .clickable(enabled = !locked, onClick = onClick)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (icon, tint) = when {
            newTab -> Icons.Filled.Search to c.muted
            tab?.offline == true -> Icons.Filled.OfflinePin to c.accent
            tab?.incognito == true && url.startsWith("https") -> Icons.Filled.VisibilityOff to c.accent
            url.startsWith("https") -> Icons.Filled.Lock to c.muted
            else -> Icons.Filled.Warning to Color(0xFFE0A030)
        }
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                locked -> stringResource(R.string.incognito_locked)
                newTab -> stringResource(R.string.search_hint)
                tab?.offline == true -> Urls.display(tab.source)
                else -> Urls.display(url)
            },
            color = if (newTab) c.muted else c.text,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!newTab) {
            if (tab.readable && !tab.loading) {
                Box(Modifier.size(32.dp).clip(CircleShape).clickable { onReader(tab) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ChromeReaderMode, stringResource(R.string.reader), tint = c.accent, modifier = Modifier.size(18.dp))
                }
            }
            if (tab.blocked > 0 && AdBlock.enabled) {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(c.accent.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Shield, stringResource(R.string.shield), tint = c.accent, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("${tab.blocked}", color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            val loading = tab.loading
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable {
                    if (loading) tab.view?.stopLoading() else tab.view?.reload()
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (loading) Icons.Filled.Close else Icons.Filled.Refresh,
                    stringResource(if (loading) R.string.stop else R.string.reload),
                    tint = c.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }
    }
}

@Composable
private fun TabCount(count: Int, incognito: Boolean, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).border(2.dp, if (incognito) c.accent else c.text, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (count > 99) ":D" else "$count",
                color = if (incognito) c.accent else c.text,
                fontSize = if (count > 9) 10.sp else 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** A coloured circle with the site's first letter, like the desktop start page tiles. */
@Composable
fun LetterIcon(url: String, title: String, size: Int = 40) {
    val host = Urls.host(url)
    val letter = (host.ifEmpty { title }).firstOrNull()?.uppercaseChar() ?: '•'
    val hues = listOf(0xFF4778CF, 0xFF8A63D2, 0xFF2F9E8F, 0xFFD2693C, 0xFFC2477A, 0xFF5C8F2F, 0xFF3C8DD2)
    val color = Color(hues[(host.hashCode() and 0x7fffffff) % hues.size])
    Box(Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Text(letter.toString(), color = color, fontWeight = FontWeight.Bold, fontSize = (size * 0.42f).sp)
    }
}

/** Built-in new tab backgrounds (Settings → Appearance). */
object Wallpapers {
    val builtIn: Map<String, List<Color>> = linkedMapOf(
        "aurora" to listOf(Color(0xFF1E3A8A), Color(0xFF6D28D9), Color(0xFF0F766E)),
        "dusk" to listOf(Color(0xFFF97316), Color(0xFFDB2777), Color(0xFF4C1D95)),
        "mint" to listOf(Color(0xFFA7F3D0), Color(0xFF5EEAD4), Color(0xFF0EA5E9)),
        "night" to listOf(Color(0xFF0B1020), Color(0xFF1E293B), Color(0xFF312E81)),
    )

    fun file(activity: MainActivity) = File(activity.filesDir, "wallpaper.jpg")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewTabPage(activity: MainActivity, incognito: Boolean, dark: Boolean, onSearch: () -> Unit) {
    val c = LocalOrbit.current
    val browser = activity.browser
    val store = activity.store
    val shortcuts = remember(store.bookmarks.size) {
        val fixed = listOf(
            Link("https://www.youtube.com/", "YouTube"),
            Link("https://github.com/", "GitHub"),
            Link("https://www.wikipedia.org/", "Wikipedia"),
            Link("https://www.reddit.com/", "Reddit"),
        )
        (store.bookmarks.take(4) + fixed).distinctBy { Urls.host(it.url) }.take(8)
    }
    val paper = if (incognito) "none" else store.wallpaper
    val custom = remember(paper, activity.contentKey) {
        if (paper == "custom") runCatching { BitmapFactory.decodeFile(Wallpapers.file(activity).path)?.asImageBitmap() }.getOrNull() else null
    }
    val gradient = Wallpapers.builtIn[paper]
    val onPaper = custom != null || gradient != null
    val ink = if (onPaper && paper != "mint") Color.White else c.text
    Box(Modifier.fillMaxSize()) {
        if (custom != null) {
            Image(custom, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x55000000)))
        } else if (gradient != null) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(gradient)))
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(72.dp))
            Image(
                painterResource(if (dark || incognito || onPaper && paper != "mint") R.drawable.orbit_mark_dark else R.drawable.orbit_mark_light),
                null,
                modifier = Modifier.size(76.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                buildAnnotatedString {
                    append("orbit")
                    withStyle(SpanStyle(color = if (onPaper) ink else c.accent)) { append(".") }
                },
                color = ink,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp))
                    .background(if (onPaper) c.surface.copy(alpha = 0.92f) else c.surface).border(1.dp, c.border, RoundedCornerShape(26.dp))
                    .clickable(onClick = onSearch).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = c.muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.search_hint), color = c.muted, fontSize = 16.sp)
            }
            if (!incognito && Updates.status == "available") {
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.SystemUpdate, null, tint = c.accent)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.update_available, Updates.release?.version ?: ""), color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    AccentButton(stringResource(R.string.update_install)) { Updates.install(activity) }
                }
            }
            Spacer(Modifier.height(30.dp))
            if (incognito) {
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface)
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VisibilityOff, null, tint = c.accent)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.incognito_title), color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.incognito_text), color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
            } else {
                FlowRow(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    maxItemsInEachRow = 4,
                ) {
                    shortcuts.forEach { link ->
                        Column(
                            Modifier.width(78.dp).clip(RoundedCornerShape(14.dp)).clickable { browser.navigate(link.url) }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(c.surface),
                                contentAlignment = Alignment.Center,
                            ) { LetterIcon(link.url, link.title, 34) }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                link.title.ifBlank { Urls.display(link.url) },
                                color = ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Address entry; the text field sits next to the bar, right above the keyboard when the bar is at the bottom. */
@Composable
private fun Omnibox(browser: Browser, store: Store, tab: Tab?, top: Boolean, onScan: () -> Unit, onClose: () -> Unit) {
    val c = LocalOrbit.current
    val start = if (tab == null || tab.isNewTab) "" else if (tab.offline) tab.source else tab.url
    var value by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    val query = value.text.trim()
    val suggestions = remember(query) {
        if (query.isEmpty() || query == start) {
            store.history.take(6)
        } else {
            val q = query.lowercase()
            (store.bookmarks + store.history)
                .filter { it.url.lowercase().contains(q) || it.title.lowercase().contains(q) }
                .distinctBy { it.url }
                .take(8)
        }
    }
    fun go(text: String) {
        keyboard?.hide()
        onClose()
        browser.navigate(text)
    }
    BackHandler(onBack = onClose)
    val field: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(c.surface2)
                    .border(1.5.dp, c.accent, RoundedCornerShape(23.dp)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (value.text.isEmpty()) Text(stringResource(R.string.search_hint), color = c.muted, fontSize = 16.sp)
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        textStyle = TextStyle(color = c.text, fontSize = 16.sp),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = { if (value.text.isNotBlank()) go(value.text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (value.text.isNotEmpty()) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { value = TextFieldValue("") },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Close, stringResource(R.string.close), tint = c.muted, modifier = Modifier.size(16.dp)) }
                } else {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { keyboard?.hide(); onScan() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.QrCodeScanner, stringResource(R.string.scan_qr), tint = c.muted, modifier = Modifier.size(18.dp)) }
                }
            }
            Spacer(Modifier.width(4.dp))
            IconAction(if (top) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, stringResource(R.string.close)) {
                keyboard?.hide()
                onClose()
            }
        }
    }
    Column(
        Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        if (top) field()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = !top) {
            if (query.isNotEmpty() && query != start) {
                item {
                    val target = Urls.resolve(query, store.engine)
                    val search = Urls.engines.values.any { target.startsWith(it.second) }
                    if (search) {
                        SuggestionRow(Icons.Filled.Search, stringResource(R.string.search_for, query), null) { go(query) }
                    } else {
                        SuggestionRow(Icons.Filled.Public, Urls.display(target).ifEmpty { target }, null) { go(query) }
                    }
                }
            }
            items(suggestions, key = { it.url }) { link ->
                SuggestionRow(null, link.title, link) { go(link.url) }
            }
        }
        if (!top) field()
    }
}

@Composable
private fun SuggestionRow(icon: ImageVector?, title: String, link: Link?, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = c.accent) }
        } else if (link != null) {
            LetterIcon(link.url, link.title, 32)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (link != null) {
                Text(Urls.display(link.url), color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FindBar(browser: Browser, onClose: () -> Unit) {
    val c = LocalOrbit.current
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).background(c.surface2).padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text(stringResource(R.string.find), color = c.muted, fontSize = 15.sp)
            BasicTextField(
                value = text,
                onValueChange = { text = it; browser.find(it) },
                singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 15.sp),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { browser.active?.view?.findNext(true) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Text(
            if (text.isEmpty()) "" else "${browser.findIndex}/${browser.findCount}",
            color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp),
        )
        IconAction(Icons.Filled.KeyboardArrowUp, "Previous") { browser.active?.view?.findNext(false) }
        IconAction(Icons.Filled.KeyboardArrowDown, "Next") { browser.active?.view?.findNext(true) }
        IconAction(Icons.Filled.Close, stringResource(R.string.close), onClick = onClose)
    }
}

/** Thumbnail of a tab for the switcher, or its letter when there is none yet. */
@Composable
fun TabPreview(tab: Tab, modifier: Modifier) {
    val c = LocalOrbit.current
    val thumb = tab.thumbnail
    Box(modifier.background(c.surface2), contentAlignment = Alignment.Center) {
        if (thumb != null && !tab.isNewTab) {
            Image(
                thumb.asImageBitmap(), null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (tab.isNewTab) {
            Text(
                buildAnnotatedString { append("orbit"); withStyle(SpanStyle(color = c.accent)) { append(".") } },
                color = c.muted, fontWeight = FontWeight.Bold, fontSize = 20.sp,
            )
        } else {
            LetterIcon(tab.url, tab.title, 48)
        }
    }
}
