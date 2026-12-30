package com.workkit.workbench.core.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.datastore.HealthCredentialsStore
import com.workkit.workbench.core.designsystem.theme.WorkBenchTheme
import com.workkit.workbench.domain.model.HomeTab
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.browser.BrowserTabManager
import com.workkit.workbench.feature.browser.SmartBrowserScreen
import com.workkit.workbench.feature.browserhome.BrowserHomeScreen
import com.workkit.workbench.feature.compressor.VideoCompressorScreen
import com.workkit.workbench.feature.downloads.DownloadManagerController
import com.workkit.workbench.feature.downloads.DownloadManagerScreen
import com.workkit.workbench.feature.editor.VideoEditorScreen
import com.workkit.workbench.feature.health.HealthApiRepository
import com.workkit.workbench.feature.health.HealthApiScreen
import com.workkit.workbench.feature.imageconverter.ImageConverterScreen
import com.workkit.workbench.feature.logs.LogsScreen
import com.workkit.workbench.feature.main.MainViewModel
import com.workkit.workbench.feature.queue.QueueScreen
import com.workkit.workbench.feature.settings.SettingsScreen
import com.workkit.workbench.feature.tools.ToolsHubScreen
import com.workkit.workbench.feature.videograb.VideoGrabExtractorEngine
import com.workkit.workbench.feature.videograb.VideoGrabScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkBenchAppRoot(
    browserTabManager: BrowserTabManager,
    downloadManagerController: DownloadManagerController,
    healthCredentialsStore: HealthCredentialsStore,
    healthApiRepository: HealthApiRepository,
    videoGrabExtractorEngine: VideoGrabExtractorEngine,
    mediaTaskDao: MediaTaskDao,
    appLogger: AppLogger,
    onEnterPip: () -> Unit,
    onExitApp: () -> Unit,
    viewModel: MainViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tabsSnapshot by browserTabManager.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: WorkBenchDestination.BrowserHome.route
    val context = LocalContext.current

    var lastBackPressMs by remember { mutableLongStateOf(0L) }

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

    val openTool: (ToolId) -> Unit = { toolId ->
        if (toolId == ToolId.SMART_BROWSER) {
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
        } else {
            val target = when (toolId) {
                ToolId.VIDEO_GRAB -> WorkBenchDestination.VideoGrab.route
                ToolId.COMPRESSOR -> WorkBenchDestination.Compressor.route
                ToolId.EDITOR -> WorkBenchDestination.Editor.route
                ToolId.IMAGE_CONVERTER -> WorkBenchDestination.ImageConverter.route
                ToolId.HEALTH_API -> WorkBenchDestination.HealthApi.route
                ToolId.DOWNLOAD_MANAGER -> WorkBenchDestination.Downloads.route
                ToolId.SMART_BROWSER -> WorkBenchDestination.SmartBrowser.route
            }
            navController.navigate(target) { launchSingleTop = true }
        }
    }

    WorkBenchTheme(darkTheme = uiState.preferences.darkTheme) {
        Scaffold(
            topBar = {
                if (isPrimaryTab) {
                    Column {
                        TopAppBar(
                            title = {
                                Text(
                                    text = "WorkBench",
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            actions = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(end = 12.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        IconButton(onClick = { viewModel.toggleDarkTheme() }) {
                                            Icon(
                                                imageVector = if (uiState.preferences.darkTheme) {
                                                    Icons.Outlined.LightMode
                                                } else {
                                                    Icons.Outlined.DarkMode
                                                },
                                                contentDescription = "Ubah tema",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(36.dp),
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
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            },
                        )
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            },
            bottomBar = {
                if (!isFullScreenBrowser && isPrimaryTab) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp,
                        ) {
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
                            NavigationBarItem(
                                selected = currentRoute == WorkBenchDestination.BrowserHome.route,
                                onClick = { navigatePrimaryTab(WorkBenchDestination.BrowserHome.route) },
                                icon = { Icon(Icons.Outlined.Public, contentDescription = null) },
                                label = { Text(HomeTab.BROWSER.label) },
                            )
                            NavigationBarItem(
                                selected = currentRoute == WorkBenchDestination.Tools.route,
                                onClick = { navigatePrimaryTab(WorkBenchDestination.Tools.route) },
                                icon = { Icon(Icons.Outlined.GridView, contentDescription = null) },
                                label = { Text(HomeTab.TOOLS.label) },
                            )
                            NavigationBarItem(
                                selected = currentRoute == WorkBenchDestination.Queue.route,
                                onClick = { navigatePrimaryTab(WorkBenchDestination.Queue.route) },
                                icon = { Icon(Icons.Outlined.FormatListBulleted, contentDescription = null) },
                                label = { Text(HomeTab.QUEUE.label) },
                            )
                            NavigationBarItem(
                                selected = currentRoute == WorkBenchDestination.Logs.route,
                                onClick = { navigatePrimaryTab(WorkBenchDestination.Logs.route) },
                                icon = { Icon(Icons.Outlined.ReceiptLong, contentDescription = null) },
                                label = { Text(HomeTab.LOGS.label) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = WorkBenchDestination.BrowserHome.route,
                modifier = if (isFullScreenBrowser) Modifier else Modifier.padding(innerPadding),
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
                    ToolsHubScreen(uiState = uiState, onOpenTool = openTool)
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
                composable(WorkBenchDestination.SmartBrowser.route) {
                    val activeTab = tabsSnapshot.activeTab
                    val activeSession = browserTabManager.getSession(activeTab?.id)
                    LaunchedEffect(activeTab?.id) {
                        if (activeTab != null && browserTabManager.getSession(activeTab.id) == null) {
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
                        onCloseTab = browserTabManager::closeTab,
                        onRestoreClosedTab = browserTabManager::restoreClosedTab,
                        onCloseAllPrivate = browserTabManager::closeAllPrivateTabs,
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
                        onCloseToHome = { navController.popBackStack() },
                        onClearNotice = browserTabManager::clearNotice,
                    )
                }
                composable(WorkBenchDestination.VideoGrab.route) {
                    VideoGrabScreen(
                        extractorEngine = videoGrabExtractorEngine,
                        appLogger = appLogger,
                        videoOutputDir = uiState.preferences.videoOutputDir,
                        audioOutputDir = uiState.preferences.audioOutputDir,
                        autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                        onOpenDownloadManager = {
                            navController.navigate(WorkBenchDestination.Downloads.route) { launchSingleTop = true }
                        },
                        onOpenInBrowser = { url ->
                            browserTabManager.ensureTabForUrl(url, uiState.preferences.privacyMode)
                            navController.navigate(WorkBenchDestination.SmartBrowser.route) { launchSingleTop = true }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.Compressor.route) {
                    VideoCompressorScreen(
                        mediaTaskDao = mediaTaskDao,
                        appLogger = appLogger,
                        videoOutputDir = uiState.preferences.videoOutputDir,
                        autoRegisterGallery = uiState.preferences.autoRegisterGallery,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.Editor.route) {
                    VideoEditorScreen(
                        mediaTaskDao = mediaTaskDao,
                        appLogger = appLogger,
                        videoOutputDir = uiState.preferences.videoOutputDir,
                        autoRegisterGallery = uiState.preferences.autoRegisterGallery,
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
                composable(WorkBenchDestination.HealthApi.route) {
                    HealthApiScreen(
                        credentialsStore = healthCredentialsStore,
                        repository = healthApiRepository,
                        appLogger = appLogger,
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
                        credentialsStore = healthCredentialsStore,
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
                    )
                }
            }
        }
    }
}
