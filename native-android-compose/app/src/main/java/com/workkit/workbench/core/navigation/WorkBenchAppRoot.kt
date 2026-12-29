package com.workkit.workbench.core.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.workkit.workbench.core.designsystem.theme.WorkBenchTheme
import com.workkit.workbench.domain.model.HomeTab
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.feature.browser.GeckoRuntimeHolder
import com.workkit.workbench.feature.browser.SmartBrowserScreen
import com.workkit.workbench.feature.browserhome.BrowserHomeScreen
import com.workkit.workbench.feature.logs.LogsScreen
import com.workkit.workbench.feature.main.MainViewModel
import com.workkit.workbench.feature.queue.QueueScreen
import com.workkit.workbench.feature.settings.SettingsDialog
import com.workkit.workbench.feature.tools.ModulePendingScreen
import com.workkit.workbench.feature.tools.ToolsHubScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkBenchAppRoot(
    geckoRuntimeHolder: GeckoRuntimeHolder,
    onExitApp: () -> Unit,
    viewModel: MainViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: WorkBenchDestination.BrowserHome.route
    val context = LocalContext.current

    var activeBrowserUrl by remember { mutableStateOf("https://www.google.com") }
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
        val target = when (toolId) {
            ToolId.SMART_BROWSER -> WorkBenchDestination.SmartBrowser.route
            ToolId.VIDEO_GRAB -> WorkBenchDestination.VideoGrab.route
            ToolId.COMPRESSOR -> WorkBenchDestination.Compressor.route
            ToolId.EDITOR -> WorkBenchDestination.Editor.route
            ToolId.IMAGE_CONVERTER -> WorkBenchDestination.ImageConverter.route
            ToolId.HEALTH_API -> WorkBenchDestination.HealthApi.route
            ToolId.DOWNLOAD_MANAGER -> WorkBenchDestination.Downloads.route
        }
        navController.navigate(target) {
            launchSingleTop = true
        }
    }

    WorkBenchTheme(darkTheme = uiState.preferences.darkTheme) {
        Scaffold(
            topBar = {
                if (isPrimaryTab) {
                    TopAppBar(
                        title = { Text("WorkBench") },
                        actions = {
                            IconButton(onClick = { viewModel.toggleDarkTheme() }) {
                                Icon(
                                    imageVector = if (uiState.preferences.darkTheme) {
                                        Icons.Outlined.LightMode
                                    } else {
                                        Icons.Outlined.DarkMode
                                    },
                                    contentDescription = "Ubah tema",
                                )
                            }
                            IconButton(onClick = { viewModel.setSettingsOpen(true) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = "Pengaturan",
                                )
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (!isFullScreenBrowser && isPrimaryTab) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == WorkBenchDestination.BrowserHome.route,
                            onClick = {
                                navController.navigate(WorkBenchDestination.BrowserHome.route) {
                                    popUpTo(WorkBenchDestination.BrowserHome.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Outlined.Public, contentDescription = null) },
                            label = { Text(HomeTab.BROWSER.label) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == WorkBenchDestination.Tools.route,
                            onClick = {
                                navController.navigate(WorkBenchDestination.Tools.route) {
                                    popUpTo(WorkBenchDestination.BrowserHome.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Outlined.GridView, contentDescription = null) },
                            label = { Text(HomeTab.TOOLS.label) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == WorkBenchDestination.Queue.route,
                            onClick = {
                                navController.navigate(WorkBenchDestination.Queue.route) {
                                    popUpTo(WorkBenchDestination.BrowserHome.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Outlined.FormatListBulleted, contentDescription = null) },
                            label = { Text(HomeTab.QUEUE.label) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == WorkBenchDestination.Logs.route,
                            onClick = {
                                navController.navigate(WorkBenchDestination.Logs.route) {
                                    popUpTo(WorkBenchDestination.BrowserHome.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(Icons.Outlined.ReceiptLong, contentDescription = null) },
                            label = { Text(HomeTab.LOGS.label) },
                        )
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
                    BrowserHomeScreen(
                        uiState = uiState,
                        onSubmitUrl = { input ->
                            activeBrowserUrl = viewModel.recordBrowserNavigation(input)
                            navController.navigate(WorkBenchDestination.SmartBrowser.route) {
                                launchSingleTop = true
                            }
                        },
                        onOpenTool = openTool,
                        onSeeAllTools = {
                            navController.navigate(WorkBenchDestination.Tools.route) {
                                launchSingleTop = true
                            }
                        },
                        onOpenQueue = {
                            navController.navigate(WorkBenchDestination.Queue.route) {
                                launchSingleTop = true
                            }
                        },
                        onOpenLogs = {
                            navController.navigate(WorkBenchDestination.Logs.route) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(WorkBenchDestination.Tools.route) {
                    ToolsHubScreen(uiState = uiState, onOpenTool = openTool)
                }
                composable(WorkBenchDestination.Queue.route) {
                    QueueScreen(
                        uiState = uiState,
                        onCancelDownload = viewModel::cancelDownload,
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
                    SmartBrowserScreen(
                        runtime = geckoRuntimeHolder.getOrCreateRuntime(),
                        initialUrl = activeBrowserUrl,
                        isPrivate = uiState.preferences.privacyMode,
                        onNavigateSubmit = { raw -> viewModel.recordBrowserNavigation(raw) },
                        onCloseToHome = { navController.popBackStack() },
                    )
                }
                composable(WorkBenchDestination.VideoGrab.route) {
                    ModulePendingScreen(ToolId.VIDEO_GRAB, onBack = { navController.popBackStack() })
                }
                composable(WorkBenchDestination.Compressor.route) {
                    ModulePendingScreen(ToolId.COMPRESSOR, onBack = { navController.popBackStack() })
                }
                composable(WorkBenchDestination.Editor.route) {
                    ModulePendingScreen(ToolId.EDITOR, onBack = { navController.popBackStack() })
                }
                composable(WorkBenchDestination.ImageConverter.route) {
                    ModulePendingScreen(ToolId.IMAGE_CONVERTER, onBack = { navController.popBackStack() })
                }
                composable(WorkBenchDestination.HealthApi.route) {
                    ModulePendingScreen(ToolId.HEALTH_API, onBack = { navController.popBackStack() })
                }
                composable(WorkBenchDestination.Downloads.route) {
                    ModulePendingScreen(ToolId.DOWNLOAD_MANAGER, onBack = { navController.popBackStack() })
                }
            }
        }

        if (uiState.settingsOpen) {
            SettingsDialog(
                preferences = uiState.preferences,
                onDismiss = { viewModel.setSettingsOpen(false) },
                onToggleDarkTheme = viewModel::toggleDarkTheme,
                onToggleAdShield = viewModel::setAdShieldEnabled,
                onTogglePrivacyMode = viewModel::setPrivacyMode,
                onSelectSearchEngine = viewModel::setSearchEngine,
                onUpdateDohConfig = viewModel::updateDohConfig,
                onToggleWifiOnly = viewModel::setWifiOnlyDownloads,
                onClearHistory = viewModel::clearHistory,
            )
        }
    }
}
