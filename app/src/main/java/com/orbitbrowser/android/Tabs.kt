package com.orbitbrowser.android

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

@Composable
fun TabSwitcher(activity: MainActivity, incognito: Boolean, setIncognito: (Boolean) -> Unit, onDone: () -> Unit) {
    val browser = activity.browser
    val store = activity.store
    val c = LocalOrbit.current
    val remote = browser.showRemote && !incognito && store.remoteTabs.isNotEmpty()
    var filter by remember(incognito) { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<TabGroup?>(null) }
    var naming by remember { mutableStateOf<Tab?>(null) }
    val all = browser.tabs.filter { it.incognito == incognito }
    val groups = browser.groups.filter { g -> all.any { it.group == g.id } }
    if (filter != null && groups.none { it.id == filter }) filter = null
    val shown = all.filter { filter == null || it.group == filter }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                remote -> RemoteTabs(activity, onDone)
                incognito && browser.incognitoLocked -> SwitcherLocked(activity)
                all.isEmpty() -> Text(
                    stringResource(R.string.no_tabs), color = c.muted, fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> TabGrid(
                    activity, shown, groups, filter,
                    onFilter = { filter = it },
                    onEditGroup = { editing = it },
                    onNewGroup = { naming = it },
                    onDone = onDone,
                )
            }
        }
        // switcher controls stay at the bottom too, in thumb reach
        Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(20.dp)).background(c.surface2).padding(3.dp)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Segment(stringResource(R.string.tabs) + "  " + browser.tabs.count { !it.incognito }, !incognito && !remote) {
                        browser.showRemote = false; setIncognito(false)
                    }
                    Segment(stringResource(R.string.incognito) + "  " + browser.tabs.count { it.incognito }, incognito) {
                        browser.showRemote = false; setIncognito(true)
                    }
                    if (store.remoteTabs.isNotEmpty()) {
                        Segment(stringResource(R.string.remote_tabs) + "  " + store.remoteTabs.size, remote) {
                            browser.showRemote = true; setIncognito(false)
                        }
                    }
                }
                Spacer(Modifier.weight(0.01f))
                if (!remote && shown.isNotEmpty()) {
                    TextButton(onClick = {
                        if (filter != null) browser.groups.firstOrNull { it.id == filter }?.let { browser.closeGroup(it) }
                        else browser.closeAll(incognito)
                    }) {
                        Text(stringResource(if (filter != null) R.string.group_close else R.string.close_all), color = c.muted, fontSize = 13.sp)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(c.accent)
                        .clickable {
                            browser.open(Urls.NEW_TAB, incognito, group = filter)
                            browser.showRemote = false
                            onDone()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(if (incognito) Icons.Filled.VisibilityOff else Icons.Filled.Add, null, tint = c.accentInk)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (incognito) R.string.new_incognito else R.string.new_tab),
                        color = c.accentInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                TextButton(onClick = {
                    if (browser.active?.incognito != incognito) all.lastOrNull()?.let { browser.select(it.id) }
                    browser.showRemote = false
                    onDone()
                }) {
                    Text(stringResource(R.string.done), color = c.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
        }
    }
    editing?.let { g -> GroupDialog(browser, g, onClose = { editing = null }) }
    naming?.let { t ->
        NameDialog(stringResource(R.string.group_new), "", onClose = { naming = null }) { name ->
            val g = browser.newGroup(name, t)
            filter = g.id
        }
    }
}

@Composable
private fun SwitcherLocked(activity: MainActivity) {
    val c = LocalOrbit.current
    val title = stringResource(R.string.incognito_unlock_title)
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.Lock, null, tint = c.accent, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.incognito_locked), color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        AccentButton(stringResource(R.string.unlock)) { Lock.ask(activity, title) { activity.browser.incognitoLocked = false } }
    }
}

@Composable
private fun TabGrid(
    activity: MainActivity,
    shown: List<Tab>,
    groups: List<TabGroup>,
    filter: Long?,
    onFilter: (Long?) -> Unit,
    onEditGroup: (TabGroup) -> Unit,
    onNewGroup: (Tab) -> Unit,
    onDone: () -> Unit,
) {
    val browser = activity.browser
    val c = LocalOrbit.current
    val grid = rememberLazyGridState()
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }
    val chips = remember { mutableStateMapOf<Long, Rect>() }
    var overChip by remember { mutableStateOf<Long?>(null) }
    val ids = shown.map { it.id }

    Column(Modifier.fillMaxSize()) {
        if (groups.isNotEmpty() || dragId != null) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // "all tabs" chip: dropping a tab here takes it out of its group
                GroupChip(stringResource(R.string.group_all), null, filter == null, overChip == 0L, Modifier.onGloballyPositioned { chips[0L] = it.boundsInRoot() }) { onFilter(null) }
                groups.forEach { g ->
                    GroupChip(
                        g.name, Color(GroupColors[g.color.coerceIn(0, GroupColors.lastIndex)]), filter == g.id, overChip == g.id,
                        Modifier.onGloballyPositioned { chips[g.id] = it.boundsInRoot() },
                    ) { if (filter == g.id) onEditGroup(g) else onFilter(g.id) }
                }
            }
        }
        if (dragId != null) {
            Text(stringResource(R.string.drag_hint), color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp))
        }
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = dragId == null,
            modifier = Modifier.fillMaxSize()
                .onGloballyPositioned { gridOrigin = it.positionInRoot() }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            val hit = grid.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                pos.x >= info.offset.x && pos.x <= info.offset.x + info.size.width &&
                                    pos.y >= info.offset.y && pos.y <= info.offset.y + info.size.height
                            }
                            dragId = hit?.key as? Long
                            dragOffset = Offset.Zero
                            pointer = gridOrigin + pos
                            browser.tabs.firstOrNull { it.id == dragId }?.let { browser.capture(it) }
                        },
                        onDrag = { change, amount ->
                            val id = dragId ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragOffset += amount
                            pointer += amount
                            val local = pointer - gridOrigin
                            val items = grid.layoutInfo.visibleItemsInfo
                            val current = items.firstOrNull { it.key == id }
                            val target = items.firstOrNull { info ->
                                info.key != id &&
                                    local.x >= info.offset.x && local.x <= info.offset.x + info.size.width &&
                                    local.y >= info.offset.y && local.y <= info.offset.y + info.size.height
                            }
                            if (current != null && target != null) {
                                // the others slide aside; the dragged card stays under the finger
                                browser.move(id, target.key as Long)
                                dragOffset += Offset((current.offset.x - target.offset.x).toFloat(), (current.offset.y - target.offset.y).toFloat())
                            }
                            overChip = chips.entries.firstOrNull { it.value.contains(pointer) }?.key
                        },
                        onDragEnd = {
                            val id = dragId
                            val chip = overChip
                            if (id != null && chip != null) {
                                browser.tabs.firstOrNull { it.id == id }?.let { browser.setGroup(it, chip.takeIf { g -> g != 0L }) }
                            }
                            dragId = null
                            overChip = null
                            browser.saveSession()
                        },
                        onDragCancel = { dragId = null; overChip = null },
                    )
                },
        ) {
            items(shown, key = { it.id }) { tab ->
                val dragging = tab.id == dragId
                val g = browser.groups.firstOrNull { it.id == tab.group }
                TabCard(
                    activity, tab, tab.id == browser.activeId, g,
                    modifier = if (dragging) {
                        Modifier.zIndex(1f).graphicsLayer {
                            translationX = dragOffset.x
                            translationY = dragOffset.y
                            scaleX = 1.05f
                            scaleY = 1.05f
                            shadowElevation = 18f
                            alpha = if (overChip != null) 0.75f else 1f
                        }
                    } else Modifier.animateItem(),
                    onOpen = {
                        browser.select(tab.id)
                        onDone()
                    },
                    onClose = { browser.close(tab) },
                    onNewGroup = { onNewGroup(tab) },
                )
            }
        }
    }
}

@Composable
private fun GroupChip(label: String, color: Color?, selected: Boolean, target: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalOrbit.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape)
            .background(if (selected) (color ?: c.accent).copy(alpha = 0.18f) else c.surface)
            .border(if (target) 2.dp else 1.dp, if (target) c.accent else if (selected) (color ?: c.accent) else c.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (selected && color != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.Edit, null, tint = c.muted, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.clip(RoundedCornerShape(17.dp)).background(if (selected) c.surface else c.surface2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(label, color = if (selected) c.text else c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun TabCard(
    activity: MainActivity,
    tab: Tab,
    active: Boolean,
    group: TabGroup?,
    modifier: Modifier,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onNewGroup: () -> Unit,
) {
    val c = LocalOrbit.current
    val browser = activity.browser
    val shape = RoundedCornerShape(16.dp)
    var menu by remember { mutableStateOf(false) }
    val tint = group?.let { Color(GroupColors[it.color.coerceIn(0, GroupColors.lastIndex)]) }
    Column(
        modifier.clip(shape).background(c.surface)
            .border(if (active) 2.dp else 1.dp, if (active) c.accent else tint?.copy(alpha = 0.7f) ?: c.border, shape)
            .clickable(onClick = onOpen),
    ) {
        if (tint != null) Box(Modifier.fillMaxWidth().height(4.dp).background(tint))
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (tab.isNewTab) stringResource(R.string.new_tab) else tab.title.ifBlank { Urls.display(tab.url) },
                color = c.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                Box(Modifier.size(30.dp).clip(CircleShape).clickable { menu = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.more), tint = c.muted, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(menu, { menu = false }, containerColor = c.surface) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.group_new), color = c.text) },
                        leadingIcon = { Icon(Icons.Filled.Add, null, tint = c.muted) },
                        onClick = { menu = false; onNewGroup() },
                    )
                    browser.groups.filter { it.id != tab.group }.forEach { g ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_move_to, g.name), color = c.text) },
                            leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(Color(GroupColors[g.color.coerceIn(0, GroupColors.lastIndex)]))) },
                            onClick = { menu = false; browser.setGroup(tab, g.id) },
                        )
                    }
                    if (tab.group != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_remove), color = c.text) },
                            leadingIcon = { Icon(Icons.Filled.LinkOff, null, tint = c.muted) },
                            onClick = { menu = false; browser.setGroup(tab, null) },
                        )
                    }
                    HorizontalDivider(color = c.border)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.close), color = c.text) },
                        leadingIcon = { Icon(Icons.Filled.Close, null, tint = c.muted) },
                        onClick = { menu = false; onClose() },
                    )
                }
            }
            Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, stringResource(R.string.close), tint = c.muted, modifier = Modifier.size(16.dp))
            }
        }
        TabPreview(tab, Modifier.fillMaxWidth().aspectRatio(0.78f))
    }
}

@Composable
private fun GroupDialog(browser: Browser, group: TabGroup, onClose: () -> Unit) {
    val c = LocalOrbit.current
    var name by remember { mutableStateOf(group.name) }
    var color by remember { mutableIntStateOf(group.color) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.group_edit)) },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        name, { name = it.take(40) }, singleLine = true,
                        textStyle = TextStyle(color = c.text, fontSize = 16.sp), cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GroupColors.forEachIndexed { i, col ->
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(Color(col))
                                .border(if (i == color) 3.dp else 0.dp, c.text, CircleShape)
                                .clickable { color = i },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row {
                    TextButton(onClick = { browser.ungroup(group); onClose() }) { Text(stringResource(R.string.group_ungroup), color = c.muted) }
                    TextButton(onClick = { browser.closeGroup(group); onClose() }) { Text(stringResource(R.string.group_close), color = c.muted) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { browser.editGroup(group, name, color); onClose() }) { Text(stringResource(R.string.save), color = c.accent) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel), color = c.muted) } },
        containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
    )
}

@Composable
fun NameDialog(title: String, start: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    val c = LocalOrbit.current
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) Text(stringResource(R.string.group_name_hint), color = c.muted, fontSize = 16.sp)
                BasicTextField(
                    name, { name = it.take(40) }, singleLine = true,
                    textStyle = TextStyle(color = c.text, fontSize = 16.sp), cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name); onClose() }) { Text(stringResource(R.string.save), color = c.accent) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel), color = c.muted) } },
        containerColor = c.surface, titleContentColor = c.text, textContentColor = c.muted,
    )
}

@Composable
private fun RemoteTabs(activity: MainActivity, onDone: () -> Unit) {
    val c = LocalOrbit.current
    val store = activity.store
    val browser = activity.browser
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Computer, null, tint = c.accent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(store.remoteDevice.ifBlank { stringResource(R.string.remote_tabs) }, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.remote_synced, Format.ago(LocalContext.current, store.remoteTime)),
                    color = c.muted, fontSize = 12.sp,
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(store.remoteTabs) { link ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        browser.open(link.url)
                        browser.showRemote = false
                        onDone()
                    }.padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LetterIcon(link.url, link.title, 34)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(link.title.ifBlank { Urls.display(link.url) }, color = c.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Urls.display(link.url), color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
