package com.workkit.workbench.core.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.theme.WorkBenchTheme
import com.workkit.workbench.domain.model.HomeTab
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.domain.model.WorkBenchPluginContract
import com.workkit.workbench.feature.browser.BrowserTabManager
import com.workkit.workbench.feature.browser.SmartBrowserScreen
import com.workkit.workbench.feature.browserhome.BrowserHomeScreen
import com.workkit.workbench.feature.downloads.DownloadManagerController
import com.workkit.workbench.feature.downloads.DownloadManagerScreen
import com.workkit.workbench.feature.imageconverter.ImageConverterScreen
import com.workkit.workbench.feature.logs.LogsScreen
import com.workkit.workbench.feature.main.MainViewModel
import com.workkit.workbench.feature.plugins.PluginManagerRepository
import com.workkit.workbench.feature.plugins.PluginManagerScreen
import com.workkit.workbench.feature.queue.QueueScreen
import com.workkit.workbench.feature.settings.SettingsScreen
import com.workkit.workbench.feature.tools.ToolsHubScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkBenchAppRoot(
    browserTabManager: BrowserTabManager,
    downloadManagerController: DownloadManagerController,
    pluginManagerRepository: PluginManagerRepository,
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    onEnterPip: () -> Unit,
    isInPipMode: Boolean = false,
    onExitApp: () -> Unit,
    viewModel: MainViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tabsSnapshot by browserTabManager.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: WorkBenchDestination.BrowserHome.route
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var isVideoGrabInstalled by remember {
        mutableStateOf(pluginManagerRepository.isVideoGrabInstalled())
    }
    var isHealthPluginInstalled by remember {
        mutableStateOf(pluginManagerRepository.isHealthPluginInstalled())
    }
    var isMediaPluginInstalled by remember {
        mutableStateOf(pluginManagerRepository.isMediaPluginInstalled())
    }
    var isNetVncPluginInstalled by remember {
        mutableStateOf(pluginManagerRepository.isNetVncPluginInstalled())
    }

    DisposableEffect(lifecycleOwner, pluginManagerRepository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isVideoGrabInstalled = pluginManagerRepository.isVideoGrabInstalled()
                isHealthPluginInstalled = pluginManagerRepository.isHealthPluginInstalled()
                isMediaPluginInstalled = pluginManagerRepository.isMediaPluginInstalled()
                isNetVncPluginInstalled = pluginManagerRepository.isNetVncPluginInstalled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val isFullScreenBrowser = currentRoute == WorkBenchDestination.SmartBrowser.route
    val isPrimaryTab = currentRoute in setOf(
        WorkBenchDestination.BrowserHome.route,
        WorkBenchDestination.Tools.route,
        WorkBenchDestination.Queue.route,
        WorkBenchDestination.Logs.route,
    )

    BackHandler(enabled = currentRoute == WorkBenchDestination.BrowserHome.route) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressMs < 2000L) {
            onExitApp()
        } else {
            lastBackPressMs = now
            Toast.makeText(context, "Tekan sekali lagi untuk keluar", Toast.LENGTH_SHORT).show()
        }
    }

    val openPluginManager: () -> Unit = {
        navController.navigate(WorkBenchDestination.Plugins.route) { launchSingleTop = true }
    }

    val openTool: (ToolId) -> Unit = { toolId ->
        when (toolId) {
            ToolId.SMART_BROWSER -> {
                val isPrivate = uiState.preferences.privacyMode
                val defaultUrl = if (isPrivate) "https://duckduckgo.com" else "https://www.google.com"
                val active = tabsSnapshot.activeTab
                val targetUrl = if (active != null && active.isPrivate == isPrivate) active.url else defaultUrl
                browserTabManager.ensureTabForUrl(
                    url = targetUrl,
                    isPrivate = isPrivate,
                )
                navController.navigate(WorkBenchDestination.SmartBrowser.route) {
                    launchSingleTop = true
                }
            }
            ToolId.VIDEO_GRAB -> {
                val launched = pluginManagerRepository.openVideoGrab(
                    initialUrl = null,
                    videoOutputDir = uiState.preferences.videoOutputDir,
                    audioOutputDir = uiState.preferences.audioOutputDir,
                    autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                    darkTheme = uiState.preferences.darkTheme,
                    callerActivity = context.findActivity(),
                )
                isVideoGrabInstalled = pluginManagerRepository.isVideoGrabInstalled()
                if (!launched) {
                    Toast.makeText(
                        context,
                        "Pasang plugin Video Grab terlebih dahulu",
                        Toast.LENGTH_SHORT,
                    ).show()
                    openPluginManager()
                }
            }
            ToolId.COMPRESSOR -> {
                val launched = pluginManagerRepository.openMediaPlugin(
                    mode = WorkBenchPluginContract.MEDIA_MODE_COMPRESSOR,
                    videoOutputDir = uiState.preferences.videoOutputDir,
                    autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                    darkTheme = uiState.preferences.darkTheme,
                    callerActivity = context.findActivity(),
                )
                isMediaPluginInstalled = pluginManagerRepository.isMediaPluginInstalled()
                if (!launched) {
                    Toast.makeText(
                        context,
                        "Pasang plugin Media Studio terlebih dahulu",
                        Toast.LENGTH_SHORT,
                    ).show()
                    openPluginManager()
                }
            }
            ToolId.EDITOR -> {
                val launched = pluginManagerRepository.openMediaPlugin(
                    mode = WorkBenchPluginContract.MEDIA_MODE_EDITOR,
                    videoOutputDir = uiState.preferences.videoOutputDir,
                    autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                    darkTheme = uiState.preferences.darkTheme,
                    callerActivity = context.findActivity(),
                )
                isMediaPluginInstalled = pluginManagerRepository.isMediaPluginInstalled()
                if (!launched) {
                    Toast.makeText(
                        context,
                        "Pasang plugin Media Studio terlebih dahulu",
                        Toast.LENGTH_SHORT,
                    ).show()
                    openPluginManager()
                }
            }
            ToolId.IMAGE_CONVERTER -> navController.navigate(WorkBenchDestination.ImageConverter.route) { launchSingleTop = true }
            ToolId.HEALTH_API -> {
                val launched = pluginManagerRepository.openHealthPlugin(
                    darkTheme = uiState.preferences.darkTheme,
                    callerActivity = context.findActivity(),
                )
                isHealthPluginInstalled = pluginManagerRepository.isHealthPluginInstalled()
                if (!launched) {
                    Toast.makeText(
                        context,
                        "Pasang plugin SATUSEHAT & JKN terlebih dahulu",
                        Toast.LENGTH_SHORT,
                    ).show()
                    openPluginManager()
                }
            }
            ToolId.NET_VNC -> {
                val launched = pluginManagerRepository.openNetVncPlugin(
                    darkTheme = uiState.preferences.darkTheme,
                    callerActivity = context.findActivity(),
                )
                isNetVncPluginInstalled = pluginManagerRepository.isNetVncPluginInstalled()
                if (!launched) {
                    Toast.makeText(
                        context,
                        "Pasang plugin Network VNC Manager terlebih dahulu",
                        Toast.LENGTH_SHORT,
                    ).show()
                    openPluginManager()
                }
            }
            ToolId.DOWNLOAD_MANAGER -> navController.navigate(WorkBenchDestination.Downloads.route) { launchSingleTop = true }
        }
    }

    WorkBenchTheme(darkTheme = uiState.preferences.darkTheme) {
        Scaffold(
            containerColor = if (isFullScreenBrowser) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            },
            topBar = {
                if (isPrimaryTab) {
                    CompactTopAppBar(
                        modifier = Modifier.statusBarsPadding(),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(Color(0xFF0F766E), Color(0xFF1D4ED8))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "W",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 13.sp,
                                    )
                                }
                                Text(
                                    text = "WorkBench",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                        actions = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    IconButton(onClick = { viewModel.toggleDarkTheme() }) {
                                        Icon(
                                            imageVector = if (uiState.preferences.darkTheme) {
                                                Icons.Outlined.LightMode
                                            } else {
                                                Icons.Outlined.DarkMode
                                            },
                                            contentDescription = "Ubah tema",
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    IconButton(
                                        onClick = {
                                            navController.navigate(WorkBenchDestination.Settings.route) {
                                                launchSingleTop = true
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Settings,
                                            contentDescription = "Pengaturan",
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (!isFullScreenBrowser && isPrimaryTab) {
                    val navigatePrimaryTab: (String) -> Unit = { route ->
                        if (currentRoute != route) {
                            if (route == WorkBenchDestination.BrowserHome.route) {
                                val popped = navController.popBackStack(
                                    WorkBenchDestination.BrowserHome.route,
                                    inclusive = false,
                                )
                                if (!popped) {
                                    navController.navigate(WorkBenchDestination.BrowserHome.route) {
                                        popUpTo(0) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            } else {
                                navController.navigate(route) {
                                    popUpTo(WorkBenchDestination.BrowserHome.route) {
                                        inclusive = false
                                        saveState = false
                                    }
                                    launchSingleTop = true
                                    restoreState = false
                                }
                            }
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.navigationBarsPadding()) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CompactNavTabItem(
                                    selected = currentRoute == WorkBenchDestination.BrowserHome.route,
                                    icon = Icons.Outlined.Public,
                                    label = HomeTab.BROWSER.label,
                                    onClick = { navigatePrimaryTab(WorkBenchDestination.BrowserHome.route) },
                                    modifier = Modifier.weight(1f),
                                )
                                CompactNavTabItem(
                                    selected = currentRoute == WorkBenchDestination.Tools.route,
                                    icon = Icons.Outlined.GridView,
                                    label = HomeTab.TOOLS.label,
                                    onClick = { navigatePrimaryTab(WorkBenchDestination.Tools.route) },
                                    modifier = Modifier.weight(1f),
                                )
                                CompactNavTabItem(
                                    selected = currentRoute == WorkBenchDestination.Queue.route,
                                    icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                    label = HomeTab.QUEUE.label,
                                    onClick = { navigatePrimaryTab(WorkBenchDestination.Queue.route) },
                                    modifier = Modifier.weight(1f),
                                )
                                CompactNavTabItem(
                                    selected = currentRoute == WorkBenchDestination.Logs.route,
                                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    label = HomeTab.LOGS.label,
                                    onClick = { navigatePrimaryTab(WorkBenchDestination.Logs.route) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = WorkBenchDestination.BrowserHome.route,
                modifier = if (isFullScreenBrowser) Modifier else Modifier.padding(innerPadding),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) {
                composable(WorkBenchDestination.BrowserHome.route) {
                    val activeTab = tabsSnapshot.activeTab
                    BrowserHomeScreen(
                        uiState = uiState,
                        hasBrowserSession = activeTab != null,
                        lastBrowserTitle = activeTab?.title,
                        lastBrowserUrl = activeTab?.url,
                        onSubmitUrl = { input ->
                            val url = viewModel.resolveBrowserInput(input)
                            browserTabManager.ensureTabForUrl(url, uiState.preferences.privacyMode)
                            navController.navigate(WorkBenchDestination.SmartBrowser.route) {
                                launchSingleTop = true
                            }
                        },
                        onToggleAdShield = {
                            viewModel.setAdShieldEnabled(!uiState.preferences.adShieldEnabled)
                        },
                        onRefreshBrowser = {
                            activeTab?.id?.let(browserTabManager::reload)
                        },
                        onOpenActiveBrowser = {
                            openTool(ToolId.SMART_BROWSER)
                        },
                        onOpenTool = openTool,
                        onSeeAllTools = {
                            navController.navigate(WorkBenchDestination.Tools.route) { launchSingleTop = true }
                        },
                        onOpenQueue = {
                            navController.navigate(WorkBenchDestination.Queue.route) { launchSingleTop = true }
                        },
                        onOpenLogs = {
                            navController.navigate(WorkBenchDestination.Logs.route) { launchSingleTop = true }
                        },
                        onAddShortcut = viewModel::addShortcut,
                        onUpdateShortcut = viewModel::updateShortcut,
                        onDeleteShortcut = viewModel::deleteShortcut,
                        onResetShortcuts = viewModel::resetShortcuts,
                    )
                }
                composable(WorkBenchDestination.Tools.route) {
                    ToolsHubScreen(
                        uiState = uiState,
                        isVideoGrabInstalled = isVideoGrabInstalled,
                        isHealthPluginInstalled = isHealthPluginInstalled,
                        isMediaPluginInstalled = isMediaPluginInstalled,
                        isNetVncPluginInstalled = isNetVncPluginInstalled,
                        onOpenTool = openTool,
                        onOpenPluginManager = openPluginManager,
                    )
                }
                composable(WorkBenchDestination.Queue.route) {
                    QueueScreen(
                        uiState = uiState,
                        onCancelDownload = downloadManagerController::cancelDownload,
                        onOpenDownloads = {
                            navController.navigate(WorkBenchDestination.Downloads.route) { launchSingleTop = true }
                        },
                    )
                }
                composable(WorkBenchDestination.Logs.route) {
                    LogsScreen(
                        uiState = uiState,
                        onSelectFilter = viewModel::setLogModuleFilter,
                        onClearLogs = viewModel::clearLogs,
                    )
                }
                composable(
                    route = WorkBenchDestination.SmartBrowser.route,
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    val activeTab = tabsSnapshot.activeTab
                    val activeSession = remember(activeTab?.id, tabsSnapshot.sessionVersion) {
                        browserTabManager.getSession(activeTab?.id)
                    }
                    LaunchedEffect(activeTab?.id, tabsSnapshot.sessionVersion) {
                        val current = activeTab?.id?.let(browserTabManager::getSession)
                        if (activeTab != null && (current == null || !current.isOpen)) {
                            browserTabManager.ensureSessionOpened(activeTab.id)
                        }
                    }
                    SmartBrowserScreen(
                        tabsSnapshot = tabsSnapshot,
                        activeSession = activeSession,
                        bookmarks = uiState.bookmarks,
                        history = uiState.history,
                        adShieldEnabled = uiState.preferences.adShieldEnabled,
                        adBlockExceptions = uiState.preferences.adBlockExceptions,
                        privacyMode = uiState.preferences.privacyMode,
                        isDarkTheme = uiState.preferences.darkTheme,
                        onSubmitAddress = { raw ->
                            val url = viewModel.resolveBrowserInput(raw)
                            val id = activeTab?.id
                            if (id != null) browserTabManager.navigateTab(id, url)
                            else browserTabManager.openNewTab(url, uiState.preferences.privacyMode)
                        },
                        onBack = { activeTab?.id?.let(browserTabManager::goBack) },
                        onForward = { activeTab?.id?.let(browserTabManager::goForward) },
                        onReloadOrStop = {
                            activeTab?.let { tab ->
                                if (tab.isLoading) browserTabManager.stop(tab.id)
                                else browserTabManager.reload(tab.id)
                            }
                        },
                        onNewTab = { isPriv ->
                            val home = if (isPriv) "https://duckduckgo.com" else "https://www.google.com"
                            browserTabManager.openNewTab(home, isPriv)
                        },
                        onSwitchTab = browserTabManager::switchTab,
                        onCloseTab = { tabId ->
                            val closingTab = tabsSnapshot.tabs.firstOrNull { it.id == tabId }
                            val remainingTabs = tabsSnapshot.tabs.filterNot { it.id == tabId }
                            browserTabManager.closeTab(tabId)
                            if (closingTab?.isPrivate == true && remainingTabs.none { it.isPrivate } && uiState.preferences.privacyMode) {
                                viewModel.setPrivacyMode(false)
                            }
                        },
                        onRestoreClosedTab = browserTabManager::restoreClosedTab,
                        onCloseAllPrivate = {
                            browserTabManager.closeAllPrivateTabs()
                            if (uiState.preferences.privacyMode) {
                                viewModel.setPrivacyMode(false)
                            }
                        },
                        onToggleDesktop = { activeTab?.id?.let(browserTabManager::toggleDesktopMode) },
                        onToggleAdShield = { viewModel.setAdShieldEnabled(!uiState.preferences.adShieldEnabled) },
                        onTogglePrivacyMode = {
                            val next = !uiState.preferences.privacyMode
                            viewModel.setPrivacyMode(next)
                            val targetTab = tabsSnapshot.tabs.firstOrNull { it.isPrivate == next }
                            if (targetTab != null) {
                                browserTabManager.switchTab(targetTab.id)
                            } else {
                                val home = if (next) "https://duckduckgo.com" else "https://www.google.com"
                                browserTabManager.openNewTab(home, next)
                            }
                        },
                        onToggleTheme = viewModel::toggleDarkTheme,
                        onToggleSiteException = { host ->
                            val matching = uiState.preferences.adBlockExceptions.filter { host == it || host.endsWith(".$it") }
                            if (matching.isNotEmpty()) {
                                matching.forEach(viewModel::removeAdBlockException)
                            } else {
                                viewModel.addAdBlockException(host)
                            }
                        },
                        onRefreshFilters = browserTabManager::refreshAdBlockFilters,
                        onCancelRefreshFilters = browserTabManager::cancelFilterUpdate,
                        onToggleShieldLogging = browserTabManager::setShieldLoggingEnabled,
                        onClearShieldLogs = browserTabManager::clearShieldLogs,
                        onClearCookies = browserTabManager::clearCookies,
                        onClearCaches = browserTabManager::clearCaches,
                        onClearAllSiteData = browserTabManager::clearAllSiteData,
                        dohConfig = uiState.preferences.dohConfig,
                        dohTesting = uiState.dohTesting,
                        dohTestOutcome = uiState.dohTestOutcome,
                        onRunDohTest = viewModel::runDohTest,
                        onOpenNewTabWithUrl = { url, isPriv ->
                            browserTabManager.openNewTab(url, isPriv)
                        },
                        onOpenMiniPlayer = browserTabManager::openMiniPlayerFromActiveTab,
                        onToggleMiniPlayerPlayPause = browserTabManager::toggleMiniPlayerPlayPause,
                        onPrevMiniPlayer = browserTabManager::prevMiniPlayerTrack,
                        onNextMiniPlayer = browserTabManager::nextMiniPlayerTrack,
                        onDismissMiniPlayer = browserTabManager::dismissMiniPlayer,
                        onDismissContextMenu = browserTabManager::dismissContextMenu,
                        onOpenSettings = {
                            navController.navigate(WorkBenchDestination.Settings.route) { launchSingleTop = true }
                        },
                        onToggleBookmark = viewModel::toggleBookmark,
                        onQueueMediaDownload = { url, title ->
                            browserTabManager.queueDownloadFromBrowser(url, title, source = "sniffer")
                        },
                        onOpenUrlFromSheet = { url ->
                            activeTab?.id?.let { browserTabManager.navigateTab(it, url) }
                                ?: browserTabManager.openNewTab(url, uiState.preferences.privacyMode)
                        },
                        onEnterPip = onEnterPip,
                        isInPipMode = isInPipMode,
                        onExitFullScreen = browserTabManager::exitFullScreen,
                        onResumeBrowser = browserTabManager::onBrowserResumed,
                        onCloseToHome = { navController.popBackStack() },
                        onClearNotice = browserTabManager::clearNotice,
                    )
                }
                composable(WorkBenchDestination.Plugins.route) {
                    PluginManagerScreen(
                        repository = pluginManagerRepository,
                        customManifestUrl = uiState.preferences.pluginManifestUrl,
                        disabledModules = uiState.preferences.disabledModules,
                        onSaveManifestUrl = viewModel::setPluginManifestUrl,
                        onSetModuleEnabled = viewModel::setModuleEnabled,
                        onOpenVideoGrab = { openTool(ToolId.VIDEO_GRAB) },
                        onOpenHealthPlugin = { openTool(ToolId.HEALTH_API) },
                        onOpenMediaPlugin = { openTool(ToolId.COMPRESSOR) },
                        onOpenNetVncPlugin = { openTool(ToolId.NET_VNC) },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.ImageConverter.route) {
                    ImageConverterScreen(
                        mediaTaskDao = mediaTaskDao,
                        appLogger = appLogger,
                        autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.Downloads.route) {
                    DownloadManagerScreen(
                        downloads = uiState.downloads,
                        wifiOnly = uiState.preferences.wifiOnlyDownloads,
                        maxConcurrentDownloads = uiState.preferences.maxConcurrentDownloads,
                        onToggleWifiOnly = viewModel::setWifiOnlyDownloads,
                        onEnqueueUrl = { url, name ->
                            downloadManagerController.enqueueHttpDownload(
                                url = url,
                                filenameHint = name,
                                source = "direct",
                                wifiOnly = uiState.preferences.wifiOnlyDownloads,
                                threadCount = uiState.preferences.maxConcurrentDownloads,
                            )
                        },
                        onInspectMagnet = { magnet ->
                            downloadManagerController.registerMagnetInspection(magnet)
                        },
                        onInspectTorrentFile = { bytes, name ->
                            downloadManagerController.registerTorrentFileInspection(bytes, name)
                        },
                        onPause = downloadManagerController::pauseDownload,
                        onResume = { item ->
                            downloadManagerController.resumeDownload(
                                item = item,
                                wifiOnly = uiState.preferences.wifiOnlyDownloads,
                                threadCount = uiState.preferences.maxConcurrentDownloads,
                            )
                        },
                        onCancel = downloadManagerController::cancelDownload,
                        onDelete = downloadManagerController::deleteDownload,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.Settings.route) {
                    SettingsScreen(
                        preferences = uiState.preferences,
                        filterRuleCount = tabsSnapshot.filterRuleCount,
                        updatingFilters = tabsSnapshot.updatingFilters,
                        dohTesting = uiState.dohTesting,
                        dohTestOutcome = uiState.dohTestOutcome,
                        dohRestartRequired = uiState.dohRestartRequired,
                        onBack = { navController.popBackStack() },
                        onToggleDarkTheme = viewModel::toggleDarkTheme,
                        onToggleAdShield = viewModel::setAdShieldEnabled,
                        onToggleFilterList = viewModel::setFilterListEnabled,
                        onRefreshFilters = browserTabManager::refreshAdBlockFilters,
                        onAddException = viewModel::addAdBlockException,
                        onRemoveException = viewModel::removeAdBlockException,
                        onTogglePrivacyMode = viewModel::setPrivacyMode,
                        onSelectSearchEngine = viewModel::setSearchEngine,
                        onUpdateDohConfig = viewModel::updateDohConfig,
                        onRunDohTest = viewModel::runDohTest,
                        onClearCookies = browserTabManager::clearCookies,
                        onClearCaches = browserTabManager::clearCaches,
                        onClearAllSiteData = browserTabManager::clearAllSiteData,
                        onClearHistory = viewModel::clearHistory,
                        onSetWifiOnly = viewModel::setWifiOnlyDownloads,
                        onSetMaxConcurrent = viewModel::setMaxConcurrentDownloads,
                        onSaveOutputDirs = viewModel::setOutputDirs,
                        onSetAutoRegisterGallery = viewModel::setAutoRegisterGallery,
                        onOpenPluginManager = openPluginManager,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactNavTabItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .height(58.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
