package com.workkit.workbench.feature.plugins

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VideoSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.CoreAppReleaseInfo
import com.workkit.workbench.domain.model.CoreUpdateStatus
import com.workkit.workbench.domain.model.PluginInstallStatus
import com.workkit.workbench.domain.model.PluginItemState
import com.workkit.workbench.domain.model.PluginManifestHelper
import com.workkit.workbench.domain.model.RemotePluginEntry
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.domain.model.WorkBenchPluginContract
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val CORE_DOWNLOAD_ID = "__workbench_core__"

@Composable
fun PluginManagerScreen(
    repository: PluginManagerRepository,
    customManifestUrl: String,
    disabledModules: Set<String>,
    onSaveManifestUrl: (String) -> Unit,
    onSetModuleEnabled: (ToolId, Boolean) -> Unit,
    onOpenVideoGrab: () -> Unit,
    onOpenHealthPlugin: () -> Unit,
    onOpenMediaPlugin: () -> Unit,
    onOpenNetVncPlugin: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = WorkBenchColors

    val activeManifestUrl = remember(customManifestUrl) { repository.resolveManifestUrl(customManifestUrl) }
    val installedCoreName = remember { repository.getInstalledCoreVersionName() }
    val installedCoreCode = remember { repository.getInstalledCoreVersionCode() }

    var coreRelease by remember { mutableStateOf<CoreAppReleaseInfo?>(null) }
    var remoteEntries by remember { mutableStateOf(PluginManifestHelper.defaultFallbackEntries()) }
    var pluginItems by remember { mutableStateOf(repository.buildItemStates(remoteEntries)) }
    var manifestUpdatedAt by remember { mutableStateOf("") }
    var loadingManifest by remember { mutableStateOf(false) }
    var manifestError by remember { mutableStateOf<String?>(null) }

    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadPct by remember { mutableIntStateOf(0) }
    var downloadNote by remember { mutableStateOf("") }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    var showSourceDialog by remember { mutableStateOf(false) }
    var sourceDraft by remember(customManifestUrl) { mutableStateOf(customManifestUrl) }
    var sourceError by remember { mutableStateOf<String?>(null) }

    var pendingCoreDownload by remember { mutableStateOf<CoreAppReleaseInfo?>(null) }
    var pendingPluginDownload by remember { mutableStateOf<RemotePluginEntry?>(null) }
    var showInstallPermissionDialog by remember { mutableStateOf(false) }

    val refreshInstalledStates: () -> Unit = {
        pluginItems = repository.buildItemStates(remoteEntries)
    }

    val loadManifest: (String) -> Unit = { targetUrl ->
        if (targetUrl.isBlank()) {
            manifestError = "Atur sumber repo GitHub (format owner/repo) untuk mengecek pembaruan."
            refreshInstalledStates()
        } else {
            scope.launch {
                loadingManifest = true
                manifestError = null
                val res = repository.fetchManifest(targetUrl)
                res.onSuccess { manifest ->
                    coreRelease = manifest.coreApp
                    if (manifest.plugins.isNotEmpty()) {
                        remoteEntries = manifest.plugins
                    }
                    manifestUpdatedAt = manifest.updatedAt
                    pluginItems = repository.buildItemStates(remoteEntries)
                }.onFailure { err ->
                    manifestError = err.message ?: "Gagal memeriksa katalog GitHub."
                    pluginItems = repository.buildItemStates(remoteEntries)
                }
                loadingManifest = false
            }
        }
    }

    val beginCoreUpdateDownload: (CoreAppReleaseInfo) -> Unit = { release ->
        if (downloadingId == null) {
            downloadPct = 0
            downloadNote = "Menghubungi GitHub Releases..."
            downloadingId = CORE_DOWNLOAD_ID
            downloadJob = scope.launch {
                val res = repository.downloadAndVerifyCoreUpdate(release) { pct, done, total ->
                    downloadPct = pct
                    downloadNote = if (total > 0L) {
                        "${PluginManifestHelper.formatBytes(done)} / ${PluginManifestHelper.formatBytes(total)}"
                    } else {
                        PluginManifestHelper.formatBytes(done)
                    }
                }
                downloadingId = null
                res.onSuccess { apkFile ->
                    repository.launchPluginInstaller(apkFile).onFailure { err ->
                        Toast.makeText(context, err.message ?: "Gagal membuka installer", Toast.LENGTH_LONG).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Gagal mengunduh update WorkBench", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val beginPluginDownload: (RemotePluginEntry) -> Unit = { entry ->
        if (downloadingId == null) {
            downloadPct = 0
            downloadNote = "Menghubungi GitHub Releases..."
            downloadingId = entry.id
            downloadJob = scope.launch {
                val res = repository.downloadAndVerifyPlugin(entry) { pct, done, total ->
                    downloadPct = pct
                    downloadNote = if (total > 0L) {
                        "${PluginManifestHelper.formatBytes(done)} / ${PluginManifestHelper.formatBytes(total)}"
                    } else {
                        PluginManifestHelper.formatBytes(done)
                    }
                }
                downloadingId = null
                res.onSuccess { apkFile ->
                    repository.launchPluginInstaller(apkFile).onFailure { err ->
                        Toast.makeText(context, err.message ?: "Gagal membuka installer", Toast.LENGTH_LONG).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Gagal mengunduh plugin", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val startCoreUpdateDownload: (CoreAppReleaseInfo) -> Unit = { release ->
        if (!repository.canInstallPackages()) {
            pendingCoreDownload = release
            pendingPluginDownload = null
            showInstallPermissionDialog = true
        } else {
            beginCoreUpdateDownload(release)
        }
    }

    val startPluginDownload: (RemotePluginEntry) -> Unit = { entry ->
        if (!repository.canInstallPackages()) {
            pendingPluginDownload = entry
            pendingCoreDownload = null
            showInstallPermissionDialog = true
        } else {
            beginPluginDownload(entry)
        }
    }

    LaunchedEffect(activeManifestUrl) {
        scope.launch {
            repository.cleanupInstalledOrStaleApks(activeDownloadId = downloadingId)
        }
        if (activeManifestUrl.isNotBlank()) {
            loadManifest(activeManifestUrl)
        } else {
            refreshInstalledStates()
        }
    }

    // Re-check PackageManager, clean installed APK installers, and auto-start pending download after granting permission
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshInstalledStates()
                scope.launch {
                    repository.cleanupInstalledOrStaleApks(activeDownloadId = downloadingId)
                }
                if (repository.canInstallPackages() && downloadingId == null) {
                    val coreTarget = pendingCoreDownload
                    val pluginTarget = pendingPluginDownload
                    if (coreTarget != null) {
                        pendingCoreDownload = null
                        pendingPluginDownload = null
                        showInstallPermissionDialog = false
                        beginCoreUpdateDownload(coreTarget)
                    } else if (pluginTarget != null) {
                        pendingPluginDownload = null
                        pendingCoreDownload = null
                        showInstallPermissionDialog = false
                        beginPluginDownload(pluginTarget)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            downloadJob?.cancel()
        }
    }

    Scaffold(
        topBar = {
            CompactTopAppBar(
                title = {
                    Text(
                        text = "Kelola Modul & Plugin",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !loadingManifest,
                        onClick = { loadManifest(activeManifestUrl) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (loadingManifest) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Periksa pembaruan",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. GitHub Releases Catalog Source
            item(key = "catalog_source") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SystemUpdateAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Katalog GitHub Releases",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = activeManifestUrl.ifBlank { "Belum diatur — ketuk ikon pensil untuk isi owner/repo" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (manifestUpdatedAt.isNotBlank()) {
                                Text(
                                    text = "Diperbarui: $manifestUpdatedAt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                sourceDraft = customManifestUrl
                                sourceError = null
                                showSourceDialog = true
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Ubah sumber katalog",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (!manifestError.isNullOrBlank()) {
                item(key = "manifest_error") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = manifestError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 2. WorkBench Core Self-Update Card
            item(key = "core_update") {
                CoreAppUpdateCard(
                    installedVersionName = installedCoreName,
                    installedVersionCode = installedCoreCode,
                    coreRelease = coreRelease,
                    isChecking = loadingManifest,
                    isDownloading = downloadingId == CORE_DOWNLOAD_ID,
                    downloadPct = downloadPct,
                    downloadNote = downloadNote,
                    anyDownloading = downloadingId != null,
                    onCheckUpdate = { loadManifest(activeManifestUrl) },
                    onDownloadUpdate = { rel -> startCoreUpdateDownload(rel) },
                    onCancelDownload = {
                        downloadJob?.cancel()
                        downloadingId = null
                    },
                )
            }

            // 3. External Companion Plugins (On-Demand from GitHub)
            item(key = "plugins_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Plugin On-Demand (GitHub)",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            pluginItems.forEachIndexed { idx, item ->
                                PluginEntryRow(
                                    item = item,
                                    isDownloading = downloadingId == item.entry.id,
                                    downloadPct = downloadPct,
                                    downloadNote = downloadNote,
                                    anyDownloading = downloadingId != null,
                                    onInstallOrUpdate = { startPluginDownload(item.entry) },
                                    onCancelDownload = {
                                        downloadJob?.cancel()
                                        downloadingId = null
                                    },
                                    onOpen = {
                                        when (item.entry.packageName) {
                                            WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME -> onOpenVideoGrab()
                                            WorkBenchPluginContract.HEALTH_API_PACKAGE_NAME -> onOpenHealthPlugin()
                                            WorkBenchPluginContract.MEDIA_PACKAGE_NAME -> onOpenMediaPlugin()
                                            WorkBenchPluginContract.NET_VNC_PACKAGE_NAME -> onOpenNetVncPlugin()
                                        }
                                    },
                                    onUninstall = {
                                        repository.openPluginUninstall(item.entry.packageName)
                                    },
                                )
                                if (idx < pluginItems.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Built-in Tool Toggles (Core modules kept lightweight inside :app)
            item(key = "builtin_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Modul Bawaan WorkBench",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Smart Browser selalu aktif sebagai modul inti. Nonaktifkan modul lain untuk merapikan menu Beranda dan Alat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                            WorkBenchPluginContract.TOGGLEABLE_BUILTIN_MODULES.forEachIndexed { idx, tool ->
                                val enabled = !disabledModules.contains(tool.name)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (enabled) semantic.tileTealBg
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                    ) {
                                        Icon(
                                            imageVector = builtinIcon(tool),
                                            contentDescription = null,
                                            tint = if (enabled) semantic.tileTealFg
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tool.displayName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = if (enabled) "Tampil di Beranda & Alat" else "Disembunyikan dari menu",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = enabled,
                                        onCheckedChange = { onSetModuleEnabled(tool, it) },
                                    )
                                }
                                if (idx < WorkBenchPluginContract.TOGGLEABLE_BUILTIN_MODULES.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.padding(start = 62.dp, end = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showSourceDialog) {
        AlertDialog(
            onDismissRequest = { showSourceDialog = false },
            title = { Text("Sumber Katalog GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Masukkan nama repo (contoh: namauser/WorkKit) atau URL HTTPS lengkap ke plugins.json. Kosongkan untuk kembali ke default build.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = sourceDraft,
                        onValueChange = {
                            sourceDraft = it
                            sourceError = null
                        },
                        label = { Text("owner/repo atau URL plugins.json") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!sourceError.isNullOrBlank()) {
                        Text(
                            text = sourceError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = sourceDraft.trim()
                        if (trimmed.isEmpty()) {
                            onSaveManifestUrl("")
                            showSourceDialog = false
                        } else {
                            val normalized = PluginManifestHelper.normalizeManifestUrl(trimmed)
                            if (normalized == null) {
                                sourceError = "Format tidak valid. Contoh: namauser/WorkKit"
                            } else {
                                onSaveManifestUrl(normalized)
                                showSourceDialog = false
                            }
                        }
                    },
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSourceDialog = false }) { Text("Batal") }
            },
        )
    }

    if (showInstallPermissionDialog) {
        AlertDialog(
            onDismissRequest = {
                showInstallPermissionDialog = false
                pendingCoreDownload = null
                pendingPluginDownload = null
            },
            title = { Text("Izin Pasang Aplikasi") },
            text = {
                Text(
                    text = "Aktifkan izin \"Izinkan dari sumber ini\" terlebih dahulu agar setelah unduhan selesai, pembaruan bisa langsung dipasang tanpa perlu mengunduh ulang. File installer juga otomatis dihapus setelah terpasang.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showInstallPermissionDialog = false
                        repository.openInstallUnknownAppsSettings()
                    },
                ) {
                    Text("Buka Pengaturan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showInstallPermissionDialog = false
                        pendingCoreDownload = null
                        pendingPluginDownload = null
                    },
                ) {
                    Text("Batal")
                }
            },
        )
    }
}

@Composable
private fun CoreAppUpdateCard(
    installedVersionName: String,
    installedVersionCode: Long,
    coreRelease: CoreAppReleaseInfo?,
    isChecking: Boolean,
    isDownloading: Boolean,
    downloadPct: Int,
    downloadNote: String,
    anyDownloading: Boolean,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (CoreAppReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
) {
    val semantic = WorkBenchColors
    val status = PluginManifestHelper.computeCoreUpdateStatus(coreRelease, installedVersionCode)
    val canDownload = coreRelease != null &&
        PluginManifestHelper.validateDownloadUrl(coreRelease.downloadUrl) &&
        PluginManifestHelper.isValidSha256Hex(coreRelease.sha256)

    val (badgeBg, badgeFg) = when (status) {
        CoreUpdateStatus.UPDATE_AVAILABLE -> semantic.warningContainer to semantic.onWarningContainer
        CoreUpdateStatus.UP_TO_DATE -> semantic.successContainer to semantic.onSuccessContainer
        CoreUpdateStatus.UNKNOWN -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Aplikasi Utama (Core)",
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "WorkBench",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = badgeBg,
                            ) {
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = badgeFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        val meta = buildList {
                            add("Terpasang v$installedVersionName")
                            if (coreRelease != null && coreRelease.versionCode > 0L) {
                                add("Rilis v${coreRelease.versionName}")
                            }
                            if (coreRelease != null) {
                                val sizeLabel = PluginManifestHelper.formatBytes(coreRelease.sizeBytes)
                                if (sizeLabel.isNotBlank()) add(sizeLabel)
                            }
                        }
                        Text(
                            text = meta.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!coreRelease?.releaseNotes.isNullOrBlank()) {
                            Text(
                                text = coreRelease!!.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadPct.coerceIn(0, 100) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$downloadNote ($downloadPct%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = onCancelDownload,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Batal", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (status == CoreUpdateStatus.UPDATE_AVAILABLE && canDownload && coreRelease != null) {
                            Button(
                                enabled = !anyDownloading,
                                onClick = { onDownloadUpdate(coreRelease) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Outlined.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unduh & Perbarui", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            enabled = !isChecking && !anyDownloading,
                            onClick = onCheckUpdate,
                            shape = RoundedCornerShape(10.dp),
                            modifier = if (status == CoreUpdateStatus.UPDATE_AVAILABLE && canDownload) {
                                Modifier
                            } else {
                                Modifier.weight(1f)
                            },
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isChecking) "Memeriksa..." else "Periksa Update", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginEntryRow(
    item: PluginItemState,
    isDownloading: Boolean,
    downloadPct: Int,
    downloadNote: String,
    anyDownloading: Boolean,
    onInstallOrUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
) {
    val semantic = WorkBenchColors
    val entry = item.entry
    val hasDownloadableManifest =
        PluginManifestHelper.validateDownloadUrl(entry.downloadUrl) &&
            PluginManifestHelper.isValidSha256Hex(entry.sha256)

    val (iconBg, iconFg, iconVector) = when (entry.packageName) {
        WorkBenchPluginContract.HEALTH_API_PACKAGE_NAME ->
            Triple(semantic.tileGreenBg, semantic.tileGreenFg, Icons.Outlined.HealthAndSafety)
        WorkBenchPluginContract.MEDIA_PACKAGE_NAME ->
            Triple(semantic.tileIndigoBg, semantic.tileIndigoFg, Icons.Outlined.VideoSettings)
        WorkBenchPluginContract.NET_VNC_PACKAGE_NAME ->
            Triple(semantic.tileTealBg, semantic.tileTealFg, Icons.Outlined.Router)
        else ->
            Triple(semantic.tileBlueBg, semantic.tileBlueFg, Icons.Outlined.Download)
    }

    val (badgeBg, badgeFg) = when (item.status) {
        PluginInstallStatus.INSTALLED -> semantic.successContainer to semantic.onSuccessContainer
        PluginInstallStatus.UPDATE_AVAILABLE -> semantic.warningContainer to semantic.onWarningContainer
        PluginInstallStatus.INCOMPATIBLE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        PluginInstallStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBg),
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(21.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg,
                    ) {
                        Text(
                            text = item.status.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = badgeFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (entry.description.isNotBlank()) {
                    Text(
                        text = entry.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val metaParts = buildList {
                    if (item.installed != null) add("Terpasang v${item.installed.versionName}")
                    if (entry.versionCode > 0L) add("Rilis v${entry.versionName}")
                    val sizeLabel = PluginManifestHelper.formatBytes(entry.sizeBytes)
                    if (sizeLabel.isNotBlank()) add(sizeLabel)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!item.signatureMatchesCore) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Tanda tangan APK plugin berbeda dari WorkBench Core. Hapus lalu pasang ulang dari sumber resmi.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        if (entry.releaseNotes.isNotBlank()) {
            Text(
                text = entry.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isDownloading) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { downloadPct.coerceIn(0, 100) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$downloadNote ($downloadPct%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = onCancelDownload,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Batal", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (item.status) {
                    PluginInstallStatus.NOT_INSTALLED -> {
                        Button(
                            enabled = hasDownloadableManifest && !anyDownloading,
                            onClick = onInstallOrUpdate,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (hasDownloadableManifest) "Pasang Plugin" else "Menunggu Katalog", maxLines = 1)
                        }
                    }
                    PluginInstallStatus.UPDATE_AVAILABLE -> {
                        Button(
                            enabled = hasDownloadableManifest && !anyDownloading,
                            onClick = onInstallOrUpdate,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Perbarui", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpen,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Buka", maxLines = 1)
                        }
                    }
                    PluginInstallStatus.INSTALLED -> {
                        Button(
                            onClick = onOpen,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buka", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onUninstall,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Hapus", maxLines = 1)
                        }
                    }
                    PluginInstallStatus.INCOMPATIBLE -> {
                        OutlinedButton(
                            enabled = false,
                            onClick = {},
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Perbarui WorkBench Core", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun builtinIcon(tool: ToolId) = when (tool) {
    ToolId.IMAGE_CONVERTER -> Icons.Outlined.Image
    ToolId.DOWNLOAD_MANAGER -> Icons.Outlined.Downloading
    else -> Icons.AutoMirrored.Outlined.OpenInNew
}
