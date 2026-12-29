package com.workkit.workbench.feature.health

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.datastore.BpjsCredentials
import com.workkit.workbench.core.datastore.HealthCredentialsStore
import com.workkit.workbench.core.datastore.SatuSehatCredentials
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
    var activePlatform by remember { mutableStateOf("SATUSEHAT") } // SATUSEHAT | BPJS
    var isProd by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showCredsDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    var ssCatalog by remember { mutableStateOf<List<HealthEndpointItem>>(emptyList()) }
    var bpjsCatalog by remember { mutableStateOf(repository.getBpjsCoreEndpoints()) }

    var ssCreds by remember(isProd) { mutableStateOf(credentialsStore.loadSatuSehat(isProd)) }
    var bpjsCreds by remember(isProd) { mutableStateOf(credentialsStore.loadBpjs(isProd)) }

    var selectedEndpoint by remember { mutableStateOf<HealthEndpointItem?>(null) }
    var editablePath by remember { mutableStateOf("") }
    var editableBody by remember { mutableStateOf("") }
    var lastResponse by remember { mutableStateOf<HealthApiResponse?>(null) }

    LaunchedEffect(Unit) {
        ssCatalog = repository.loadSatuSehatCatalog()
        bpjsCatalog = repository.loadBpjsCatalog()
    }

    val activeList = remember(activePlatform, ssCatalog, bpjsCatalog, searchQuery) {
        val base = if (activePlatform == "SATUSEHAT") ssCatalog else bpjsCatalog
        if (searchQuery.isBlank()) base
        else base.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.group.contains(searchQuery, ignoreCase = true) ||
                it.pathTemplate.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SATUSEHAT & JKN") },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activePlatform == "SATUSEHAT",
                        onClick = { activePlatform = "SATUSEHAT"; selectedEndpoint = null },
                        label = { Text("SATUSEHAT (${ssCatalog.size})") },
                    )
                    FilterChip(
                        selected = activePlatform == "BPJS",
                        onClick = { activePlatform = "BPJS"; selectedEndpoint = null },
                        label = { Text("BPJS VClaim (${bpjsCatalog.size})") },
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        statusNotice = "Token OAuth2 SATUSEHAT berhasil diperoleh"
                                        appLogger.log("API Explorer", "SATUSEHAT_AUTH", statusNotice!!, LogLevel.SUCCESS)
                                    }.onFailure { err ->
                                        statusNotice = "Gagal ambil token: ${err.message}"
                                        appLogger.log("API Explorer", "SATUSEHAT_AUTH", statusNotice!!, LogLevel.ERROR)
                                    }
                                    busy = false
                                }
                            },
                        ) { Text(if (busy) "..." else "Ambil Token") }
                    }
                }
                if (!statusNotice.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(statusNotice!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Cari endpoint...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (selectedEndpoint != null) {
                val ep = selectedEndpoint!!
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${ep.method} · ${ep.title}", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = editablePath,
                                onValueChange = { editablePath = it },
                                label = { Text("Path (isi placeholder {param})") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (ep.method != "GET" && ep.method != "DELETE") {
                                OutlinedTextField(
                                    value = editableBody,
                                    onValueChange = { editableBody = it },
                                    label = { Text("JSON Body (opsional)") },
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
                                            val resp = if (activePlatform == "SATUSEHAT") {
                                                repository.executeSatuSehatRequest(ssCreds, ep.method, editablePath, editableBody)
                                            } else {
                                                repository.executeBpjsRequest(bpjsCreds, ep.method, editablePath, ep.contentType, editableBody)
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
                                val r = lastResponse!!
                                Text(
                                    text = "HTTP ${r.statusCode} · ${r.latencyMs} ms${if (r.decrypted) " · Terdekripsi AES+LZ" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (r.statusCode in 200..299) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = r.error ?: r.body.take(4000).ifBlank { "(body kosong)" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }
                    }
                }
            }

            items(activeList.take(250), key = { "${activePlatform}_${it.id}" }) { ep ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedEndpoint = ep
                            editablePath = ep.pathTemplate
                            editableBody = ""
                            lastResponse = null
                        },
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${ep.method} · ${ep.group}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(ep.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            ep.pathTemplate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                statusNotice = "Kredensial SATUSEHAT disimpan terenkripsi."
            },
            onSaveBpjs = {
                bpjsCreds = it
                credentialsStore.saveBpjs(it)
                showCredsDialog = false
                statusNotice = "Kredensial BPJS VClaim disimpan terenkripsi."
            },
            onDismiss = { showCredsDialog = false },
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (activePlatform == "SATUSEHAT") "Kredensial SATUSEHAT (${if (isProd) "Prod" else "Staging"})"
                else "Kredensial BPJS VClaim (${if (isProd) "Prod" else "Dev"})"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Disimpan di Android EncryptedSharedPreferences (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (activePlatform == "SATUSEHAT") {
                    OutlinedTextField(ssState.baseUrl, { ssState = ssState.copy(baseUrl = it) }, label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(ssState.authUrl, { ssState = ssState.copy(authUrl = it) }, label = { Text("Auth URL") }, singleLine = true)
                    OutlinedTextField(ssState.organizationId, { ssState = ssState.copy(organizationId = it) }, label = { Text("Organization ID") }, singleLine = true)
                    OutlinedTextField(ssState.clientId, { ssState = ssState.copy(clientId = it) }, label = { Text("Client ID") }, singleLine = true)
                    OutlinedTextField(ssState.clientSecret, { ssState = ssState.copy(clientSecret = it) }, label = { Text("Client Secret") }, singleLine = true)
                } else {
                    OutlinedTextField(bpjsState.baseUrl, { bpjsState = bpjsState.copy(baseUrl = it) }, label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(bpjsState.consId, { bpjsState = bpjsState.copy(consId = it) }, label = { Text("Cons ID") }, singleLine = true)
                    OutlinedTextField(bpjsState.secretKey, { bpjsState = bpjsState.copy(secretKey = it) }, label = { Text("Secret Key") }, singleLine = true)
                    OutlinedTextField(bpjsState.userKey, { bpjsState = bpjsState.copy(userKey = it) }, label = { Text("User Key") }, singleLine = true)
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
