package com.workkit.workbench.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.workkit.workbench.domain.model.BookmarkItem
import com.workkit.workbench.domain.model.BrowserHistoryItem
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * Full-screen GeckoView Smart Browser (Phase 4).
 *
 * Architecture:
 * - Compact TOP browser toolbar only: [Back] [Address Bar + HTTPS + Refresh/Stop] [Tabs] [Menu]
 * - ZERO permanent bottom browser toolbar so sites like YouTube Mobile own the bottom edge naturally.
 * - Sessions live inside BrowserTabManager (not destroyed when switching screens).
 * - Zero Android WebView fallback.
 */
@Composable
fun SmartBrowserScreen(
    tabsSnapshot: BrowserTabsSnapshot,
    activeSession: GeckoSession?,
    bookmarks: List<BookmarkItem>,
    history: List<BrowserHistoryItem>,
    adShieldEnabled: Boolean,
    adBlockExceptions: Set<String> = emptySet(),
    privacyMode: Boolean,
    onSubmitAddress: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onSwitchTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onRestoreClosedTab: (String) -> Unit = {},
    onCloseAllPrivate: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleAdShield: () -> Unit,
    onToggleSiteException: (String) -> Unit = {},
    onRefreshFilters: () -> Unit,
    onClearAllSiteData: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onToggleBookmark: (String, String) -> Unit,
    onQueueMediaDownload: (String, String) -> Unit,
    onOpenUrlFromSheet: (String) -> Unit,
    onEnterPip: () -> Unit = {},
    onCloseToHome: () -> Unit,
    onClearNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTab = tabsSnapshot.activeTab
    val activeUrl = activeTab?.url.orEmpty()
    val activeHost = remember(activeUrl) { AdBlockEngine.normalizeExceptionHost(activeUrl) }
    val isSiteWhitelisted = activeHost != null && adBlockExceptions.any {
        activeHost == it || activeHost.endsWith(".$it")
    }
    val isHttps = activeUrl.startsWith("https://", ignoreCase = true)
    val isBookmarked = bookmarks.any { it.url == activeUrl }

    var addressText by remember(activeTab?.id, activeUrl) { mutableStateOf(activeUrl) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showTabsDialog by remember { mutableStateOf(false) }
    var showMediaDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showClearSiteDataDialog by remember { mutableStateOf(false) }

    BackHandler {
        if (activeTab?.canGoBack == true) {
            onBack()
        } else {
            onCloseToHome()
        }
    }

    LaunchedEffect(activeTab?.url) {
        if (!activeTab?.url.isNullOrBlank()) {
            addressText = activeTab!!.url
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Compact Top Browser Toolbar (ONLY toolbar — zero bottom bar!)
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = {
                        if (activeTab?.canGoBack == true) onBack() else onCloseToHome()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                        )
                    }

                    OutlinedTextField(
                        value = addressText,
                        onValueChange = { addressText = it },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                        leadingIcon = {
                            Icon(
                                imageVector = if (isHttps) Icons.Outlined.Lock else Icons.Outlined.Public,
                                contentDescription = if (isHttps) "HTTPS" else "HTTP",
                                tint = if (isHttps) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = onReloadOrStop,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = if (activeTab?.isLoading == true) {
                                        Icons.Outlined.Close
                                    } else {
                                        Icons.Outlined.Refresh
                                    },
                                    contentDescription = if (activeTab?.isLoading == true) "Stop" else "Refresh",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (addressText.isNotBlank()) {
                                    onSubmitAddress(addressText)
                                }
                            }
                        ),
                    )

                    // Tabs Count Button
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(32.dp)
                            .clickable { showTabsDialog = true },
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = tabsSnapshot.tabs.size.coerceAtLeast(1).toString(),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    // Overflow Menu
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Menu browser",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Maju (Forward)") },
                            enabled = activeTab?.canGoForward == true,
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null) },
                            onClick = {
                                menuExpanded = false
                                onForward()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (isBookmarked) "Hapus Bookmark" else "Simpan Bookmark") },
                            leadingIcon = {
                                Icon(
                                    if (isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                    null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                if (activeUrl.isNotBlank()) {
                                    onToggleBookmark(activeUrl, activeTab?.title ?: activeUrl)
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                val count = activeTab?.detectedMedia?.size ?: 0
                                Text("Media Terdeteksi ($count)")
                            },
                            leadingIcon = { Icon(Icons.Outlined.Download, null) },
                            onClick = {
                                menuExpanded = false
                                showMediaDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Tab Baru") },
                            leadingIcon = { Icon(Icons.Outlined.Add, null) },
                            onClick = {
                                menuExpanded = false
                                onNewTab(false)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Tab Privasi (DuckDuckGo)") },
                            leadingIcon = { Icon(Icons.Outlined.Shield, null) },
                            onClick = {
                                menuExpanded = false
                                onNewTab(true)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (activeTab?.desktopMode == true) "Mode Mobile" else "Mode Desktop") },
                            leadingIcon = { Icon(Icons.Outlined.DesktopWindows, null) },
                            onClick = {
                                menuExpanded = false
                                onToggleDesktop()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Mode Picture-in-Picture") },
                            leadingIcon = { Icon(Icons.Outlined.PictureInPictureAlt, null) },
                            onClick = {
                                menuExpanded = false
                                onEnterPip()
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text("AdShield: ${if (adShieldEnabled) "Aktif" else "Nonaktif"} (${tabsSnapshot.filterRuleCount} domain)")
                            },
                            leadingIcon = { Icon(Icons.Outlined.Shield, null) },
                            onClick = {
                                menuExpanded = false
                                onToggleAdShield()
                            },
                        )
                        if (activeHost != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (isSiteWhitelisted) "Aktifkan AdBlock di $activeHost"
                                        else "Whitelist $activeHost",
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleSiteException(activeHost)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(if (tabsSnapshot.updatingFilters) "Memperbarui Filter..." else "Perbarui Filter AdBlock")
                            },
                            enabled = !tabsSnapshot.updatingFilters,
                            onClick = {
                                menuExpanded = false
                                onRefreshFilters()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus Cookie & Data Situs") },
                            onClick = {
                                menuExpanded = false
                                showClearSiteDataDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Bookmark (${bookmarks.size})") },
                            leadingIcon = { Icon(Icons.Outlined.Bookmark, null) },
                            onClick = {
                                menuExpanded = false
                                showBookmarksDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Riwayat (${history.size})") },
                            leadingIcon = { Icon(Icons.Outlined.History, null) },
                            onClick = {
                                menuExpanded = false
                                showHistoryDialog = true
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Pengaturan Browser & DoH") },
                            onClick = {
                                menuExpanded = false
                                onOpenSettings()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Beranda WorkBench") },
                            leadingIcon = { Icon(Icons.Outlined.Home, null) },
                            onClick = {
                                menuExpanded = false
                                onCloseToHome()
                            },
                        )
                    }
                }

                if (activeTab?.isLoading == true) {
                    LinearProgressIndicator(
                        progress = { activeTab.progress.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val notice = tabsSnapshot.statusNotice
                if (!notice.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onClearNotice() },
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Full-Screen GeckoView Viewport
        if (activeSession != null) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    GeckoView(ctx).apply {
                        setSession(activeSession)
                    }
                },
                update = { view ->
                    if (view.session != activeSession) {
                        view.releaseSession()
                        view.setSession(activeSession)
                    }
                },
                onRelease = { view ->
                    // Release view attachment WITHOUT closing the persistent session!
                    view.releaseSession()
                },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Tidak ada tab aktif.", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = { onNewTab(privacyMode) }) {
                    Text("Buka Tab Baru")
                }
            }
        }
    }

    // Tabs Switcher Dialog
    if (showTabsDialog) {
        AlertDialog(
            onDismissRequest = { showTabsDialog = false },
            title = { Text("Tab Aktif (${tabsSnapshot.tabs.size})") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabsSnapshot.tabs, key = { it.id }) { tab ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (tab.id == tabsSnapshot.activeTabId) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSwitchTab(tab.id)
                                    showTabsDialog = false
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = (if (tab.isPrivate) "[Privasi] " else "") + tab.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tab.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onCloseTab(tab.id) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Tutup tab")
                                }
                            }
                        }
                    }
                    if (tabsSnapshot.recentlyClosed.isNotEmpty()) {
                        item(key = "recently_closed_header") {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Baru Ditutup (${tabsSnapshot.recentlyClosed.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(tabsSnapshot.recentlyClosed, key = { it.id }) { closed ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onRestoreClosedTab(closed.id)
                                        showTabsDialog = false
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = closed.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = closed.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = "Pulihkan",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tabsSnapshot.tabs.any { it.isPrivate }) {
                        TextButton(onClick = {
                            onCloseAllPrivate()
                            showTabsDialog = false
                        }) {
                            Text("Tutup Privasi")
                        }
                    }
                    TextButton(onClick = {
                        onNewTab(false)
                        showTabsDialog = false
                    }) {
                        Text("+ Tab")
                    }
                    TextButton(onClick = { showTabsDialog = false }) {
                        Text("Tutup")
                    }
                }
            },
        )
    }

    // Detected Media (Video Sniffer) Dialog
    if (showMediaDialog) {
        val detected = activeTab?.detectedMedia.orEmpty()
        AlertDialog(
            onDismissRequest = { showMediaDialog = false },
            title = { Text("Media Terdeteksi (${detected.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Catatan: Media yang dilindungi enkripsi/DRM tidak dapat diunduh.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (detected.isEmpty()) {
                        Text("Belum ada media terdeteksi pada halaman ini.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(detected, key = { it.id }) { media ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${media.kind.uppercase()} · ${media.title}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = media.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    TextButton(onClick = {
                                        onQueueMediaDownload(media.url, media.title)
                                        showMediaDialog = false
                                    }) {
                                        Text("Unduh")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMediaDialog = false }) { Text("Tutup") }
            },
        )
    }

    // Bookmarks Dialog
    if (showBookmarksDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarksDialog = false },
            title = { Text("Bookmark (${bookmarks.size})") },
            text = {
                if (bookmarks.isEmpty()) {
                    Text("Belum ada bookmark tersimpan.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onOpenUrlFromSheet(bm.url)
                                        showBookmarksDialog = false
                                    }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(bm.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(bm.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBookmarksDialog = false }) { Text("Tutup") } },
        )
    }

    // History Dialog
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Riwayat Browser (${history.size})") },
            text = {
                if (history.isEmpty()) {
                    Text("Belum ada riwayat.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(history.take(40), key = { it.id }) { entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onOpenUrlFromSheet(entry.url)
                                        showHistoryDialog = false
                                    }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(entry.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.domain, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Tutup") } },
        )
    }

    if (showClearSiteDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearSiteDataDialog = false },
            title = { Text("Hapus Cookie & Data Situs?") },
            text = { Text("Semua cookie, cache, dan penyimpanan situs di Smart Browser akan dibersihkan.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearSiteDataDialog = false
                        onClearAllSiteData()
                    },
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSiteDataDialog = false }) { Text("Batal") }
            },
        )
    }
}
