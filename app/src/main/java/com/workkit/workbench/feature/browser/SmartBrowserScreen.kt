package com.workkit.workbench.feature.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.BookmarkItem
import com.workkit.workbench.domain.model.BrowserHistoryItem
import com.workkit.workbench.domain.model.DohConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    isInPipMode: Boolean = false,
    onExitFullScreen: () -> Unit = {},
    onResumeBrowser: () -> Unit = {},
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
    val keyboardController = LocalSoftwareKeyboardController.current
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val omniboxFocusRequester = remember { FocusRequester() }
    val isVideoFullscreen = tabsSnapshot.isFullscreen
    val hideBrowserChrome = isVideoFullscreen || isInPipMode

    var isOmniboxEditing by remember { mutableStateOf(false) }
    var addressFieldValue by remember(activeTab?.id) {
        mutableStateOf(TextFieldValue(text = activeUrl, selection = TextRange(activeUrl.length)))
    }
    var isAddressFocused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showTabsSwitcher by remember { mutableStateOf(false) }
    var showShieldDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showMediaDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showClearSiteDataDialog by remember { mutableStateOf(false) }

    val displayUrl = remember(activeUrl) { formatDisplayUrl(activeUrl) }
    val displayHost = remember(activeUrl) { extractTabDomain(activeUrl) }

    fun openOmnibox(selectCurrentUrl: Boolean) {
        menuExpanded = false
        addressFieldValue = if (selectCurrentUrl && activeUrl.isNotBlank()) {
            TextFieldValue(text = activeUrl, selection = TextRange(0, activeUrl.length))
        } else {
            TextFieldValue(text = "", selection = TextRange.Zero)
        }
        isOmniboxEditing = true
    }

    fun closeOmnibox() {
        isOmniboxEditing = false
        isAddressFocused = false
        addressFieldValue = TextFieldValue(text = activeUrl, selection = TextRange(activeUrl.length))
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun submitOmnibox(raw: String) {
        val query = raw.trim()
        if (query.isNotEmpty()) {
            isOmniboxEditing = false
            isAddressFocused = false
            focusManager.clearFocus()
            keyboardController?.hide()
            onSubmitAddress(query)
        }
    }

    // Matching suggestions shown only while typing inside the focused omnibox
    val omniboxSuggestions = remember(isOmniboxEditing, addressFieldValue.text, bookmarks, history) {
        val q = addressFieldValue.text.trim().lowercase()
        if (!isOmniboxEditing || q.isEmpty()) {
            emptyList()
        } else {
            val seen = LinkedHashSet<String>()
            val out = mutableListOf<OmniboxSuggestion>()
            for (bm in bookmarks) {
                if (bm.url.lowercase().contains(q) || bm.title.lowercase().contains(q)) {
                    if (seen.add(bm.url)) {
                        out.add(OmniboxSuggestion(title = bm.title.ifBlank { bm.url }, url = bm.url, isBookmark = true))
                    }
                }
                if (out.size >= 5) break
            }
            if (out.size < 5) {
                for (h in history) {
                    if (h.url.lowercase().contains(q) || h.title.lowercase().contains(q)) {
                        if (seen.add(h.url)) {
                            out.add(OmniboxSuggestion(title = h.title.ifBlank { h.url }, url = h.url, isBookmark = false))
                        }
                    }
                    if (out.size >= 5) break
                }
            }
            out
        }
    }

    // Chrome Privacy palette matching SmartBrowserView.tsx
    val headerBg = if (isPrivateActive) Color(0xFF18181B) else MaterialTheme.colorScheme.surface
    val headerFg = if (isPrivateActive) Color(0xFFF4F4F5) else MaterialTheme.colorScheme.onSurface
    val headerMuted = if (isPrivateActive) Color(0xFFA1A1AA) else MaterialTheme.colorScheme.onSurfaceVariant
    val headerBorder = if (isPrivateActive) Color(0xFF27272A) else MaterialTheme.colorScheme.outlineVariant
    val pillBg = if (isPrivateActive) Color(0xFF27272A) else MaterialTheme.colorScheme.surfaceContainer
    val omniboxCardBg = if (isPrivateActive) Color(0xFF232329) else MaterialTheme.colorScheme.surfaceContainerLow
    val privacyAccent = Color(0xFFA78BFA)

    BackHandler {
        when {
            isVideoFullscreen -> onExitFullScreen()
            isOmniboxEditing -> closeOmnibox()
            showTabsSwitcher -> showTabsSwitcher = false
            activeTab?.canGoBack == true -> onBack()
            else -> onCloseToHome()
        }
    }

    LaunchedEffect(hideBrowserChrome) {
        if (hideBrowserChrome && isOmniboxEditing) {
            closeOmnibox()
        }
        if (hideBrowserChrome) {
            menuExpanded = false
            showTabsSwitcher = false
        }
    }

    DisposableEffect(isVideoFullscreen, view) {
        val activity = context.findActivity()
        val window = activity?.window
        if (isVideoFullscreen && window != null) {
            val prevOrientation = activity.requestedOrientation
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.requestedOrientation = prevOrientation
            }
        } else {
            onDispose { }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumeBrowser()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(activeTab?.id, activeUrl, isOmniboxEditing) {
        if (!isOmniboxEditing) {
            addressFieldValue = TextFieldValue(text = activeUrl, selection = TextRange(activeUrl.length))
        }
    }

    LaunchedEffect(isOmniboxEditing) {
        if (isOmniboxEditing) {
            delay(40)
            runCatching { omniboxFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (hideBrowserChrome) Color.Black else headerBg)
            .let { base ->
                if (hideBrowserChrome) base else base.windowInsetsPadding(WindowInsets.safeDrawing)
            },
    ) {
        // Compact 54dp Chrome-style Top Toolbar (hidden during video fullscreen / PiP!)
        if (!hideBrowserChrome) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerBg),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Back button (36dp compact touch target)
                    IconButton(
                        onClick = {
                            if (activeTab?.canGoBack == true) onBack() else onCloseToHome()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            tint = headerFg,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    // Idle Chrome Pill URL Bar (single tap = focused omnibox; double tap/long press = edit full URL selected)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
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

                        // Compact display URL (clean host/path like Chrome)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .pointerInput(activeUrl) {
                                    detectTapGestures(
                                        onTap = { openOmnibox(selectCurrentUrl = false) },
                                        onDoubleTap = { openOmnibox(selectCurrentUrl = true) },
                                        onLongPress = { openOmnibox(selectCurrentUrl = true) },
                                    )
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = if (activeUrl.isBlank()) "Telusuri atau ketik URL" else displayUrl,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                color = if (activeUrl.isBlank()) headerMuted.copy(alpha = 0.78f) else headerFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Right Refresh/Stop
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
        }

        // Full-Screen GeckoView Viewport (TextureView ensures reliable compositing inside Compose NavHost/overlays)
        if (activeSession != null && activeSession.isOpen) {
            val bgColor = if (isDarkTheme || isPrivateActive) 0xFF18181B.toInt() else 0xFFFFFFFF.toInt()
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    GeckoView(ctx).apply {
                        setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
                        setBackgroundColor(bgColor)
                        coverUntilFirstPaint(android.graphics.Color.TRANSPARENT)
                        setSession(activeSession)
                        activeSession.setActive(true)
                    }
                },
                update = { view ->
                    view.setBackgroundColor(bgColor)
                    if (view.session !== activeSession) {
                        view.coverUntilFirstPaint(android.graphics.Color.TRANSPARENT)
                        view.releaseSession()
                        view.setSession(activeSession)
                        activeSession.setActive(true)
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

        // Floating in-app YouTube / Media Mini Player bar (hidden in fullscreen / PiP)
        if (!hideBrowserChrome && tabsSnapshot.miniPlayer.isVisible) {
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

    // Chrome-style Focused Omnibox Overlay (matches Chrome Android screenshot:
    // clean search/URL pill + Current Page card with Share / Copy / Edit-SelectAll)
    if (isOmniboxEditing) {
        val currentFieldValue by rememberUpdatedState(addressFieldValue)
        val accentColor = if (isPrivateActive) privacyAccent else MaterialTheme.colorScheme.primary
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(10f)
                .background(Color.Black.copy(alpha = if (isDarkTheme || isPrivateActive) 0.45f else 0.22f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { closeOmnibox() },
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 1) Top focused Search / URL Pill (no mic icon)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = omniboxCardBg,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { closeOmnibox() },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Tutup kolom URL",
                                tint = headerFg,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (addressFieldValue.text.isEmpty()) {
                                Text(
                                    text = "Telusuri atau ketik URL",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp),
                                    color = headerMuted.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = addressFieldValue,
                                onValueChange = { addressFieldValue = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 15.5.sp,
                                    color = headerFg,
                                ),
                                cursorBrush = SolidColor(accentColor),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go,
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = { submitOmnibox(addressFieldValue.text) },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(omniboxFocusRequester)
                                    .onFocusChanged { state ->
                                        isAddressFocused = state.isFocused
                                    }
                                    .pointerInput(Unit) {
                                        var lastTapUpTime = 0L
                                        var lastTapPos = Offset.Zero
                                        awaitEachGesture {
                                            val down = awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = PointerEventPass.Initial,
                                            )
                                            val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                                            if (up != null) {
                                                val downDuration = up.uptimeMillis - down.uptimeMillis
                                                val moveDist = (up.position - down.position).getDistance()
                                                if (downDuration < 300L && moveDist < 48f) {
                                                    val sincePrev = up.uptimeMillis - lastTapUpTime
                                                    val distPrev = (up.position - lastTapPos).getDistance()
                                                    if (sincePrev in 40L..340L && distPrev < 84f) {
                                                        lastTapUpTime = 0L
                                                        // Double-tap selects/blocks the ENTIRE URL (like Chrome)
                                                        val snapshot = currentFieldValue
                                                        if (snapshot.text.isNotEmpty()) {
                                                            coroutineScope.launch {
                                                                addressFieldValue = snapshot.copy(
                                                                    selection = TextRange(0, snapshot.text.length),
                                                                )
                                                                delay(40)
                                                                val latest = currentFieldValue
                                                                if (latest.text.isNotEmpty()) {
                                                                    addressFieldValue = latest.copy(
                                                                        selection = TextRange(0, latest.text.length),
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        lastTapUpTime = up.uptimeMillis
                                                        lastTapPos = up.position
                                                    }
                                                }
                                            }
                                        }
                                    },
                            )
                        }

                        if (addressFieldValue.text.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    addressFieldValue = TextFieldValue(text = "", selection = TextRange.Zero)
                                },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Hapus teks",
                                    tint = headerMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = headerMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                // 2) Current Page Action Card (exact Chrome reference: icon + title/url + Share / Copy / Edit)
                if (activeUrl.isNotBlank() && addressFieldValue.text.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = omniboxCardBg,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { closeOmnibox() }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // Site badge icon
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            if (isPrivateActive) privacyAccent.copy(alpha = 0.22f)
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isPrivateActive) {
                                        Icon(
                                            imageVector = Icons.Outlined.VisibilityOff,
                                            contentDescription = null,
                                            tint = privacyAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        val initial = displayHost.firstOrNull()?.uppercase()
                                        if (initial != null && initial[0].isLetterOrDigit()) {
                                            Text(
                                                text = initial,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.surface,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.Public,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.surface,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = activeTab?.title?.takeIf { it.isNotBlank() } ?: displayHost,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = headerFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = displayUrl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                        color = accentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            // Share
                            IconButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, activeUrl)
                                        activeTab?.title?.takeIf { it.isNotBlank() }?.let {
                                            putExtra(Intent.EXTRA_SUBJECT, it)
                                        }
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, "Bagikan tautan"))
                                    }
                                    closeOmnibox()
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = "Bagikan URL",
                                    tint = headerFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            // Copy link
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(activeUrl))
                                    Toast.makeText(context, "Link disalin", Toast.LENGTH_SHORT).show()
                                    closeOmnibox()
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Salin URL",
                                    tint = headerFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            // Edit URL (fills full URL & selects/blocks all of it!)
                            IconButton(
                                onClick = {
                                    addressFieldValue = TextFieldValue(
                                        text = activeUrl,
                                        selection = TextRange(0, activeUrl.length),
                                    )
                                    coroutineScope.launch {
                                        runCatching { omniboxFocusRequester.requestFocus() }
                                        keyboardController?.show()
                                    }
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit URL",
                                    tint = headerFg,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                // 3) Optional Bookmark / History suggestions while typing
                if (omniboxSuggestions.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = omniboxCardBg,
                        tonalElevation = 3.dp,
                        shadowElevation = 3.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            omniboxSuggestions.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { submitOmnibox(item.url) }
                                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = if (item.isBookmark) Icons.Outlined.StarOutline else Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = headerMuted,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                            color = headerFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = formatDisplayUrl(item.url),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                            color = accentColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            addressFieldValue = TextFieldValue(
                                                text = item.url,
                                                selection = TextRange(item.url.length),
                                            )
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.NorthWest,
                                            contentDescription = "Masukkan URL ke kolom",
                                            tint = headerMuted,
                                            modifier = Modifier.size(18.dp),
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
        // Chrome Tab Switcher Header (48dp compact)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 10.dp),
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

private data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean,
)

private fun formatDisplayUrl(rawUrl: String): String {
    if (rawUrl.isBlank()) return ""
    return rawUrl
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .trimEnd('/')
}

private fun extractTabDomain(rawUrl: String): String {
    if (rawUrl.isBlank()) return "Tab Baru"
    return runCatching {
        URI(rawUrl).host?.removePrefix("www.")?.ifBlank { rawUrl } ?: rawUrl
    }.getOrDefault(rawUrl)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
