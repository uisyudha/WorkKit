package com.workkit.workbench.plugin.netvnc

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

private sealed interface QueuedVncInput {
    data class Pointer(val x: Int, val y: Int, val buttonMask: Int) : QueuedVncInput
    data class Key(val keysym: Int, val pressed: Boolean) : QueuedVncInput
    data object ReleaseAll : QueuedVncInput
}

class NetVncPluginActivity : ComponentActivity() {

    private var darkThemeState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                R.anim.plugin_slide_in_right,
                R.anim.plugin_slide_out_left,
            )
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.plugin_slide_in_left,
                R.anim.plugin_slide_out_right,
            )
        }
        enableEdgeToEdge()
        applyLaunchIntent(intent)

        val credentialsStore = VncCredentialsStore(this)
        val database = VncDatabase.getInstance(this)
        val repository = NetworkDeviceRepository(database.deviceDao(), credentialsStore, database.groupDao())
        val scanner = NetworkScannerEngine(this)

        setContent {
            NetworkVncManagerModule(
                repository = repository,
                credentialsStore = credentialsStore,
                scanner = scanner,
                darkTheme = darkThemeState,
                onToggleTheme = { darkThemeState = !darkThemeState },
                onExitToWorkBench = { finish() },
            )
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.plugin_slide_in_left, R.anim.plugin_slide_out_right)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLaunchIntent(intent)
    }

    private fun applyLaunchIntent(src: Intent?) {
        if (src == null) return
        if (src.hasExtra(EXTRA_DARK_THEME)) {
            darkThemeState = src.getBooleanExtra(EXTRA_DARK_THEME, false)
        }
    }

    companion object {
        const val EXTRA_DARK_THEME = "dark_theme"
    }
}

@Composable
fun NetworkVncManagerModule(
    repository: NetworkDeviceRepository,
    credentialsStore: VncCredentialsStore,
    scanner: NetworkScannerEngine,
    darkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onExitToWorkBench: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val devices by repository.observeDevices().collectAsStateWithLifecycle(initialValue = emptyList())
    val groups by repository.observeGroups().collectAsStateWithLifecycle(initialValue = emptyList())
    var scanSettings by remember { mutableStateOf(credentialsStore.loadScanSettings()) }
    var networkStatus by remember { mutableStateOf(scanner.inspectCurrentNetwork()) }
    var scanRangeInput by remember {
        mutableStateOf(networkStatus.suggestedRange.ifBlank { "192.168.1.1 - 192.168.1.254" })
    }
    var altPortsInput by remember { mutableStateOf(scanSettings.altVncPorts) }
    var scanProgress by remember { mutableStateOf(ScanProgressState()) }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    var currentTab by remember { mutableStateOf(VncDestination.DASHBOARD) }
    var selectedDeviceIdForDetails by remember { mutableStateOf<String?>(null) }
    var selectedDeviceIdForVnc by remember { mutableStateOf<String?>(null) }
    var isRemoteSessionActive by remember { mutableStateOf(false) }
    var isRemoteImmersiveFullscreen by remember { mutableStateOf(false) }

    var showDeviceDialog by remember { mutableStateOf(false) }
    var editingDevice by remember { mutableStateOf<NetworkDevice?>(null) }

    var pinging by remember { mutableStateOf(false) }
    var pingResult by remember { mutableStateOf<PingResult?>(null) }

    val vncClient = remember { RfbVncClient() }
    val vncState by vncClient.state.collectAsStateWithLifecycle()
    var vncLoopJob by remember { mutableStateOf<Job?>(null) }
    var remoteFramebuffer by remember { mutableStateOf<Bitmap?>(null) }
    var frameVersion by remember { mutableLongStateOf(0L) }

    // Unbounded FIFO channel ensures strict ordering for click/double-click/drag/modifier RFB packets.
    val inputQueue = remember { Channel<QueuedVncInput>(capacity = Channel.UNLIMITED) }
    LaunchedEffect(vncClient) {
        for (event in inputQueue) {
            when (event) {
                is QueuedVncInput.Pointer -> vncClient.sendPointerEvent(event.x, event.y, event.buttonMask)
                is QueuedVncInput.Key -> vncClient.sendKeyEvent(event.keysym, event.pressed)
                QueuedVncInput.ReleaseAll -> vncClient.releaseAllInputs()
            }
        }
    }

    val view = LocalView.current
    LaunchedEffect(isRemoteSessionActive, isRemoteImmersiveFullscreen) {
        val window = (view.context as? ComponentActivity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (isRemoteSessionActive && isRemoteImmersiveFullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val selectedDeviceForDetails = remember(devices, selectedDeviceIdForDetails) {
        devices.firstOrNull { it.id == selectedDeviceIdForDetails }
    }
    val selectedDeviceForVnc = remember(devices, selectedDeviceIdForVnc) {
        devices.firstOrNull { it.id == selectedDeviceIdForVnc }
    }

    DisposableEffect(Unit) {
        onDispose {
            val window = (view.context as? ComponentActivity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
            scanJob?.cancel()
            vncLoopJob?.cancel()
            inputQueue.close()
            vncClient.close()
        }
    }

    // Back hierarchy: Immersive Fullscreen -> Remote Session -> VNC Connection -> Device Details -> Dashboard -> Exit
    BackHandler {
        when {
            isRemoteSessionActive && isRemoteImmersiveFullscreen -> {
                isRemoteImmersiveFullscreen = false
            }
            isRemoteSessionActive -> {
                inputQueue.trySend(QueuedVncInput.ReleaseAll)
                isRemoteSessionActive = false
            }
            selectedDeviceForVnc != null -> {
                inputQueue.trySend(QueuedVncInput.ReleaseAll)
                vncLoopJob?.cancel()
                vncClient.disconnect()
                selectedDeviceIdForVnc = null
            }
            selectedDeviceForDetails != null -> {
                pingResult = null
                selectedDeviceIdForDetails = null
            }
            currentTab != VncDestination.DASHBOARD -> currentTab = VncDestination.DASHBOARD
            else -> onExitToWorkBench()
        }
    }

    val startLanScan: () -> Unit = {
        val parsed = IpRangeParser.parse(scanRangeInput)
        parsed.onFailure { err ->
            scanProgress = ScanProgressState(statusMessage = err.message ?: "Format IP tidak valid.")
        }.onSuccess { hosts ->
            scanJob?.cancel()
            networkStatus = scanner.inspectCurrentNetwork()
            val ports = IpRangeParser.parsePortList(altPortsInput)
            scanProgress = ScanProgressState(
                isScanning = true,
                totalHosts = hosts.size,
                scannedHosts = 0,
                foundCount = 0,
                currentRange = scanRangeInput,
                statusMessage = "Memindai ${hosts.size} alamat IP...",
                macRestrictedWarning = networkStatus.macAccessRestricted,
            )
            scanJob = scope.launch {
                repository.markAllOffline()
                scanner.scanRange(
                    hosts = hosts,
                    vncPorts = ports,
                    timeoutMs = scanSettings.timeoutMs,
                    concurrency = scanSettings.concurrency,
                    vncOnly = scanSettings.vncOnlyScan,
                    onProgress = { scanned, total, found ->
                        scanProgress = scanProgress.copy(
                            isScanning = scanned < total,
                            scannedHosts = scanned,
                            totalHosts = total,
                            foundCount = found,
                            statusMessage = if (scanned >= total) {
                                if (scanSettings.vncOnlyScan) {
                                    "Pemindaian selesai: $found server VNC (RFB) aktif."
                                } else {
                                    "Pemindaian selesai: $found perangkat aktif."
                                }
                            } else {
                                "Memindai jaringan..."
                            },
                        )
                    },
                    onHostFound = { host ->
                        repository.recordDiscoveredDevice(
                            ip = host.ip,
                            macAddress = host.macAddress,
                            hostname = host.hostname,
                            manufacturer = host.manufacturer,
                            vncPort = host.vncPort,
                            vncBanner = host.vncBanner,
                        )
                    },
                )
                scanProgress = scanProgress.copy(isScanning = false)
            }
        }
    }

    val topBarTitle = when (currentTab) {
        VncDestination.DASHBOARD -> "VNC Manager"
        VncDestination.SCAN -> "Pindai Jaringan"
        VncDestination.DEVICES -> "Perangkat Tersimpan"
        VncDestination.SETTINGS -> "Pengaturan"
    }

    NetworkVncTheme(
        darkTheme = darkTheme,
        useDynamicColor = scanSettings.useDynamicColor,
    ) {
        when {
            isRemoteSessionActive && selectedDeviceForVnc != null -> {
                RemoteDesktopScreen(
                    device = selectedDeviceForVnc,
                    framebuffer = remoteFramebuffer,
                    frameVersion = frameVersion,
                    sessionState = vncState,
                    isDarkTheme = darkTheme,
                    isFullscreen = isRemoteImmersiveFullscreen,
                    onToggleTheme = onToggleTheme,
                    onToggleFullscreen = {
                        isRemoteImmersiveFullscreen = !isRemoteImmersiveFullscreen
                    },
                    onBack = {
                        inputQueue.trySend(QueuedVncInput.ReleaseAll)
                        isRemoteImmersiveFullscreen = false
                        isRemoteSessionActive = false
                    },
                    onPointerEvent = { x, y, mask ->
                        inputQueue.trySend(QueuedVncInput.Pointer(x, y, mask))
                    },
                    onKeyEvent = { sym, pressed ->
                        inputQueue.trySend(QueuedVncInput.Key(sym, pressed))
                    },
                    onReleaseAllInputs = {
                        inputQueue.trySend(QueuedVncInput.ReleaseAll)
                    },
                )
            }
            selectedDeviceForVnc != null -> {
                val savedCreds = remember(selectedDeviceForVnc.passwordRef) {
                    credentialsStore.getCredentials(selectedDeviceForVnc.passwordRef)
                }
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    VncConnectionScreen(
                        device = selectedDeviceForVnc,
                        savedCredentials = savedCreds,
                        sessionState = vncState,
                        onBack = {
                            inputQueue.trySend(QueuedVncInput.ReleaseAll)
                            vncLoopJob?.cancel()
                            vncClient.disconnect()
                            selectedDeviceIdForVnc = null
                        },
                        onConnect = { host, port, password, username, timeoutSec, saveCreds ->
                            scope.launch {
                                if (saveCreds) {
                                    repository.saveVncCredentialsForDevice(selectedDeviceForVnc.id, password, username)
                                }
                                vncLoopJob?.cancel()
                                val res = vncClient.connect(
                                    VncConnectionConfig(
                                        host = host,
                                        port = port,
                                        password = password,
                                        username = username,
                                        timeoutMs = timeoutSec * 1000,
                                    )
                                )
                                res.onSuccess {
                                    remoteFramebuffer = vncClient.framebuffer
                                    frameVersion = 0L
                                    isRemoteImmersiveFullscreen = false
                                    isRemoteSessionActive = true
                                    vncLoopJob = scope.launch {
                                        vncClient.runFramebufferLoop { bmp, fc ->
                                            remoteFramebuffer = bmp
                                            frameVersion = fc
                                        }
                                    }
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Gagal terhubung ke VNC", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                    )
                }
            }
            selectedDeviceForDetails != null -> {
                val ipHistory by repository.observeIpHistory(selectedDeviceForDetails.id)
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                LaunchedEffect(selectedDeviceForDetails.id) {
                    pingResult = null
                    if (selectedDeviceForDetails.dhcpIpChanged) {
                        repository.clearDhcpBadge(selectedDeviceForDetails.id)
                    }
                }
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    DeviceDetailsScreen(
                        device = selectedDeviceForDetails,
                        groups = groups,
                        ipHistory = ipHistory,
                        pinging = pinging,
                        pingResult = pingResult,
                        onBack = {
                            pingResult = null
                            selectedDeviceIdForDetails = null
                        },
                        onConnectVnc = { selectedDeviceIdForVnc = selectedDeviceForDetails.id },
                        onEditDevice = {
                            editingDevice = selectedDeviceForDetails
                            showDeviceDialog = true
                        },
                        onDeleteDevice = {
                            scope.launch {
                                repository.deleteDevice(selectedDeviceForDetails.id)
                                selectedDeviceIdForDetails = null
                                Toast.makeText(context, "Perangkat dihapus", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onToggleFavorite = {
                            scope.launch { repository.toggleFavorite(selectedDeviceForDetails.id) }
                        },
                        onAssignGroup = { grp ->
                            scope.launch {
                                repository.assignDeviceToGroupId(selectedDeviceForDetails.id, grp?.id)
                                val msg = if (grp == null) {
                                    "Dipindahkan ke ${DeviceGroupingHelper.UNGROUPED_LABEL}"
                                } else {
                                    "Masuk grup \"${grp.name}\""
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onPingTest = {
                            scope.launch {
                                pinging = true
                                val res = scanner.pingAndProbeVnc(
                                    ip = selectedDeviceForDetails.currentIp,
                                    vncPort = selectedDeviceForDetails.vncPort,
                                )
                                pingResult = res
                                repository.updatePingStatus(
                                    deviceId = selectedDeviceForDetails.id,
                                    online = res.reachable,
                                    vncOpen = res.vncOpen,
                                    banner = res.vncBanner,
                                )
                                pinging = false
                            }
                        },
                    )
                }
            }
            else -> {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        WorkBenchModuleTopBar(
                            title = topBarTitle,
                            onBackToWorkBench = onExitToWorkBench,
                            modifier = Modifier.statusBarsPadding(),
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 2.dp,
                            modifier = Modifier.navigationBarsPadding(),
                        ) {
                            VncDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = dest == currentTab,
                                    onClick = { currentTab = dest },
                                    icon = { androidx.compose.material3.Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        when (currentTab) {
                            VncDestination.DASHBOARD -> DashboardScreen(
                                devices = devices,
                                networkStatus = networkStatus,
                                onRefreshNetwork = {
                                    networkStatus = scanner.inspectCurrentNetwork()
                                    if (networkStatus.suggestedRange.isNotBlank()) {
                                        scanRangeInput = networkStatus.suggestedRange
                                    }
                                },
                                onQuickScan = {
                                    currentTab = VncDestination.SCAN
                                    if (!scanProgress.isScanning) startLanScan()
                                },
                                onDeviceClick = { selectedDeviceIdForDetails = it.id },
                                onConnectVnc = { selectedDeviceIdForVnc = it.id },
                                onToggleFavorite = { dev -> scope.launch { repository.toggleFavorite(dev.id) } },
                                onQuickSave = { dev ->
                                    scope.launch {
                                        repository.promoteToSaved(dev.id)
                                        Toast.makeText(context, "${dev.deviceName} disimpan", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            VncDestination.SCAN -> NetworkScannerScreen(
                                networkStatus = networkStatus,
                                scanRangeInput = scanRangeInput,
                                altPortsInput = altPortsInput,
                                vncOnlyScan = scanSettings.vncOnlyScan,
                                scanProgress = scanProgress,
                                discoveredDevices = devices.filter { it.isOnline },
                                onRangeChange = { scanRangeInput = it },
                                onAltPortsChange = { altPortsInput = it },
                                onVncOnlyScanChange = { enabled ->
                                    val updated = scanSettings.copy(vncOnlyScan = enabled)
                                    scanSettings = updated
                                    credentialsStore.saveScanSettings(updated)
                                },
                                onUseAutoSubnet = {
                                    networkStatus = scanner.inspectCurrentNetwork()
                                    if (networkStatus.suggestedRange.isNotBlank()) {
                                        scanRangeInput = networkStatus.suggestedRange
                                    }
                                },
                                onStartScan = startLanScan,
                                onStopScan = {
                                    scanJob?.cancel()
                                    scanProgress = scanProgress.copy(
                                        isScanning = false,
                                        statusMessage = "Pemindaian dihentikan pengguna.",
                                    )
                                },
                                onViewDetails = { selectedDeviceIdForDetails = it.id },
                                onConnectVnc = { selectedDeviceIdForVnc = it.id },
                                onQuickSave = { dev ->
                                    scope.launch {
                                        repository.promoteToSaved(dev.id)
                                        Toast.makeText(context, "${dev.deviceName} disimpan", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onToggleFavorite = { dev -> scope.launch { repository.toggleFavorite(dev.id) } },
                            )
                            VncDestination.DEVICES -> SavedDevicesScreen(
                                devices = devices.filter { it.isSaved },
                                groups = groups,
                                onAddManual = {
                                    editingDevice = null
                                    showDeviceDialog = true
                                },
                                onDeviceClick = { selectedDeviceIdForDetails = it.id },
                                onConnectVnc = { selectedDeviceIdForVnc = it.id },
                                onToggleFavorite = { dev -> scope.launch { repository.toggleFavorite(dev.id) } },
                                onFindDevice = { currentTab = VncDestination.SCAN },
                                onAssignDeviceGroup = { dev, grp ->
                                    scope.launch {
                                        repository.assignDeviceToGroupId(dev.id, grp?.id)
                                        val msg = if (grp == null) {
                                            "${dev.deviceName} dipindahkan ke ${DeviceGroupingHelper.UNGROUPED_LABEL}"
                                        } else {
                                            "${dev.deviceName} masuk grup \"${grp.name}\""
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onCreateAndAssignGroup = { dev, groupName ->
                                    scope.launch {
                                        repository.setDeviceGroup(dev.id, groupName)
                                        Toast.makeText(context, "${dev.deviceName} masuk grup \"$groupName\"", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onSaveGroup = { id, name, subnetHint, colorHex ->
                                    scope.launch {
                                        repository.createOrUpdateGroup(id, name, subnetHint, colorHex)
                                        Toast.makeText(
                                            context,
                                            if (id == null) "Grup \"$name\" dibuat" else "Grup \"$name\" diperbarui",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                onDeleteGroup = { grp ->
                                    scope.launch {
                                        repository.deleteGroupById(grp.id)
                                        Toast.makeText(context, "Grup \"${grp.name}\" dihapus", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            VncDestination.SETTINGS -> VncSettingsScreen(
                                darkTheme = darkTheme,
                                settings = scanSettings,
                                onToggleTheme = onToggleTheme,
                                onUpdateSettings = { updated ->
                                    scanSettings = updated
                                    altPortsInput = updated.altVncPorts
                                    credentialsStore.saveScanSettings(updated)
                                },
                                onClearScanCache = {
                                    scope.launch {
                                        repository.clearUnsavedCache()
                                        Toast.makeText(context, "Cache hasil scan dibersihkan", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (showDeviceDialog) {
            val savedGroups = remember(groups, devices) {
                (groups.map { it.name } + DeviceGroupingHelper.extractGroupNames(devices.filter { it.isSaved }))
                    .distinctBy { it.lowercase() }
            }
            AddEditDeviceDialog(
                initial = editingDevice,
                existingGroups = savedGroups,
                onDismiss = {
                    showDeviceDialog = false
                    editingDevice = null
                },
                onConfirm = { name, ip, mac, port, type, manufacturer, hostname, isFav, pwd, groupName ->
                    scope.launch {
                        repository.saveOrUpdateManual(
                            id = editingDevice?.id,
                            name = name,
                            ip = ip,
                            macRaw = mac,
                            vncPort = port,
                            deviceType = type,
                            manufacturer = manufacturer,
                            hostname = hostname,
                            isFavorite = isFav,
                            password = pwd,
                            groupName = groupName,
                        )
                        showDeviceDialog = false
                        editingDevice = null
                        Toast.makeText(context, "Perangkat disimpan", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}
