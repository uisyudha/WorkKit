package com.workkit.workbench.feature.health

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.datastore.BpjsCredentials
import com.workkit.workbench.core.datastore.HealthCredentialsStore
import com.workkit.workbench.core.datastore.SatuSehatCredentials
import com.workkit.workbench.core.designsystem.theme.WorkBenchColors
import com.workkit.workbench.domain.model.LogLevel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthApiScreen(
    credentialsStore: HealthCredentialsStore,
    repository: HealthApiRepository,
    appLogger: AppLogger,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val semantic = WorkBenchColors

    var activePlatform by remember { mutableStateOf("SATUSEHAT") } // SATUSEHAT | BPJS
    var isProd by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("ALL") }
    var showCredsDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    var ssCatalog by remember { mutableStateOf<List<HealthEndpointItem>>(emptyList()) }
    var bpjsCatalog by remember { mutableStateOf(repository.getBpjsCoreEndpoints()) }

    var ssCreds by remember(isProd) { mutableStateOf(credentialsStore.loadSatuSehat(isProd)) }
    var bpjsCreds by remember(isProd) { mutableStateOf(credentialsStore.loadBpjs(isProd)) }

    val sessionVars = remember { mutableStateMapOf<String, String>() }

    var selectedEndpoint by remember { mutableStateOf<HealthEndpointItem?>(null) }
    var editablePath by remember { mutableStateOf("") }
    var editableBody by remember { mutableStateOf("") }
    var lastResponse by remember { mutableStateOf<HealthApiResponse?>(null) }

    LaunchedEffect(Unit) {
        ssCatalog = repository.loadSatuSehatCatalog()
        bpjsCatalog = repository.loadBpjsCatalog()
    }

    val currentCredsVars = remember(activePlatform, ssCreds, bpjsCreds, sessionVars.toMap()) {
        buildMap {
            if (ssCreds.organizationId.isNotBlank()) put("organizationId", ssCreds.organizationId)
            if (bpjsCreds.kodePpk.isNotBlank()) put("kodePpk", bpjsCreds.kodePpk)
            putAll(sessionVars)
        }
    }

    val platformList = if (activePlatform == "SATUSEHAT") ssCatalog else bpjsCatalog

    val availableGroups = remember(platformList) {
        val counts = platformList.groupingBy { it.group }.eachCount()
        counts.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key }
    }

    val activeList = remember(platformList, selectedGroup, searchQuery) {
        platformList.filter { ep ->
            val matchesGroup = selectedGroup == "ALL" || ep.group.equals(selectedGroup, ignoreCase = true)
            val matchesQuery = searchQuery.isBlank() ||
                ep.title.contains(searchQuery, ignoreCase = true) ||
                ep.group.contains(searchQuery, ignoreCase = true) ||
                ep.pathTemplate.contains(searchQuery, ignoreCase = true)
            matchesGroup && matchesQuery
        }
    }

    val templateVarsInSelected = remember(selectedEndpoint?.pathTemplate) {
        selectedEndpoint?.let { HealthResponseParser.extractTemplateVariables(it.pathTemplate) }.orEmpty()
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = "SATUSEHAT & JKN",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    windowInsets = WindowInsets(0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showCredsDialog = true }) {
                            Icon(Icons.Outlined.Key, contentDescription = "Kredensial API")
                        }
                    },
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = activePlatform == "SATUSEHAT",
                            onClick = {
                                activePlatform = "SATUSEHAT"
                                selectedGroup = "ALL"
                                selectedEndpoint = null
                                lastResponse = null
                            },
                            label = { Text("SATUSEHAT (${ssCatalog.size})") },
                        )
                        FilterChip(
                            selected = activePlatform == "BPJS",
                            onClick = {
                                activePlatform = "BPJS"
                                selectedGroup = "ALL"
                                selectedEndpoint = null
                                lastResponse = null
                            },
                            label = { Text("BPJS VClaim (${bpjsCatalog.size})") },
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !isProd,
                            onClick = { isProd = false },
                            label = { Text(if (activePlatform == "SATUSEHAT") "Staging" else "Dev") },
                        )
                        FilterChip(
                            selected = isProd,
                            onClick = { isProd = true },
                            label = { Text("Production") },
                        )
                        if (activePlatform == "SATUSEHAT") {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        val res = repository.requestSatuSehatToken(ssCreds)
                                        res.onSuccess { token ->
                                            val updated = ssCreds.copy(accessToken = token)
                                            ssCreds = updated
                                            credentialsStore.saveSatuSehat(updated)
                                            statusIsError = false
                                            statusNotice = "Token OAuth2 SATUSEHAT berhasil diperoleh."
                                            appLogger.log("API Explorer", "SATUSEHAT_AUTH", statusNotice!!, LogLevel.SUCCESS)
                                        }.onFailure { err ->
                                            statusIsError = true
                                            statusNotice = "Gagal ambil token: ${err.message}"
                                            appLogger.log("API Explorer", "SATUSEHAT_AUTH", statusNotice!!, LogLevel.ERROR)
                                        }
                                        busy = false
                                    }
                                },
                            ) { Text(if (busy) "..." else "Ambil Token") }
                        }
                    }

                    val credsHint = if (activePlatform == "SATUSEHAT") {
                        val hasToken = ssCreds.accessToken.isNotBlank()
                        val orgText = ssCreds.organizationId.ifBlank { "belum diisi" }
                        "Org ID: $orgText · Token: ${if (hasToken) "siap" else "belum ada"}"
                    } else {
                        val ppkText = bpjsCreds.kodePpk.ifBlank { "belum diisi" }
                        val ready = bpjsCreds.consId.isNotBlank() && bpjsCreds.secretKey.isNotBlank() && bpjsCreds.userKey.isNotBlank()
                        "Kode PPK: $ppkText · Kredensial: ${if (ready) "siap" else "belum lengkap"}"
                    }
                    Text(
                        text = "$credsHint (sinkron dengan Pengaturan → Kesehatan)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (!statusNotice.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else semantic.successContainer,
                            border = BorderStroke(
                                1.dp,
                                if (statusIsError) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                                else semantic.success.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = statusNotice!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else semantic.onSuccessContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari endpoint, grup, atau path...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Bersihkan", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (availableGroups.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedGroup == "ALL",
                                    onClick = { selectedGroup = "ALL" },
                                    label = { Text("Semua") },
                                )
                            }
                            items(availableGroups, key = { it }) { grp ->
                                FilterChip(
                                    selected = selectedGroup == grp,
                                    onClick = { selectedGroup = grp },
                                    label = { Text(grp) },
                                )
                            }
                        }
                    }
                }
            }

            if (selectedEndpoint != null) {
                val ep = selectedEndpoint!!
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MethodBadge(method = ep.method)
                                Text(
                                    text = ep.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (templateVarsInSelected.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Variabel Path (otomatis terisi dari kredensial/sesi jika tersedia)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(templateVarsInSelected, key = { it }) { varName ->
                                            val hasValue = !currentCredsVars[varName].isNullOrBlank()
                                            FilterChip(
                                                selected = hasValue,
                                                onClick = {
                                                    editablePath = HealthResponseParser.applyTemplateVariables(
                                                        editablePath,
                                                        currentCredsVars,
                                                    )
                                                },
                                                label = { Text("{$varName}") },
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = editablePath,
                                onValueChange = { editablePath = it },
                                label = { Text("Path request") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (ep.method != "GET" && ep.method != "DELETE") {
                                OutlinedTextField(
                                    value = editableBody,
                                    onValueChange = { editableBody = it },
                                    label = { Text("JSON Body (opsional)") },
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 3,
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val resolvedPath = HealthResponseParser.applyTemplateVariables(
                                                editablePath,
                                                currentCredsVars,
                                            )
                                            editablePath = resolvedPath
                                            val resp = if (activePlatform == "SATUSEHAT") {
                                                repository.executeSatuSehatRequest(ssCreds, ep.method, resolvedPath, editableBody)
                                            } else {
                                                repository.executeBpjsRequest(bpjsCreds, ep.method, resolvedPath, ep.contentType, editableBody)
                                            }
                                            lastResponse = resp
                                            busy = false
                                            appLogger.log(
                                                "API Explorer",
                                                "${activePlatform}_${ep.method}",
                                                "${ep.title} -> HTTP ${resp.statusCode} (${resp.latencyMs} ms)",
                                                if (resp.statusCode in 200..299) LogLevel.SUCCESS else LogLevel.WARNING,
                                                resp.error,
                                            )
                                        }
                                    },
                                ) { Text(if (busy) "Mengirim..." else "Kirim Request") }
                                TextButton(onClick = { selectedEndpoint = null }) { Text("Tutup") }
                            }

                            if (lastResponse != null) {
                                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                HealthResponseViewer(
                                    response = lastResponse!!,
                                    platform = activePlatform,
                                )
                            }
                        }
                    }
                }
            }

            if (activeList.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Tidak ada endpoint yang cocok dengan filter pencarian.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(activeList.take(250), key = { "${activePlatform}_${it.id}" }) { ep ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(
                            1.dp,
                            if (selectedEndpoint?.id == ep.id) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedEndpoint = ep
                                editablePath = HealthResponseParser.applyTemplateVariables(
                                    ep.pathTemplate,
                                    currentCredsVars,
                                )
                                editableBody = ""
                                lastResponse = null
                            },
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MethodBadge(method = ep.method)
                                Text(
                                    text = ep.group,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = ep.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = ep.pathTemplate,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCredsDialog) {
        CredentialsDialog(
            activePlatform = activePlatform,
            isProd = isProd,
            ssCreds = ssCreds,
            bpjsCreds = bpjsCreds,
            onSaveSatuSehat = {
                ssCreds = it
                credentialsStore.saveSatuSehat(it)
                showCredsDialog = false
                statusIsError = false
                statusNotice = "Kredensial SATUSEHAT disimpan terenkripsi."
            },
            onSaveBpjs = {
                bpjsCreds = it
                credentialsStore.saveBpjs(it)
                showCredsDialog = false
                statusIsError = false
                statusNotice = "Kredensial BPJS VClaim disimpan terenkripsi."
            },
            onDismiss = { showCredsDialog = false },
        )
    }
}

@Composable
private fun MethodBadge(method: String) {
    val semantic = WorkBenchColors
    val upper = method.uppercase()
    val (bg, fg) = when (upper) {
        "GET" -> semantic.successContainer to semantic.onSuccessContainer
        "POST" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "PUT", "PATCH" -> semantic.warningContainer to semantic.onWarningContainer
        "DELETE" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.surfaceContainer to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
    ) {
        Text(
            text = upper,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CredentialsDialog(
    activePlatform: String,
    isProd: Boolean,
    ssCreds: SatuSehatCredentials,
    bpjsCreds: BpjsCredentials,
    onSaveSatuSehat: (SatuSehatCredentials) -> Unit,
    onSaveBpjs: (BpjsCredentials) -> Unit,
    onDismiss: () -> Unit,
) {
    var ssState by remember(ssCreds) { mutableStateOf(ssCreds) }
    var bpjsState by remember(bpjsCreds) { mutableStateOf(bpjsCreds) }
    var showSecrets by remember { mutableStateOf(false) }
    val secretTransform = if (showSecrets) VisualTransformation.None else PasswordVisualTransformation()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (activePlatform == "SATUSEHAT") "Kredensial SATUSEHAT (${if (isProd) "Prod" else "Staging"})"
                else "Kredensial BPJS VClaim (${if (isProd) "Prod" else "Dev"})",
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Disimpan aman di Android EncryptedSharedPreferences (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (activePlatform == "SATUSEHAT") {
                    OutlinedTextField(ssState.baseUrl, { ssState = ssState.copy(baseUrl = it) }, label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(ssState.authUrl, { ssState = ssState.copy(authUrl = it) }, label = { Text("Auth URL") }, singleLine = true)
                    OutlinedTextField(ssState.organizationId, { ssState = ssState.copy(organizationId = it) }, label = { Text("Organization ID") }, singleLine = true)
                    OutlinedTextField(ssState.clientId, { ssState = ssState.copy(clientId = it) }, label = { Text("Client ID") }, singleLine = true)
                    OutlinedTextField(
                        value = ssState.clientSecret,
                        onValueChange = { ssState = ssState.copy(clientSecret = it) },
                        label = { Text("Client Secret") },
                        singleLine = true,
                        visualTransformation = secretTransform,
                        trailingIcon = {
                            IconButton(onClick = { showSecrets = !showSecrets }) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showSecrets) "Sembunyikan" else "Tampilkan",
                                )
                            }
                        },
                    )
                } else {
                    OutlinedTextField(bpjsState.baseUrl, { bpjsState = bpjsState.copy(baseUrl = it) }, label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(bpjsState.consId, { bpjsState = bpjsState.copy(consId = it) }, label = { Text("Cons ID") }, singleLine = true)
                    OutlinedTextField(
                        value = bpjsState.secretKey,
                        onValueChange = { bpjsState = bpjsState.copy(secretKey = it) },
                        label = { Text("Secret Key") },
                        singleLine = true,
                        visualTransformation = secretTransform,
                        trailingIcon = {
                            IconButton(onClick = { showSecrets = !showSecrets }) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showSecrets) "Sembunyikan" else "Tampilkan",
                                )
                            }
                        },
                    )
                    OutlinedTextField(
                        value = bpjsState.userKey,
                        onValueChange = { bpjsState = bpjsState.copy(userKey = it) },
                        label = { Text("User Key") },
                        singleLine = true,
                        visualTransformation = secretTransform,
                    )
                    OutlinedTextField(bpjsState.kodePpk, { bpjsState = bpjsState.copy(kodePpk = it) }, label = { Text("Kode PPK") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (activePlatform == "SATUSEHAT") onSaveSatuSehat(ssState) else onSaveBpjs(bpjsState)
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
