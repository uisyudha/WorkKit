package com.workkit.workbench.feature.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workkit.workbench.BuildConfig
import com.workkit.workbench.core.datastore.DEFAULT_BPJS_DEV_URL
import com.workkit.workbench.core.datastore.DEFAULT_BPJS_PROD_URL
import com.workkit.workbench.core.datastore.HealthCredentialsStore
import com.workkit.workbench.core.designsystem.component.CompactTopAppBar
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DohProviderId
import com.workkit.workbench.domain.model.FilterListId
import com.workkit.workbench.domain.model.SearchEngineId
import com.workkit.workbench.domain.model.UserPreferences
import com.workkit.workbench.feature.browser.DohTestOutcome
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    filterRuleCount: Int,
    updatingFilters: Boolean,
    dohTesting: Boolean,
    dohTestOutcome: DohTestOutcome?,
    dohRestartRequired: Boolean,
    credentialsStore: HealthCredentialsStore,
    onBack: () -> Unit,
    onToggleDarkTheme: () -> Unit,
    onToggleAdShield: (Boolean) -> Unit,
    onToggleFilterList: (String, Boolean) -> Unit,
    onRefreshFilters: () -> Unit,
    onAddException: (String) -> Boolean,
    onRemoveException: (String) -> Unit,
    onTogglePrivacyMode: (Boolean) -> Unit,
    onSelectSearchEngine: (SearchEngineId) -> Unit,
    onUpdateDohConfig: (DohConfig) -> Unit,
    onRunDohTest: () -> Unit,
    onClearCookies: () -> Unit,
    onClearCaches: () -> Unit,
    onClearAllSiteData: () -> Unit,
    onClearHistory: () -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetMaxConcurrent: (Int) -> Unit,
    onSaveOutputDirs: (String, String, String) -> Unit,
    onSetAutoRegisterGallery: (Boolean) -> Unit,
    onOpenPluginManager: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = WorkBenchColors
    val tabs = listOf("Umum", "Browser", "AdBlock", "Kesehatan")
    var selectedTab by remember { mutableIntStateOf(0) }
    var confirmClearSiteData by remember { mutableStateOf(false) }

    // Draft output folders
    var downloadDir by remember(preferences.downloadDir) { mutableStateOf(preferences.downloadDir) }
    var videoDir by remember(preferences.videoOutputDir) { mutableStateOf(preferences.videoOutputDir) }
    var audioDir by remember(preferences.audioOutputDir) { mutableStateOf(preferences.audioOutputDir) }
    var customDohUrl by remember(preferences.dohConfig.customUrl) { mutableStateOf(preferences.dohConfig.customUrl) }
    var exceptionInput by remember { mutableStateOf("") }
    var exceptionError by remember { mutableStateOf<String?>(null) }

    // Encrypted health API credentials draft
    var bpjsProd by remember { mutableStateOf(true) }
    var bpjsDraftProd by remember { mutableStateOf(credentialsStore.loadBpjs(true)) }
    var bpjsDraftDev by remember { mutableStateOf(credentialsStore.loadBpjs(false)) }
    var ssProd by remember { mutableStateOf(true) }
    var ssDraftProd by remember { mutableStateOf(credentialsStore.loadSatuSehat(true)) }
    var ssDraftStg by remember { mutableStateOf(credentialsStore.loadSatuSehat(false)) }
    var showSecrets by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        CompactTopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Pengaturan",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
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
                    onClick = onToggleDarkTheme,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = if (preferences.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Ubah tema",
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )

        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    modifier = Modifier.height(40.dp),
                    text = {
                        Text(
                            text = title,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                    },
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (selectedTab) {
                0 -> {
                    item {
                        SettingsSectionCard("Tampilan & Unduhan") {
                            SettingSwitchRow("Mode Gelap", preferences.darkTheme) { onToggleDarkTheme() }
                            SettingSwitchRow("Unduh Hanya via Wi-Fi", preferences.wifiOnlyDownloads, onSetWifiOnly)
                            SettingSwitchRow("Daftar Otomatis ke Galeri", preferences.autoRegisterGallery, onSetAutoRegisterGallery)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Maks. Unduhan Bersamaan: ${preferences.maxConcurrentDownloads}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Slider(
                                value = preferences.maxConcurrentDownloads.toFloat(),
                                onValueChange = { onSetMaxConcurrent(it.roundToInt()) },
                                valueRange = 1f..6f,
                                steps = 4,
                            )
                        }
                    }
                    item {
                        SettingsSectionCard("Modul & Plugin") {
                            Text(
                                text = "Pasang atau perbarui plugin Video Grab langsung dari GitHub Releases, serta aktif/nonaktifkan modul bawaan.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onOpenPluginManager,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Kelola Modul & Plugin")
                            }
                        }
                    }
                    item {
                        SettingsSectionCard("Folder Output Lokal") {
                            OutlinedTextField(
                                value = downloadDir,
                                onValueChange = { downloadDir = it },
                                label = { Text("Folder Unduhan") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = videoDir,
                                onValueChange = { videoDir = it },
                                label = { Text("Folder Output Video") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = audioDir,
                                onValueChange = { audioDir = it },
                                label = { Text("Folder Output Audio") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    onSaveOutputDirs(downloadDir, videoDir, audioDir)
                                    Toast.makeText(context, "Folder output disimpan", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Simpan Folder Output")
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        SettingsSectionCard("Browser & Mesin Pencari") {
                            SettingSwitchRow("Mode Privasi (Auto DuckDuckGo)", preferences.privacyMode, onTogglePrivacyMode)
                            Text("Mesin Pencari Default", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SearchEngineId.entries.forEach { engine ->
                                    FilterChip(
                                        selected = preferences.searchEngine == engine,
                                        onClick = { onSelectSearchEngine(engine) },
                                        label = { Text(engine.label) },
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("DNS over HTTPS (Khusus Browser)") {
                            SettingSwitchRow(
                                title = "Aktifkan Private DoH GeckoView",
                                checked = preferences.dohConfig.enabled,
                                onCheckedChange = { onUpdateDohConfig(preferences.dohConfig.copy(enabled = it)) },
                            )
                            SettingSwitchRow(
                                title = "Strict Mode (Cegah Fallback DNS Sistem)",
                                checked = preferences.dohConfig.strictMode,
                                onCheckedChange = { onUpdateDohConfig(preferences.dohConfig.copy(strictMode = it)) },
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DohProviderId.entries.forEach { provider ->
                                    FilterChip(
                                        selected = preferences.dohConfig.provider == provider,
                                        onClick = { onUpdateDohConfig(preferences.dohConfig.copy(provider = provider)) },
                                        label = { Text(provider.label) },
                                    )
                                }
                            }
                            if (preferences.dohConfig.provider == DohProviderId.CUSTOM) {
                                OutlinedTextField(
                                    value = customDohUrl,
                                    onValueChange = {
                                        customDohUrl = it
                                        onUpdateDohConfig(preferences.dohConfig.copy(customUrl = it))
                                    },
                                    label = { Text("URL DoH HTTPS") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (dohRestartRequired) {
                                Text(
                                    text = "Mulai ulang aplikasi agar perubahan DoH diterapkan ke GeckoRuntime.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.warning,
                                )
                            }
                            OutlinedButton(
                                onClick = onRunDohTest,
                                enabled = !dohTesting && preferences.dohConfig.enabled,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (dohTesting) "Menguji DoH..." else "Uji Koneksi DoH (example.com)")
                            }
                            if (dohTestOutcome != null) {
                                Text(
                                    text = if (dohTestOutcome.ok) {
                                        "DoH OK: ${dohTestOutcome.resolvedIps.joinToString()} (${dohTestOutcome.latencyMs} ms)"
                                    } else {
                                        "DoH gagal: ${dohTestOutcome.error ?: "Error"}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (dohTestOutcome.ok) semantic.success else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Data Situs, Cookie & Riwayat") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onClearCookies()
                                        Toast.makeText(context, "Membersihkan cookie...", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Hapus Cookie")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onClearCaches()
                                        Toast.makeText(context, "Membersihkan cache...", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Hapus Cache")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onClearHistory()
                                        Toast.makeText(context, "Riwayat browser dihapus", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Hapus Riwayat")
                                }
                                OutlinedButton(
                                    onClick = { confirmClearSiteData = true },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Hapus Semua", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        SettingsSectionCard("Perlindungan AdShield") {
                            SettingSwitchRow("Aktifkan AdShield", preferences.adShieldEnabled, onToggleAdShield)
                            Text(
                                text = "Aturan aktif: $filterRuleCount domain · Terblokir: ${preferences.adBlockStats.blockedAds} iklan · ${preferences.adBlockStats.blockedPopups} popup · ${preferences.adBlockStats.blockedRedirects} redirect",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onRefreshFilters,
                                enabled = !updatingFilters,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (updatingFilters) "Memperbarui Filter..." else "Perbarui Filter Aktif")
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("5 Daftar Filter Tepercaya") {
                            FilterListId.entries.forEachIndexed { index, listDef ->
                                val enabled = listDef.key in preferences.enabledFilterLists
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${listDef.label} · ${listDef.category}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        Text(
                                            text = listDef.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = enabled,
                                        onCheckedChange = { onToggleFilterList(listDef.key, it) },
                                    )
                                }
                                if (index != FilterListId.entries.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Pengecualian Situs (Whitelist)") {
                            Text(
                                text = "Situs dalam daftar ini dilewati oleh pemblokiran iklan dan popup.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = exceptionInput,
                                    onValueChange = { exceptionInput = it; exceptionError = null },
                                    placeholder = { Text("contoh.com") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        if (onAddException(exceptionInput)) {
                                            exceptionInput = ""
                                            exceptionError = null
                                        } else {
                                            exceptionError = "Domain tidak valid"
                                        }
                                    },
                                ) {
                                    Text("Tambah")
                                }
                            }
                            if (!exceptionError.isNullOrBlank()) {
                                Text(
                                    text = exceptionError!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (preferences.adBlockExceptions.isEmpty()) {
                                Text(
                                    text = "Belum ada pengecualian situs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                preferences.adBlockExceptions.sorted().forEach { host ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = host,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { onRemoveException(host) }) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                contentDescription = "Hapus $host",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        val visual = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()
                        val bpjsActive = if (bpjsProd) bpjsDraftProd else bpjsDraftDev
                        val hasBpjsProd = bpjsDraftProd.consId.isNotBlank() && bpjsDraftProd.secretKey.isNotBlank() && bpjsDraftProd.userKey.isNotBlank()
                        val hasBpjsDev = bpjsDraftDev.consId.isNotBlank() && bpjsDraftDev.secretKey.isNotBlank() && bpjsDraftDev.userKey.isNotBlank()

                        SettingsSectionCard("BPJS VClaim (Terenkripsi AES-256)") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = bpjsProd,
                                        onClick = { bpjsProd = true },
                                        label = { Text(if (hasBpjsProd) "Production ✓" else "Production") },
                                    )
                                    FilterChip(
                                        selected = !bpjsProd,
                                        onClick = { bpjsProd = false },
                                        label = { Text(if (hasBpjsDev) "Dev ✓" else "Dev") },
                                    )
                                }
                                IconButton(onClick = { showSecrets = !showSecrets }) {
                                    Icon(
                                        imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Tampilkan/sembunyikan rahasia",
                                    )
                                }
                            }
                            fun updateBpjs(transform: (com.workkit.workbench.core.datastore.BpjsCredentials) -> com.workkit.workbench.core.datastore.BpjsCredentials) {
                                if (bpjsProd) bpjsDraftProd = transform(bpjsDraftProd) else bpjsDraftDev = transform(bpjsDraftDev)
                            }
                            OutlinedTextField(
                                value = bpjsActive.baseUrl,
                                onValueChange = { v -> updateBpjs { it.copy(baseUrl = v) } },
                                label = { Text("Base URL (${if (bpjsProd) "Prod" else "Dev"})") },
                                placeholder = { Text(if (bpjsProd) DEFAULT_BPJS_PROD_URL else DEFAULT_BPJS_DEV_URL) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = bpjsActive.consId,
                                onValueChange = { v -> updateBpjs { it.copy(consId = v) } },
                                label = { Text("ConsID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = bpjsActive.secretKey,
                                onValueChange = { v -> updateBpjs { it.copy(secretKey = v) } },
                                label = { Text("SecretKey") },
                                visualTransformation = visual,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = bpjsActive.userKey,
                                onValueChange = { v -> updateBpjs { it.copy(userKey = v) } },
                                label = { Text("UserKey") },
                                visualTransformation = visual,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = bpjsActive.kodePpk,
                                    onValueChange = { v -> updateBpjs { it.copy(kodePpk = v) } },
                                    label = { Text("kode_ppk") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = bpjsActive.userWs,
                                    onValueChange = { v -> updateBpjs { it.copy(userWs = v) } },
                                    label = { Text("user_ws") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Button(
                                onClick = {
                                    credentialsStore.saveBpjs(bpjsDraftProd.copy(isProduction = true))
                                    credentialsStore.saveBpjs(bpjsDraftDev.copy(isProduction = false))
                                    Toast.makeText(context, "Kredensial BPJS disimpan aman", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Simpan Kredensial BPJS")
                            }
                        }
                    }

                    item {
                        val visual = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()
                        val ssActive = if (ssProd) ssDraftProd else ssDraftStg
                        val hasSsProd = ssDraftProd.clientId.isNotBlank() && ssDraftProd.clientSecret.isNotBlank()
                        val hasSsStg = ssDraftStg.clientId.isNotBlank() && ssDraftStg.clientSecret.isNotBlank()

                        SettingsSectionCard("SATUSEHAT FHIR R4 (Terenkripsi AES-256)") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = ssProd,
                                    onClick = { ssProd = true },
                                    label = { Text(if (hasSsProd) "Production ✓" else "Production") },
                                )
                                FilterChip(
                                    selected = !ssProd,
                                    onClick = { ssProd = false },
                                    label = { Text(if (hasSsStg) "Staging ✓" else "Staging") },
                                )
                            }
                            fun updateSs(transform: (com.workkit.workbench.core.datastore.SatuSehatCredentials) -> com.workkit.workbench.core.datastore.SatuSehatCredentials) {
                                if (ssProd) ssDraftProd = transform(ssDraftProd) else ssDraftStg = transform(ssDraftStg)
                            }
                            OutlinedTextField(
                                value = ssActive.baseUrl,
                                onValueChange = { v -> updateSs { it.copy(baseUrl = v) } },
                                label = { Text("FHIR Base URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ssActive.authUrl,
                                onValueChange = { v -> updateSs { it.copy(authUrl = v) } },
                                label = { Text("OAuth2 Auth URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ssActive.organizationId,
                                onValueChange = { v -> updateSs { it.copy(organizationId = v) } },
                                label = { Text("Organization ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ssActive.clientId,
                                onValueChange = { v -> updateSs { it.copy(clientId = v) } },
                                label = { Text("Client ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ssActive.clientSecret,
                                onValueChange = { v -> updateSs { it.copy(clientSecret = v) } },
                                label = { Text("Client Secret") },
                                visualTransformation = visual,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ssActive.accessToken,
                                onValueChange = { v -> updateSs { it.copy(accessToken = v) } },
                                label = { Text("Access Token (opsional)") },
                                visualTransformation = visual,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    credentialsStore.saveSatuSehat(ssDraftProd.copy(isProduction = true))
                                    credentialsStore.saveSatuSehat(ssDraftStg.copy(isProduction = false))
                                    Toast.makeText(context, "Kredensial SATUSEHAT disimpan aman", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Simpan Kredensial SATUSEHAT")
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClearSiteData) {
        AlertDialog(
            onDismissRequest = { confirmClearSiteData = false },
            title = { Text("Hapus Semua Data Situs?") },
            text = { Text("Cookie, cache, penyimpanan lokal, dan izin situs pada Smart Browser akan dihapus.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearSiteData = false
                        onClearAllSiteData()
                    },
                ) {
                    Text("Hapus Semua", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearSiteData = false }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (WorkBenchColors.isDark) 0.dp else 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
