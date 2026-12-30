package com.workkit.workbench.feature.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.BookmarkItem
import com.workkit.workbench.domain.model.BrowserHistoryItem
import com.workkit.workbench.domain.model.DohConfig
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import java.net.URI

/**
 * Full-screen GeckoView Smart Browser styled after Google Chrome / React SmartBrowserView.
 *
 * - Compact 54dp top omnibox bar only (zero permanent bottom toolbar).
 * - Pill BasicTextField omnibox (40dp height) with site security/shield button & refresh/stop.
 * - Square Chrome tab counter button opening a fullscreen 2-column tab grid switcher.
 * - Chrome 3-dot overflow menu with a top 5-icon quick action row and clean compact items.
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
    isDarkTheme: Boolean = false,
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
    onTogglePrivacyMode: () -> Unit = {},
    onToggleTheme: () -> Unit = {},
    onToggleSiteException: (String) -> Unit = {},
    onRefreshFilters: () -> Unit,
    onClearCookies: () -> Unit = {},
    onClearCaches: () -> Unit = {},
    onClearAllSiteData: () -> Unit = {},
    dohConfig: DohConfig = DohConfig(),
    dohTesting: Boolean = false,
    dohTestOutcome: DohTestOutcome? = null,
    onRunDohTest: () -> Unit = {},
    onOpenNewTabWithUrl: (String, Boolean) -> Unit = { _, _ -> },
    onOpenMiniPlayer: () -> Unit = {},
    onToggleMiniPlayerPlayPause: () -> Unit = {},
    onPrevMiniPlayer: () -> Unit = {},
    onNextMiniPlayer: () -> Unit = {},
    onDismissMiniPlayer: () -> Unit = {},
    onDismissContextMenu: () -> Unit = {},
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
    val isPrivateActive = activeTab?.isPrivate == true || privacyMode
    val isSiteWhitelisted = activeHost != null && adBlockExceptions.any {
        activeHost == it || activeHost.endsWith(".$it")
    }
    val isHttps = activeUrl.startsWith("https://", ignoreCase = true)
    val isInsecureHttp = activeUrl.startsWith("http://", ignoreCase = true)
    val isBookmarked = bookmarks.any { it.url == activeUrl }
    val detectedMediaCount = activeTab?.detectedMedia?.size ?: 0

    val semantic = WorkBenchColors
    val focusManager = LocalFocusManager.current

    var addressText by remember(activeTab?.id) { mutableStateOf(activeUrl) }
    var isAddressFocused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showTabsSwitcher by remember { mutableStateOf(false) }
    var showShieldDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showMediaDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showClearSiteDataDialog by remember { mutableStateOf(false) }

    // Chrome Privacy palette matching SmartBrowserView.tsx
    val headerBg = if (isPrivateActive) Color(0xFF18181B) else MaterialTheme.colorScheme.surface
    val headerFg = if (isPrivateActive) Color(0xFFF4F4F5) else MaterialTheme.colorScheme.onSurface
    val headerMuted = if (isPrivateActive) Color(0xFFA1A1AA) else MaterialTheme.colorScheme.onSurfaceVariant
    val headerBorder = if (isPrivateActive) Color(0xFF27272A) else MaterialTheme.colorScheme.outlineVariant
    val pillBg = if (isPrivateActive) Color(0xFF27272A) else MaterialTheme.colorScheme.surfaceContainer
    val privacyAccent = Color(0xFFA78BFA)

    BackHandler {
        when {
            showTabsSwitcher -> showTabsSwitcher = false
            activeTab?.canGoBack == true -> onBack()
            else -> onCloseToHome()
        }
    }

    LaunchedEffect(activeTab?.id, activeUrl, isAddressFocused) {
        if (!isAddressFocused) {
            addressText = activeUrl
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(headerBg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Compact 54dp Chrome-style Top Toolbar (ONLY toolbar — zero bottom bar!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Back button (40dp Chrome touch target)
                    IconButton(
                        onClick = {
                            if (activeTab?.canGoBack == true) onBack() else onCloseToHome()
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            tint = headerFg,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    // Chrome Pill Omnibox (40dp height using BasicTextField — NOT bulky OutlinedTextField)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .border(
                                width = if (isAddressFocused) 1.dp else 0.dp,
                                color = when {
                                    isAddressFocused && isPrivateActive -> privacyAccent.copy(alpha = 0.7f)
                                    isAddressFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                    else -> Color.Transparent
                                },
                                shape = RoundedCornerShape(999.dp),
                            )
                            .padding(start = 4.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // Left Site Security / Shield / Privacy Button
                        val shieldTint = when {
                            isPrivateActive -> privacyAccent
                            isInsecureHttp -> semantic.warning
                            adShieldEnabled && !isSiteWhitelisted -> semantic.success
                            else -> headerMuted
                        }
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    menuExpanded = false
                                    showShieldDialog = true
                                }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = when {
                                    isPrivateActive -> Icons.Outlined.VisibilityOff
                                    isInsecureHttp -> Icons.Outlined.LockOpen
                                    isHttps -> Icons.Outlined.Lock
                                    else -> Icons.Outlined.Shield
                                },
                                contentDescription = "Info situs & perisai",
                                tint = shieldTint,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        // Compact Omnibox Text Input
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (addressText.isEmpty()) {
                                Text(
                                    text = "Telusuri atau ketik URL",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                    color = headerMuted.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = addressText,
                                onValueChange = { addressText = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = headerFg,
                                ),
                                cursorBrush = SolidColor(
                                    if (isPrivateActive) privacyAccent else MaterialTheme.colorScheme.primary,
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        val query = addressText.trim()
                                        if (query.isNotEmpty()) {
                                            focusManager.clearFocus()
                                            onSubmitAddress(query)
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { state ->
                                        isAddressFocused = state.isFocused
                                    },
                            )
                        }

                        // Right Clear (when typing) or Refresh/Stop
                        IconButton(
                            onClick = {
                                if (isAddressFocused && addressText.isNotEmpty()) {
                                    addressText = ""
                                } else {
                                    onReloadOrStop()
                                }
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = if ((isAddressFocused && addressText.isNotEmpty()) || activeTab?.isLoading == true) {
                                    Icons.Outlined.Close
                                } else {
                                    Icons.Outlined.Refresh
                                },
                                contentDescription = if (activeTab?.isLoading == true) "Stop" else "Muat ulang",
                                tint = headerMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Chrome Square Tab Counter Button
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                menuExpanded = false
                                showTabsSwitcher = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(21.dp)
                                .border(
                                    width = 1.8.dp,
                                    color = headerFg,
                                    shape = RoundedCornerShape(6.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tabsSnapshot.tabs.size.coerceAtLeast(1).let {
                                    if (it > 99) ":D" else it.toString()
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 11.sp,
                                ),
                                color = headerFg,
                            )
                        }
                    }

                    // Chrome 3-Dot Overflow Menu
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Opsi lainnya",
                                    tint = headerFg,
                                    modifier = Modifier.size(21.dp),
                                )
                                if (detectedMediaCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .border(1.5.dp, headerBg, CircleShape),
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(276.dp),
                        ) {
                            // Chrome Top 5-Icon Quick Action Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
                                    .height(48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChromeQuickActionIcon(
                                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = "Maju",
                                    enabled = activeTab?.canGoForward == true,
                                    onClick = {
                                        menuExpanded = false
                                        onForward()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                ChromeQuickActionIcon(
                                    icon = if (isBookmarked) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                                    contentDescription = if (isBookmarked) "Hapus bookmark" else "Simpan bookmark",
                                    tint = if (isBookmarked) semantic.warning else MaterialTheme.colorScheme.onSurface,
                                    onClick = {
                                        menuExpanded = false
                                        if (activeUrl.isNotBlank()) {
                                            onToggleBookmark(activeUrl, activeTab?.title ?: activeUrl)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clickable {
                                            menuExpanded = false
                                            showMediaDialog = true
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = "Media terdeteksi",
                                            tint = if (detectedMediaCount > 0) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                        if (detectedMediaCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                            ) {
                                                Text(
                                                    text = detectedMediaCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        lineHeight = 10.sp,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                                ChromeQuickActionIcon(
                                    icon = Icons.Outlined.Info,
                                    contentDescription = "Info & perisai situs",
                                    onClick = {
                                        menuExpanded = false
                                        showShieldDialog = true
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                ChromeQuickActionIcon(
                                    icon = if (activeTab?.isLoading == true) Icons.Outlined.Close else Icons.Outlined.Refresh,
                                    contentDescription = if (activeTab?.isLoading == true) "Stop" else "Muat ulang",
                                    onClick = {
                                        menuExpanded = false
                                        onReloadOrStop()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                            Spacer(modifier = Modifier.height(4.dp))
                            ChromeMenuRow(
                                icon = Icons.Outlined.AddBox,
                                label = "Tab baru",
                                onClick = {
                                    menuExpanded = false
                                    onNewTab(false)
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.VisibilityOff,
                                label = "Mode Privasi",
                                iconTint = if (isPrivateActive) privacyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                trailingText = if (isPrivateActive) "Aktif" else "Off",
                                trailingColor = if (isPrivateActive) privacyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = {
                                    menuExpanded = false
                                    onTogglePrivacyMode()
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.History,
                                label = "Riwayat",
                                trailingText = history.size.toString(),
                                onClick = {
                                    menuExpanded = false
                                    showHistoryDialog = true
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.Bookmark,
                                label = "Bookmark",
                                trailingText = bookmarks.size.toString(),
                                onClick = {
                                    menuExpanded = false
                                    showBookmarksDialog = true
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.DeleteSweep,
                                label = "Hapus data penjelajahan",
                                onClick = {
                                    menuExpanded = false
                                    showClearSiteDataDialog = true
                                },
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            )

                            ChromeMenuRow(
                                icon = if (activeTab?.desktopMode == true) Icons.Outlined.DesktopWindows else Icons.Outlined.Smartphone,
                                label = "Situs desktop",
                                trailingIcon = if (activeTab?.desktopMode == true) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                trailingIconTint = if (activeTab?.desktopMode == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = {
                                    menuExpanded = false
                                    onToggleDesktop()
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.VerifiedUser,
                                label = "Perlindungan Perisai",
                                iconTint = if (adShieldEnabled && !isSiteWhitelisted) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                trailingText = if (!adShieldEnabled) "Off" else if (isSiteWhitelisted) "Allowlist" else "Aktif",
                                trailingColor = if (adShieldEnabled && !isSiteWhitelisted) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = {
                                    menuExpanded = false
                                    showShieldDialog = true
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.Dns,
                                label = "Diagnostik & Cookie",
                                onClick = {
                                    menuExpanded = false
                                    showDiagnosticsDialog = true
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.PlayCircle,
                                label = "Mini Player Media",
                                onClick = {
                                    menuExpanded = false
                                    onOpenMiniPlayer()
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.PictureInPictureAlt,
                                label = "Picture-in-Picture",
                                onClick = {
                                    menuExpanded = false
                                    onEnterPip()
                                },
                            )
                            ChromeMenuRow(
                                icon = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                label = if (isDarkTheme) "Tema Terang" else "Tema Gelap",
                                onClick = {
                                    menuExpanded = false
                                    onToggleTheme()
                                },
                            )
                            ChromeMenuRow(
                                icon = Icons.Outlined.Settings,
                                label = "Pengaturan Browser",
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettings()
                                },
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            )

                            ChromeMenuRow(
                                icon = Icons.Outlined.Home,
                                label = "Beranda WorkBench",
                                onClick = {
                                    menuExpanded = false
                                    onCloseToHome()
                                },
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }

                // Bottom hairline divider
                HorizontalDivider(thickness = 1.dp, color = headerBorder)
            }

            // Razor-thin Chrome linear loading progress bar anchored at header bottom edge
            if (activeTab?.isLoading == true) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(8, 100)) / 100f },
                    color = if (isPrivateActive) privacyAccent else MaterialTheme.colorScheme.primary,
                    trackColor = headerBorder.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter),
                )
            }
        }

        // Transient status notice bar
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
                    .background(MaterialTheme.colorScheme.background)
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

        // Floating in-app YouTube / Media Mini Player bar (only when active)
        if (tabsSnapshot.miniPlayer.isVisible) {
            YouTubeMiniPlayerBar(
                state = tabsSnapshot.miniPlayer,
                onTogglePlayPause = onToggleMiniPlayerPlayPause,
                onPrev = onPrevMiniPlayer,
                onNext = onNextMiniPlayer,
                onOpenTab = { url -> onOpenUrlFromSheet(url) },
                onEnterPip = onEnterPip,
                onDismiss = onDismissMiniPlayer,
            )
        }
    }

    // Chrome-Style Fullscreen 2-Column Tab Grid Switcher
    if (showTabsSwitcher) {
        Dialog(
            onDismissRequest = { showTabsSwitcher = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ChromeTabsSwitcherOverlay(
                tabsSnapshot = tabsSnapshot,
                privacyMode = privacyMode,
                onSelectTab = { id ->
                    onSwitchTab(id)
                    showTabsSwitcher = false
                },
                onCloseTab = onCloseTab,
                onRestoreClosedTab = { id ->
                    onRestoreClosedTab(id)
                    showTabsSwitcher = false
                },
                onNewTab = { isPriv ->
                    onNewTab(isPriv)
                    showTabsSwitcher = false
                },
                onTogglePrivacyMode = {
                    onTogglePrivacyMode()
                },
                onCloseAllPrivate = onCloseAllPrivate,
                onDismiss = { showTabsSwitcher = false },
            )
        }
    }

    // Site Info & Shield Dialog (matching React shieldSheetOpen)
    if (showShieldDialog) {
        AlertDialog(
            onDismissRequest = { showShieldDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (adShieldEnabled && !isSiteWhitelisted) Icons.Outlined.VerifiedUser else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (adShieldEnabled && !isSiteWhitelisted) semantic.success else semantic.warning,
                    )
                    Text("Perlindungan Perisai")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = when {
                            !adShieldEnabled -> "AdShield dimatikan secara global."
                            isSiteWhitelisted && activeHost != null -> "AdShield dijeda di $activeHost (Allowlist)."
                            activeHost != null -> "Multi-Layer AdShield aktif di $activeHost."
                            else -> "Multi-Layer AdShield aktif."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Aturan Filter Aktif",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${tabsSnapshot.filterRuleCount} domain",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    if (activeHost != null) {
                        OutlinedButton(
                            onClick = { onToggleSiteException(activeHost) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (isSiteWhitelisted) "Aktifkan Proteksi di $activeHost"
                                else "Nonaktifkan di $activeHost",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = onToggleAdShield,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (adShieldEnabled) "Matikan Perisai Global" else "Aktifkan Perisai Global")
                    }
                    OutlinedButton(
                        enabled = !tabsSnapshot.updatingFilters,
                        onClick = onRefreshFilters,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (tabsSnapshot.updatingFilters) "Memperbarui Filter..." else "Perbarui Filter AdBlock")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showShieldDialog = false }) { Text("Tutup") }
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

    // Long-press link/media context menu bottom sheet
    val ctxItem = tabsSnapshot.contextMenuItem
    if (ctxItem != null && ctxItem.primaryUrl != null) {
        LinkContextMenuSheet(
            item = ctxItem,
            onOpenInNewTab = { url -> onOpenNewTabWithUrl(url, false) },
            onOpenInPrivateTab = { url -> onOpenNewTabWithUrl(url, true) },
            onDownloadUrl = { url, title -> onQueueMediaDownload(url, title ?: "download") },
            onDismiss = onDismissContextMenu,
        )
    }

    // Website Compatibility Diagnostics + Cookie Manager Dialog
    if (showDiagnosticsDialog) {
        val diagSummary = remember(
            activeTab,
            adShieldEnabled,
            adBlockExceptions,
            tabsSnapshot.domShieldInstalled,
            tabsSnapshot.filterRuleCount,
        ) {
            DomShieldHelper.buildDiagnostics(
                tab = activeTab,
                adShieldEnabled = adShieldEnabled,
                exceptions = adBlockExceptions,
                domShieldInstalled = tabsSnapshot.domShieldInstalled,
                filterRuleCount = tabsSnapshot.filterRuleCount,
            )
        }
        BrowserDiagnosticsDialog(
            summary = diagSummary,
            dohConfig = dohConfig,
            dohTesting = dohTesting,
            dohTestOutcome = dohTestOutcome,
            onRunDohTest = onRunDohTest,
            onToggleSiteException = onToggleSiteException,
            onClearCookies = onClearCookies,
            onClearCaches = onClearCaches,
            onClearAllSiteData = onClearAllSiteData,
            onDismiss = { showDiagnosticsDialog = false },
        )
    }
}

@Composable
private fun ChromeQuickActionIcon(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ChromeMenuRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingText: String? = null,
    trailingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingIcon: ImageVector? = null,
    trailingIconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = trailingColor,
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = trailingIconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ChromeTabsSwitcherOverlay(
    tabsSnapshot: BrowserTabsSnapshot,
    privacyMode: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onRestoreClosedTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onTogglePrivacyMode: () -> Unit,
    onCloseAllPrivate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val privacyAccent = Color(0xFFA78BFA)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Chrome Tab Switcher Header (56dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onNewTab(privacyMode) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Tab baru",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (privacyMode) privacyAccent.copy(alpha = 0.2f) else Color.Transparent,
                    border = if (privacyMode) BorderStroke(1.dp, privacyAccent.copy(alpha = 0.5f)) else null,
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onTogglePrivacyMode),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VisibilityOff,
                            contentDescription = null,
                            tint = if (privacyMode) privacyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = "Privasi",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            color = if (privacyMode) privacyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${tabsSnapshot.tabs.size} tab",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Tutup pengelola tab")
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        // Chrome 2-Column Tab Card Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            if (tabsSnapshot.tabs.any { it.isPrivate }) {
                item(span = { GridItemSpan(2) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onCloseAllPrivate) {
                            Text("Tutup semua tab privasi", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            items(tabsSnapshot.tabs, key = { it.id }) { tab ->
                val isCurrent = tab.id == tabsSnapshot.activeTabId
                val domain = extractTabDomain(tab.url)
                val borderColor = when {
                    isCurrent && tab.isPrivate -> privacyAccent
                    isCurrent -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(if (isCurrent) 2.dp else 1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        // Card Header Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectTab(tab.id) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (tab.isPrivate) privacyAccent.copy(alpha = 0.25f)
                                            else MaterialTheme.colorScheme.primaryContainer,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (tab.isPrivate) {
                                        Icon(
                                            imageVector = Icons.Outlined.VisibilityOff,
                                            contentDescription = null,
                                            tint = privacyAccent,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    } else {
                                        Text(
                                            text = domain.firstOrNull()?.uppercase() ?: "W",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                                Text(
                                    text = tab.title.ifBlank { domain },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (tabsSnapshot.tabs.size > 1) {
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Tutup tab",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        // Card Preview Body
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(106.dp)
                                .clickable { onSelectTab(tab.id) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = domain,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tab.url,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isCurrent) {
                                    Text(
                                        text = "Aktif",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (tab.isPrivate) privacyAccent else MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (tab.isPrivate) {
                                    Text(
                                        text = "Privasi",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = privacyAccent,
                                    )
                                }
                                if (tab.detectedMedia.isNotEmpty()) {
                                    Text(
                                        text = "${tab.detectedMedia.size} media",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (tabsSnapshot.recentlyClosed.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Baru Ditutup (${tabsSnapshot.recentlyClosed.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        tabsSnapshot.recentlyClosed.forEach { closed ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onRestoreClosedTab(closed.id) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = closed.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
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
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun extractTabDomain(rawUrl: String): String {
    if (rawUrl.isBlank()) return "Tab Baru"
    return runCatching {
        URI(rawUrl).host?.removePrefix("www.")?.ifBlank { rawUrl } ?: rawUrl
    }.getOrDefault(rawUrl)
}
