package com.orbitbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(
    activity: MainActivity,
    tab: Tab,
    onDismiss: () -> Unit,
    onScreen: (Screen) -> Unit,
    onFind: () -> Unit,
    onReader: () -> Unit,
) {
    val c = LocalOrbit.current
    val browser = activity.browser
    val store = activity.store
    val page = !tab.isNewTab
    val web = page && tab.url.startsWith("http")
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.text,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.forward), enabled = tab.canForward) {
                    tab.view?.goForward(); onDismiss()
                }
                val marked = web && store.isBookmarked(tab.url)
                IconAction(
                    if (marked) Icons.Filled.Star else Icons.Filled.StarBorder,
                    stringResource(R.string.bookmark_add), enabled = web, tint = if (marked) c.accent else null,
                ) {
                    val added = store.toggleBookmark(tab.url, tab.title)
                    browser.toast(if (added) R.string.bookmark_added else R.string.bookmark_removed)
                    onDismiss()
                }
                IconAction(Icons.Filled.Share, stringResource(R.string.share), enabled = page) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, if (tab.offline) tab.source else tab.url)
                    activity.startActivity(Intent.createChooser(send, null))
                    onDismiss()
                }
                IconAction(Icons.Filled.Home, stringResource(R.string.home), enabled = page) { browser.goHome(); onDismiss() }
                IconAction(Icons.Filled.Refresh, stringResource(R.string.reload), enabled = page) { tab.view?.reload(); onDismiss() }
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.border))
            MenuRow(Icons.Filled.Add, stringResource(R.string.new_tab)) { browser.open(Urls.NEW_TAB); onDismiss() }
            MenuRow(Icons.Filled.VisibilityOff, stringResource(R.string.new_incognito)) { browser.open(Urls.NEW_TAB, incognito = true); onDismiss() }
            if (web) MenuRow(Icons.AutoMirrored.Filled.ChromeReaderMode, stringResource(R.string.reader), onClick = onReader)
            if (web) {
                MenuRow(Icons.Filled.BookmarkAdd, stringResource(if (browser.reading.has(tab.url)) R.string.offline_save_again else R.string.offline_save)) {
                    browser.saveOffline(tab); onDismiss()
                }
            }
            if (tab.playing && tab.videoRatio > 0f) {
                MenuRow(Icons.Filled.PictureInPicture, stringResource(R.string.pip)) { onDismiss(); activity.enterPip() }
            }
            MenuRow(Icons.AutoMirrored.Filled.LibraryBooks, stringResource(R.string.reading_list)) { onScreen(Screen.Reading) }
            MenuRow(Icons.Filled.Bookmarks, stringResource(R.string.bookmarks)) { onScreen(Screen.Bookmarks) }
            if (!tab.incognito) MenuRow(Icons.Filled.History, stringResource(R.string.history)) { onScreen(Screen.History) }
            MenuRow(Icons.Filled.Download, stringResource(R.string.downloads), badge = Downloads.running.takeIf { it > 0 }?.toString()) { onScreen(Screen.Downloads) }
            MenuRow(Icons.Filled.Key, stringResource(R.string.passwords)) { onScreen(Screen.Passwords) }
            MenuRow(Icons.Filled.QrCodeScanner, stringResource(R.string.scan_qr)) { onScreen(Screen.Scanner) }
            if (page) MenuRow(Icons.Filled.FindInPage, stringResource(R.string.find), onClick = onFind)
            if (web) {
                MenuRow(Icons.Filled.DesktopWindows, stringResource(R.string.desktop), checked = tab.desktop) {
                    browser.setDesktop(tab, !tab.desktop); onDismiss()
                }
            }
            MenuRow(Icons.Filled.Settings, stringResource(R.string.settings), badge = if (Updates.status == "available") "1" else null) { onScreen(Screen.Settings) }
            if (web && store.adblock) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Shield, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.blocked, tab.blocked), color = c.muted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, checked: Boolean? = null, badge: String? = null, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = c.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (badge != null) {
            Box(Modifier.clip(CircleShape).background(c.accent).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text(badge, color = c.accentInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (checked != null) {
            Switch(
                checked = checked, onCheckedChange = { onClick() },
                colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentInk),
            )
        }
    }
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit, action: Pair<String, () -> Unit>? = null) {
    val c = LocalOrbit.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onClick = onBack)
        Text(title, color = c.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 6.dp))
        if (action != null) {
            TextButton(onClick = action.second) { Text(action.first, color = c.accent) }
        }
    }
}

@Composable
fun LinkList(
    title: String,
    links: List<Link>,
    empty: String,
    onOpen: (Link) -> Unit,
    onRemove: (Link) -> Unit,
    onBack: () -> Unit,
    clear: Pair<String, () -> Unit>? = null,
    icon: ImageVector? = null,
) {
    val c = LocalOrbit.current
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(title, onBack, if (links.isEmpty()) null else clear)
        if (links.isEmpty()) {
            Empty(empty)
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(links, key = { it.url + it.time }) { link ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(link) }.padding(start = 18.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LetterIcon(link.url, link.title, 36)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(link.title, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Urls.display(link.url), color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconAction(Icons.Filled.Close, stringResource(R.string.close), tint = c.muted) { onRemove(link) }
                    }
                }
                item { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    val c = LocalOrbit.current
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = c.muted, fontSize = 15.sp, lineHeight = 21.sp)
    }
}

/* ============================== settings ============================== */

@Composable
fun SettingsPage(activity: MainActivity, onScreen: (Screen) -> Unit, onSync: (Pairing) -> Unit, onBack: () -> Unit) {
    val c = LocalOrbit.current
    val store = activity.store
    val browser = activity.browser
    var confirm by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(activity.contentResolver, uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val max = maxOf(info.size.width, info.size.height)
                    if (max > 1800) d.setTargetSampleSize((max / 1800).coerceAtLeast(1))
                }
                Wallpapers.file(activity).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            }.isSuccess
            if (ok) {
                store.wallpaper = "custom"
                store.saveSettings()
                activity.refreshContent()
            }
        }
    }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(stringResource(R.string.settings), onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).navigationBarsPadding()) {
            if (Updates.status == "available") {
                Spacer(Modifier.height(10.dp))
                UpdateCard(activity)
            }
            Card(stringResource(R.string.search_engine)) {
                Urls.engines.forEach { (id, engine) ->
                    Choice(engine.first, store.engine == id) { store.engine = id; store.saveSettings() }
                }
            }

            Card(stringResource(R.string.theme)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark).forEach { (id, label) ->
                        Pill(stringResource(label), store.theme == id, Modifier.weight(1f)) { store.theme = id; store.saveSettings() }
                    }
                }
                Label(stringResource(R.string.accent))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Accents.all.forEach { (id, pair) ->
                        val col = Color(if (c.dark) pair.second else pair.first)
                        val name = accentName(id)
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(col)
                                .border(if (store.accent == id) 3.dp else 0.dp, c.text, CircleShape)
                                .clickable { store.accent = id; store.saveSettings() }
                                .semantics { contentDescription = name; selected = store.accent == id },
                            contentAlignment = Alignment.Center,
                        ) { if (store.accent == id) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                    }
                }
                Label(stringResource(R.string.bar_position))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(stringResource(R.string.bar_bottom), !store.barTop, Modifier.weight(1f)) { store.barTop = false; store.saveSettings() }
                    Pill(stringResource(R.string.bar_top), store.barTop, Modifier.weight(1f)) { store.barTop = true; store.saveSettings() }
                }
                Label(stringResource(R.string.text_size))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.9f to "90%", 1f to "100%", 1.15f to "115%", 1.3f to "130%").forEach { (v, label) ->
                        Pill(label, abs(store.uiScale - v) < 0.01f, Modifier.weight(1f)) { store.uiScale = v; store.saveSettings() }
                    }
                }
                Label(stringResource(R.string.wallpaper))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Swatch(store.wallpaper == "none", Brush.linearGradient(listOf(c.bg, c.surface2)), stringResource(R.string.wallpaper_none)) {
                        store.wallpaper = "none"; store.saveSettings()
                    }
                    Wallpapers.builtIn.forEach { (id, colors) ->
                        Swatch(store.wallpaper == id, Brush.linearGradient(colors), null, name = wallpaperName(id)) { store.wallpaper = id; store.saveSettings() }
                    }
                    Swatch(store.wallpaper == "custom", Brush.linearGradient(listOf(c.surface2, c.surface2)), null, Icons.Filled.AddPhotoAlternate, stringResource(R.string.wallpaper_custom)) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                SwitchRow(stringResource(R.string.autohide), stringResource(R.string.autohide_desc), store.autoHide) {
                    store.autoHide = it; store.saveSettings(); if (!it) browser.barHidden = false
                }
            }

            Card(stringResource(R.string.privacy)) {
                SwitchRow(stringResource(R.string.adblock), stringResource(R.string.adblock_desc), store.adblock) {
                    store.adblock = it; AdBlock.enabled = it; store.saveSettings()
                }
                SwitchRow(stringResource(R.string.passwords_offer), stringResource(R.string.passwords_offer_desc), store.savePasswords) {
                    store.savePasswords = it; store.saveSettings()
                }
                Action(stringResource(R.string.passwords), stringResource(R.string.passwords_count, browser.vault.logins.size)) { onScreen(Screen.Passwords) }
                Action(stringResource(R.string.site_permissions), stringResource(R.string.site_permissions_desc)) { onScreen(Screen.Permissions) }
                SwitchRow(
                    stringResource(R.string.incognito_lock),
                    stringResource(if (Lock.available(activity)) R.string.incognito_lock_desc else R.string.incognito_lock_none),
                    store.incognitoLock,
                ) { store.incognitoLock = it; store.saveSettings(); if (!it) browser.incognitoLocked = false }
            }

            Card(stringResource(R.string.media_downloads)) {
                SwitchRow(stringResource(R.string.background_play), stringResource(R.string.background_play_desc), store.backgroundPlay) {
                    store.backgroundPlay = it; store.saveSettings(); browser.applyBackgroundPlay()
                    if (it) activity.askNotifications()
                }
                SwitchRow(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_desc), store.wifiOnly) {
                    store.wifiOnly = it; store.saveSettings()
                }
                Action(stringResource(R.string.downloads), stringResource(R.string.downloads_desc)) { onScreen(Screen.Downloads) }
            }

            Card(stringResource(R.string.sync)) {
                Text(stringResource(R.string.sync_desc), color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 8.dp))
                val pairing = store.pairing
                if (pairing != null) {
                    Action(
                        stringResource(R.string.sync_now, pairing.name.ifBlank { pairing.host }),
                        if (store.remoteTime > 0) stringResource(R.string.remote_synced, Format.ago(LocalContext.current, store.remoteTime)) else "",
                    ) { onSync(pairing) }
                }
                Action(stringResource(R.string.sync_scan), stringResource(R.string.sync_scan_desc)) { onScreen(Screen.Scanner) }
                if (pairing != null) {
                    Action(stringResource(R.string.sync_forget), "") {
                        store.pairing = null
                        store.remoteTabs.clear()
                        store.remoteDevice = ""
                        store.remoteTime = 0
                        store.saveRemote()
                        store.saveSettings()
                    }
                }
            }

            Card(stringResource(R.string.updates)) {
                SwitchRow(stringResource(R.string.updates_auto), stringResource(R.string.updates_auto_desc), store.autoUpdate) {
                    store.autoUpdate = it; store.saveSettings()
                }
                UpdateStatus(activity)
            }

            Card(null) {
                Action(stringResource(R.string.default_browser), stringResource(R.string.default_browser_desc)) {
                    runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                }
                Action(stringResource(R.string.clear_data), stringResource(R.string.clear_data_desc)) { confirm = true }
            }
            Card(stringResource(R.string.about)) {
                val webview = WebViewCompat.getCurrentWebViewPackage(activity)?.versionName ?: "?"
                Text(
                    stringResource(R.string.about_desc, BuildConfig.VERSION_NAME, webview),
                    color = c.muted, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.clear_data)) },
            text = { Text(stringResource(R.string.clear_data_desc)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; activity.browser.clearData() }) {
                    Text(stringResource(R.string.clear_data), color = c.accent)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.close), color = c.muted) } },
            containerColor = c.surface,
            titleContentColor = c.text,
            textContentColor = c.muted,
        )
    }
}

private fun abs(f: Float) = kotlin.math.abs(f)

@Composable
private fun UpdateCard(activity: MainActivity) {
    val c = LocalOrbit.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.accent.copy(alpha = 0.14f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.SystemUpdate, null, tint = c.accent)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.update_available, Updates.release?.version ?: ""), color = c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        AccentButton(stringResource(R.string.update_install)) { Updates.install(activity) }
    }
}

@Composable
private fun UpdateStatus(activity: MainActivity) {
    val c = LocalOrbit.current
    val status = Updates.status
    val text = when (status) {
        "checking" -> stringResource(R.string.update_checking)
        "latest" -> stringResource(R.string.update_latest, BuildConfig.VERSION_NAME)
        "available" -> stringResource(R.string.update_available, Updates.release?.version ?: "")
        "downloading" -> stringResource(R.string.update_downloading, (Updates.progress * 100).toInt())
        "permission" -> stringResource(R.string.update_permission)
        "installing" -> stringResource(R.string.update_installing)
        "error" -> Updates.error
        else -> stringResource(R.string.update_idle, BuildConfig.VERSION_NAME)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(text, color = if (status == "error") Color(0xFFD9534F) else c.muted, fontSize = 13.sp)
        if (status == "downloading") {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { Updates.progress }, color = c.accent, trackColor = c.surface2, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                "available", "permission", "error" -> if (Updates.release != null) AccentButton(stringResource(R.string.update_install)) { Updates.install(activity) }
                else -> Unit
            }
            if (status != "downloading" && status != "installing" && status != "checking") {
                Pill(stringResource(R.string.update_check), false) { Updates.check(activity, activity.store, manual = true) }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    val c = LocalOrbit.current
    Text(text, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
private fun Pill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (selected) c.accent.copy(alpha = 0.18f) else c.surface2)
            .border(if (selected) 1.5.dp else 0.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) c.accent else c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun Swatch(selected: Boolean, brush: Brush, label: String?, icon: ImageVector? = null, name: String? = label, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.size(width = 62.dp, height = 82.dp).clip(RoundedCornerShape(12.dp)).background(brush)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.accent else c.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { if (name != null) contentDescription = name; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = c.muted)
        if (label != null) Text(label, color = c.muted, fontSize = 11.sp)
    }
}

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalOrbit.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontSize = 16.sp)
            if (desc.isNotEmpty()) Text(desc, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentInk),
        )
    }
}

@Composable
private fun Card(title: String?, content: @Composable () -> Unit) {
    val c = LocalOrbit.current
    if (title != null) {
        Text(
            title, color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp),
        )
    } else {
        Spacer(Modifier.height(14.dp))
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
        content()
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = c.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        RadioButton(selected, onClick, colors = RadioButtonDefaults.colors(selectedColor = c.accent, unselectedColor = c.muted))
    }
}

@Composable
private fun Action(title: String, desc: String, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(title, color = c.text, fontSize = 16.sp)
        if (desc.isNotEmpty()) Text(desc, color = c.muted, fontSize = 13.sp)
    }
}

/* ============================== downloads ============================== */

@Composable
fun DownloadsPage(activity: MainActivity, onBack: () -> Unit) {
    val c = LocalOrbit.current
    val store = activity.store
    val list = Downloads.list
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(
            stringResource(R.string.downloads), onBack,
            if (list.any { it.status == "done" || it.status == "failed" }) stringResource(R.string.clear_finished) to { Downloads.clearFinished() } else null,
        )
        Column(Modifier.padding(horizontal = 14.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).padding(horizontal = 16.dp, vertical = 2.dp)) {
                SwitchRow(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_desc), store.wifiOnly) {
                    store.wifiOnly = it; store.saveSettings()
                    if (!it) list.filter { d -> d.status == "wifi" }.forEach { d -> Downloads.start(d) }
                }
            }
        }
        if (list.isEmpty()) {
            Empty(stringResource(R.string.downloads_empty))
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { d -> DownloadRow(activity, d) }
                item { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun DownloadRow(activity: MainActivity, d: Download) {
    val c = LocalOrbit.current
    val icon = when {
        d.mime.startsWith("image/") -> Icons.Filled.Image
        d.mime.startsWith("video/") -> Icons.Filled.Movie
        d.mime.startsWith("audio/") -> Icons.Filled.MusicNote
        d.mime == "application/pdf" -> Icons.Filled.PictureAsPdf
        d.mime.contains("zip") || d.mime.contains("compressed") -> Icons.Filled.FolderZip
        d.mime == "application/vnd.android.package-archive" -> Icons.Filled.Android
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
    val sizes = if (d.total > 0) "${Format.size(d.done)} / ${Format.size(d.total)}" else Format.size(d.done)
    val status = when (d.status) {
        "running" -> sizes
        "paused" -> stringResource(R.string.dl_paused, sizes)
        "wifi" -> stringResource(R.string.dl_wifi)
        "failed" -> stringResource(R.string.dl_failed)
        "done" -> Format.size(maxOf(d.total, d.done)) + " · " + Format.ago(LocalContext.current, d.time)
        else -> stringResource(R.string.dl_queued)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface)
            .clickable(enabled = d.status == "done") { if (!Downloads.open(activity, d)) activity.browser.toast(R.string.no_app) }
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.status == "running" || d.status == "paused") {
                Spacer(Modifier.height(5.dp))
                if (d.total > 0) {
                    LinearProgressIndicator(progress = { d.progress }, color = c.accent, trackColor = c.surface2, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                } else if (d.status == "running") {
                    LinearProgressIndicator(color = c.accent, trackColor = c.surface2, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                }
                Spacer(Modifier.height(4.dp))
            }
            Text(status, color = if (d.status == "failed") Color(0xFFD9534F) else c.muted, fontSize = 12.sp)
        }
        when (d.status) {
            "running", "wifi", "queued" -> IconAction(Icons.Filled.Pause, stringResource(R.string.dl_pause), tint = c.text) { Downloads.pause(d) }
            "paused", "failed" -> IconAction(if (d.status == "failed") Icons.Filled.Replay else Icons.Filled.PlayArrow, stringResource(R.string.dl_resume), tint = c.accent) { Downloads.start(d) }
            "done" -> IconAction(Icons.Filled.Share, stringResource(R.string.share), tint = c.muted) {
                val u = d.uri ?: return@IconAction
                runCatching {
                    activity.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType(d.mime).putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse(u))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            null,
                        ),
                    )
                }
            }
        }
        IconAction(Icons.Filled.Close, stringResource(if (d.status == "done") R.string.dl_remove else R.string.dl_cancel), tint = c.muted) {
            Downloads.remove(d, deleteFile = false)
        }
    }
}

/* ============================== passwords ============================== */

@Composable
fun PasswordsPage(activity: MainActivity, onBack: () -> Unit) {
    val c = LocalOrbit.current
    val vault = activity.browser.vault
    var unlocked by remember { mutableStateOf(!Lock.available(activity)) }
    var query by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editing by remember { mutableStateOf<Login?>(null) }
    var clearAll by remember { mutableStateOf(false) }
    val title = stringResource(R.string.passwords_unlock)
    LaunchedEffect(Unit) { if (!unlocked) Lock.ask(activity, title) { unlocked = true } }
    LaunchedEffect(revealed) { if (revealed != null) { delay(30_000); revealed = null } }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(stringResource(R.string.passwords), onBack, if (unlocked && vault.logins.isNotEmpty()) stringResource(R.string.delete_all) to { clearAll = true } else null)
        if (!unlocked) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.Lock, null, tint = c.accent, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.passwords_locked), color = c.muted, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                AccentButton(stringResource(R.string.unlock)) { Lock.ask(activity, title) { unlocked = true } }
            }
            return@Column
        }
        Text(stringResource(R.string.passwords_desc), color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
        Box(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).background(c.surface).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) Text(stringResource(R.string.passwords_search), color = c.muted, fontSize = 15.sp)
            BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = c.text, fontSize = 15.sp), cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth())
        }
        val q = query.trim().lowercase()
        val list = vault.logins.filter { q.isEmpty() || it.origin.lowercase().contains(q) || it.user.lowercase().contains(q) }
            .sortedWith(compareBy({ Urls.host(it.origin) }, { it.user }))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Text(stringResource(R.string.passwords_empty), color = c.muted, fontSize = 15.sp, modifier = Modifier.padding(18.dp)) }
            items(list, key = { it.id }) { l ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LetterIcon(l.origin, l.origin, 36)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Urls.host(l.origin), color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(l.user.ifBlank { stringResource(R.string.password_no_user) }, color = c.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val shown = revealed?.takeIf { it.first == l.id }?.second
                        Text(shown ?: "••••••••", color = if (shown != null) c.text else c.muted, fontSize = 13.sp, maxLines = 1)
                    }
                    IconAction(if (revealed?.first == l.id) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, stringResource(R.string.password_show), tint = c.muted) {
                        revealed = if (revealed?.first == l.id) null else vault.open(l)?.let { l.id to it }
                    }
                    IconAction(Icons.Filled.ContentCopy, stringResource(R.string.password_copy), tint = c.muted) {
                        vault.open(l)?.let { copySecret(activity, it) }
                        activity.browser.toast(R.string.password_copied)
                    }
                    IconAction(Icons.Filled.Edit, stringResource(R.string.edit), tint = c.muted) { editing = l }
                }
            }
            if (vault.never.isNotEmpty()) {
                item { Text(stringResource(R.string.password_never_list), color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, top = 12.dp)) }
                items(vault.never.toList()) { origin ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Urls.host(origin), color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        IconAction(Icons.Filled.Close, stringResource(R.string.close), tint = c.muted) { vault.allow(origin) }
                    }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
    editing?.let { l ->
        var user by remember(l.id) { mutableStateOf(l.user) }
        var pass by remember(l.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(Urls.host(l.origin)) },
            text = {
                Column {
                    Field(user, stringResource(R.string.password_user), false) { user = it }
                    Spacer(Modifier.height(10.dp))
                    Field(pass, stringResource(R.string.password_new), true) { pass = it }
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { vault.delete(l); editing = null }) { Text(stringResource(R.string.delete), color = Color(0xFFD9534F)) }
                }
            },
            confirmButton = { TextButton(onClick = { vault.edit(l, user, pass); editing = null }) { Text(stringResource(R.string.save), color = c.accent) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel), color = c.muted) } },
            containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
        )
    }
    if (clearAll) {
        AlertDialog(
            onDismissRequest = { clearAll = false },
            title = { Text(stringResource(R.string.delete_all)) },
            text = { Text(stringResource(R.string.passwords_delete_all_q, vault.logins.size)) },
            confirmButton = { TextButton(onClick = { vault.clear(); clearAll = false }) { Text(stringResource(R.string.delete), color = Color(0xFFD9534F)) } },
            dismissButton = { TextButton(onClick = { clearAll = false }) { Text(stringResource(R.string.cancel), color = c.muted) } },
            containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
        )
    }
}

@Composable
private fun Field(value: String, hint: String, secret: Boolean, onChange: (String) -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, color = c.muted, fontSize = 15.sp)
        BasicTextField(
            value, { onChange(it.take(500)) }, singleLine = true,
            textStyle = TextStyle(color = c.text, fontSize = 15.sp), cursorBrush = SolidColor(c.accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Copies a password and marks it sensitive, so Android doesn't show it in its clipboard preview. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("password", text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(if (Build.VERSION.SDK_INT >= 33) android.content.ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

/* ============================== site permissions ============================== */

@Composable
fun PermissionsPage(activity: MainActivity, onBack: () -> Unit) {
    val c = LocalOrbit.current
    val perms = activity.browser.permissions
    val sites = perms.sites.toSortedMap(compareBy { Urls.host(it) })
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(stringResource(R.string.site_permissions), onBack, if (sites.isNotEmpty()) stringResource(R.string.delete_all) to { perms.clear() } else null)
        if (sites.isEmpty()) {
            Empty(stringResource(R.string.site_permissions_empty))
            return@Column
        }
        Text(stringResource(R.string.site_permissions_hint), color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sites.keys.toList(), key = { it }) { origin ->
                val kinds = sites[origin].orEmpty()
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LetterIcon(origin, origin, 30)
                        Spacer(Modifier.width(10.dp))
                        Text(Urls.host(origin), color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { perms.forget(origin) }) { Text(stringResource(R.string.forget), color = c.muted) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        kinds.forEach { (kind, value) ->
                            val label = stringResource(
                                when (kind) {
                                    "camera" -> R.string.perm_camera_short
                                    "mic" -> R.string.perm_mic_short
                                    else -> R.string.perm_location_short
                                },
                            )
                            val allow = value == "allow"
                            Row(
                                Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(if (allow) c.accent.copy(alpha = 0.16f) else Color(0x22D9534F))
                                    .clickable { perms.set(origin, kind, if (allow) "block" else "allow") }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(if (allow) Icons.Filled.Check else Icons.Filled.Block, null, tint = if (allow) c.accent else Color(0xFFD9534F), modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(label, color = c.text, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ============================== reading list ============================== */

@Composable
fun ReadingPage(activity: MainActivity, onOpen: (Saved) -> Unit, onBack: () -> Unit) {
    val c = LocalOrbit.current
    val reading = activity.browser.reading
    Column(Modifier.fillMaxSize().background(c.bg)) {
        PageHeader(stringResource(R.string.reading_list), onBack, if (reading.items.isNotEmpty()) stringResource(R.string.delete_all) to { reading.clear() } else null)
        if (reading.items.isEmpty()) {
            Empty(stringResource(R.string.reading_empty))
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(reading.items, key = { it.id }) { s ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).clickable { onOpen(s) }
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LetterIcon(s.url, s.title, 36)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = c.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (s.read) FontWeight.Normal else FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.OfflinePin, null, tint = c.accent, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                Urls.display(s.url) + " · " + Format.size(s.size) + " · " + Format.ago(LocalContext.current, s.time),
                                color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconAction(Icons.Filled.Close, stringResource(R.string.delete), tint = c.muted) { reading.remove(s) }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun accentName(id: String): String = stringResource(
    when (id) {
        "violet" -> R.string.accent_violet
        "teal" -> R.string.accent_teal
        "green" -> R.string.accent_green
        "orange" -> R.string.accent_orange
        "pink" -> R.string.accent_pink
        else -> R.string.accent_blue
    },
)

@Composable
private fun wallpaperName(id: String): String = stringResource(
    when (id) {
        "dusk" -> R.string.wallpaper_dusk
        "mint" -> R.string.wallpaper_mint
        "night" -> R.string.wallpaper_night
        else -> R.string.wallpaper_aurora
    },
)
