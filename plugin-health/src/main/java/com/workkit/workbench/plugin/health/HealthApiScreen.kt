package com.workkit.workbench.plugin.health

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthApiScreen(
    credentialsStore: HealthCredentialsStore,
    repository: HealthApiRepository,
    appLogger: AppLogger,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val semantic = WorkBenchColors

    var provider by remember { mutableStateOf(HealthProviderTab.SATUSEHAT) }
    var isProduction by remember { mutableStateOf(false) }
    var showCredsDialog by remember { mutableStateOf(false) }
    var showVarsDialog by remember { mutableStateOf(false) }

    // Credentials
    var ssCreds by remember { mutableStateOf(credentialsStore.loadSatuSehat(isProduction = false)) }
    var bpjsCreds by remember { mutableStateOf(credentialsStore.loadBpjs(isProduction = false)) }
    val sessionVars = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(credentialsStore.loadSessionVars())
        }
    }

    // Catalogs
    var ssOperations by remember { mutableStateOf<List<FhirOperation>>(emptyList()) }
    var bpjsCatalog by remember { mutableStateOf(BpjsCatalogData(emptyList(), emptyList())) }
    var isLoadingCatalog by remember { mutableStateOf(true) }

    // SATUSEHAT Explorer State
    var ssSection by remember { mutableStateOf(HealthSectionTab.PARAMS) }
    var ssSearchQuery by remember { mutableStateOf("") }
    var selectedResource by remember { mutableStateOf("") }
    var selectedOp by remember { mutableStateOf<FhirOperation?>(null) }
    val ssPathVars = remember { mutableStateMapOf<String, String>() }
    val ssQueryRows = remember { mutableStateListOf<FhirQueryRow>() }
    var ssBodyText by remember { mutableStateOf("") }
    var ssBodyQuickMode by remember { mutableStateOf(true) }
    var ssResponse by remember { mutableStateOf<HealthApiResponse?>(null) }
    var ssSending by remember { mutableStateOf(false) }
    var ssFetchingToken by remember { mutableStateOf(false) }
    var showFhirResourceSheet by remember { mutableStateOf(false) }
    var showFhirOpSheet by remember { mutableStateOf(false) }

    // BPJS VClaim Explorer State
    var bpjsSection by remember { mutableStateOf(HealthSectionTab.PARAMS) }
    var selectedModuleId by remember { mutableStateOf("") }
    var selectedBpjsEndpoint by remember { mutableStateOf<BpjsEndpointDef?>(null) }
    val bpjsParamValues = remember { mutableStateMapOf<String, String>() }
    var bpjsBodyText by remember { mutableStateOf("") }
    var bpjsOverrideConsId by remember { mutableStateOf("") }
    var bpjsOverrideUserKey by remember { mutableStateOf("") }
    var bpjsTimestamp by remember { mutableStateOf(BpjsCrypto.generateTimestampSeconds()) }
    var bpjsResponse by remember { mutableStateOf<HealthApiResponse?>(null) }
    var bpjsSending by remember { mutableStateOf(false) }
    var showBpjsModuleSheet by remember { mutableStateOf(false) }
    var showBpjsEndpointSheet by remember { mutableStateOf(false) }
    var bpjsEndpointSheetGlobal by remember { mutableStateOf(false) }

    // Custom Endpoint State
    var customMethod by remember { mutableStateOf("GET") }
    var customUrl by remember { mutableStateOf("https://httpbin.org/get") }
    var customBody by remember { mutableStateOf("") }
    var customResponse by remember { mutableStateOf<HealthApiResponse?>(null) }
    var customSending by remember { mutableStateOf(false) }

    fun effectiveSessionVars(): Map<String, String> = buildMap {
        putAll(sessionVars)
        if (ssCreds.organizationId.isNotBlank() && get("Org_id").isNullOrBlank()) {
            put("Org_id", ssCreds.organizationId)
        }
    }

    fun selectSatuSehatOp(op: FhirOperation) {
        selectedResource = op.resource
        selectedOp = op
        ssPathVars.clear()
        val vars = effectiveSessionVars()
        op.pathVars.forEach { pv ->
            ssPathVars[pv.key] = HealthCatalogHelper.resolveVariables(pv.defaultValue, vars)
        }
        ssQueryRows.clear()
        op.queryParams.forEachIndexed { idx, qp ->
            ssQueryRows.add(
                FhirQueryRow(
                    id = "${op.id}_qp_$idx",
                    key = qp.key,
                    value = HealthCatalogHelper.resolveVariables(qp.defaultValue, vars),
                    systemPrefix = qp.systemPrefix,
                    enabled = qp.enabled,
                ),
            )
        }
        ssBodyText = if (op.bodyTemplate.isNotBlank()) {
            HealthCatalogHelper.resolveVariables(op.bodyTemplate, vars)
        } else {
            ""
        }
        ssBodyQuickMode = HealthCatalogHelper.extractQuickBodyFields(ssBodyText).isNotEmpty()
        ssSection = if (op.isAuthEndpoint) HealthSectionTab.HEADERS else HealthSectionTab.PARAMS
    }

    fun selectBpjsEndpoint(ep: BpjsEndpointDef) {
        selectedModuleId = ep.moduleId
        selectedBpjsEndpoint = ep
        bpjsParamValues.clear()
        ep.params.forEach { p ->
            val initial = when {
                p.key.equals("kodePpk", true) || p.key.equals("kdPpk", true) || p.key.equals("ppkPelayanan", true) ->
                    bpjsCreds.kodePpk.ifBlank { p.defaultValue }
                else -> p.defaultValue
            }
            bpjsParamValues[p.key] = initial
        }
        bpjsBodyText = if (ep.bodyTemplate.isNotBlank()) {
            HealthCatalogHelper.buildBpjsBodyWithDefaults(
                bodyTemplate = ep.bodyTemplate,
                moduleId = ep.moduleId,
                kodePpk = bpjsCreds.kodePpk,
                userWs = bpjsCreds.userWs,
            )
        } else {
            ""
        }
        bpjsSection = if (ep.params.isNotEmpty() || ep.method == "GET") HealthSectionTab.PARAMS else HealthSectionTab.BODY
    }

    LaunchedEffect(isProduction) {
        ssCreds = credentialsStore.loadSatuSehat(isProduction)
        bpjsCreds = credentialsStore.loadBpjs(isProduction)
        bpjsOverrideConsId = ""
        bpjsOverrideUserKey = ""
        bpjsTimestamp = BpjsCrypto.generateTimestampSeconds()
    }

    LaunchedEffect(Unit) {
        isLoadingCatalog = true
        val ops = repository.loadSatuSehatOperations()
        val bpjs = repository.loadBpjsCatalogData()
        ssOperations = ops
        bpjsCatalog = bpjs
        if (ops.isNotEmpty() && selectedOp == null) {
            val defaultOp = ops.firstOrNull { it.resource == "Patient" && it.method == "GET" } ?: ops.first()
            selectSatuSehatOp(defaultOp)
        }
        if (bpjs.endpoints.isNotEmpty() && selectedBpjsEndpoint == null) {
            val defaultEp = bpjs.endpoints.firstOrNull { it.id == "peserta-nokartu" } ?: bpjs.endpoints.first()
            selectBpjsEndpoint(defaultEp)
        }
        isLoadingCatalog = false
    }

    val resourceGroups = remember(ssOperations) {
        HealthCatalogHelper.groupSatuSehatResources(ssOperations)
    }
    val resourceOps = remember(ssOperations, selectedResource) {
        ssOperations.filter { it.resource == selectedResource }
    }
    val ssSearchResults = remember(ssOperations, ssSearchQuery) {
        val q = ssSearchQuery.trim().lowercase()
        if (q.length < 2) {
            emptyList()
        } else {
            ssOperations.filter {
                it.name.lowercase().contains(q) ||
                    it.resource.lowercase().contains(q) ||
                    it.pathTemplate.lowercase().contains(q) ||
                    it.method.lowercase().contains(q)
            }.take(8)
        }
    }

    val selectedModule = remember(bpjsCatalog.modules, selectedModuleId) {
        bpjsCatalog.modules.firstOrNull { it.id == selectedModuleId } ?: bpjsCatalog.modules.firstOrNull()
    }
    val moduleEndpoints = remember(bpjsCatalog.endpoints, selectedModuleId) {
        bpjsCatalog.endpoints.filter { it.moduleId == selectedModuleId }
    }

    val currentVars = effectiveSessionVars()
    val ssResolvedRelative = remember(selectedOp, ssPathVars.toMap(), ssQueryRows.toList(), currentVars) {
        val op = selectedOp ?: return@remember ""
        val path = HealthCatalogHelper.resolveSatuSehatPath(op, ssPathVars, currentVars)
        val qs = HealthCatalogHelper.buildSatuSehatQueryString(ssQueryRows, currentVars)
        "$path$qs"
    }
    val ssFullUrl = remember(ssCreds.baseUrl, ssResolvedRelative, selectedOp) {
        val op = selectedOp
        if (op == null || op.isExampleOnly) {
            ""
        } else if (op.isAuthEndpoint) {
            val authBase = ssCreds.authUrl.trim().trimEnd('/').replace(Regex("/accesstoken$", RegexOption.IGNORE_CASE), "")
            "$authBase/accesstoken?grant_type=client_credentials"
        } else {
            "${ssCreds.baseUrl.trim().trimEnd('/')}$ssResolvedRelative"
        }
    }

    val bpjsResolvedPath = remember(selectedBpjsEndpoint, bpjsParamValues.toMap()) {
        val ep = selectedBpjsEndpoint ?: return@remember ""
        HealthCatalogHelper.resolveVClaimPath(ep.pathTemplate, bpjsParamValues)
    }
    val bpjsFullUrl = remember(bpjsCreds.baseUrl, bpjsResolvedPath) {
        if (bpjsResolvedPath.isBlank()) "" else "${bpjsCreds.baseUrl.trim().trimEnd('/')}$bpjsResolvedPath"
    }

    fun saveCapturedVar(key: String, value: String) {
        sessionVars[key] = value
        credentialsStore.saveSessionVar(key, value)
        if (key == "Org_id") {
            ssCreds = ssCreds.copy(organizationId = value)
            credentialsStore.saveSatuSehat(ssCreds)
        }
        Toast.makeText(context, "Disimpan: {{$key}} = ${value.take(24)}", Toast.LENGTH_SHORT).show()
    }

    fun fetchSatuSehatToken(switchToResponse: Boolean = true) {
        if (ssFetchingToken) return
        ssFetchingToken = true
        scope.launch {
            val otherCreds = credentialsStore.loadSatuSehat(!isProduction)
            val otherConfigured = otherCreds.clientId.isNotBlank() && otherCreds.clientSecret.isNotBlank()
            val outcome = repository.requestSatuSehatTokenDetailed(ssCreds, otherConfigured)
            if (!outcome.accessToken.isNullOrBlank()) {
                val expiresAt = System.currentTimeMillis() + (outcome.expiresInSec * 1000L)
                ssCreds = ssCreds.copy(accessToken = outcome.accessToken, tokenExpiresAt = expiresAt)
                credentialsStore.saveSatuSehat(ssCreds)
                appLogger.log("SATUSEHAT", "TOKEN_OK", "Token OAuth2 diperoleh (${outcome.latencyMs} ms)", LogLevel.SUCCESS)
                Toast.makeText(context, "Token OAuth2 berhasil diperbarui", Toast.LENGTH_SHORT).show()
            } else {
                appLogger.log("SATUSEHAT", "TOKEN_FAIL", outcome.error ?: "Gagal ambil token", LogLevel.ERROR)
            }
            if (switchToResponse) {
                ssResponse = HealthApiResponse(
                    statusCode = outcome.statusCode,
                    latencyMs = outcome.latencyMs,
                    url = outcome.targetUrl,
                    method = "POST",
                    body = outcome.body,
                    rawBody = outcome.body,
                    decryptStatus = "plain",
                    error = outcome.error,
                )
                ssSection = HealthSectionTab.RESPONSE
            }
            ssFetchingToken = false
        }
    }

    fun sendSatuSehatRequest() {
        val op = selectedOp ?: return
        if (op.isAuthEndpoint) {
            fetchSatuSehatToken(switchToResponse = true)
            return
        }
        if (op.isExampleOnly) {
            Toast.makeText(context, "Entri ini hanya contoh respons.", Toast.LENGTH_SHORT).show()
            return
        }
        if (ssSending) return
        ssSending = true
        scope.launch {
            var activeToken = ssCreds.accessToken
            val now = System.currentTimeMillis()
            val isExpired = ssCreds.tokenExpiresAt in 1L..now
            if ((activeToken.isBlank() || isExpired) && ssCreds.clientId.isNotBlank() && ssCreds.clientSecret.isNotBlank()) {
                val otherCreds = credentialsStore.loadSatuSehat(!isProduction)
                val otherConfigured = otherCreds.clientId.isNotBlank() && otherCreds.clientSecret.isNotBlank()
                val outcome = repository.requestSatuSehatTokenDetailed(ssCreds, otherConfigured)
                if (!outcome.accessToken.isNullOrBlank()) {
                    activeToken = outcome.accessToken
                    ssCreds = ssCreds.copy(
                        accessToken = activeToken,
                        tokenExpiresAt = System.currentTimeMillis() + (outcome.expiresInSec * 1000L),
                    )
                    credentialsStore.saveSatuSehat(ssCreds)
                    appLogger.log("SATUSEHAT", "TOKEN_REFRESH", "Auto-refresh token OAuth2 berhasil", LogLevel.INFO)
                } else {
                    ssResponse = HealthApiResponse(
                        statusCode = outcome.statusCode,
                        latencyMs = outcome.latencyMs,
                        url = outcome.targetUrl,
                        method = "POST",
                        body = outcome.body,
                        rawBody = outcome.body,
                        error = "Auto-refresh token gagal: ${outcome.error ?: "Cek kredensial"}",
                    )
                    ssSection = HealthSectionTab.RESPONSE
                    ssSending = false
                    return@launch
                }
            }

            val bodyToSend = if (op.method in setOf("POST", "PUT", "PATCH")) {
                HealthCatalogHelper.resolveVariables(ssBodyText, effectiveSessionVars())
            } else {
                null
            }
            val resp = repository.executeSatuSehatRequest(
                fullUrl = ssFullUrl,
                accessToken = activeToken,
                method = op.method,
                bodyJson = bodyToSend,
            )
            ssResponse = resp
            ssSection = HealthSectionTab.RESPONSE
            appLogger.log(
                "SATUSEHAT",
                "REQUEST",
                "${op.method} $ssResolvedRelative → HTTP ${resp.statusCode} (${resp.latencyMs} ms)",
                if (resp.statusCode in 200..299) LogLevel.INFO else LogLevel.WARNING,
            )
            ssSending = false
        }
    }

    fun sendBpjsRequest() {
        val ep = selectedBpjsEndpoint ?: return
        if (bpjsSending) return
        val effectiveCons = bpjsOverrideConsId.ifBlank { bpjsCreds.consId }
        val effectiveSecret = bpjsCreds.secretKey
        if (effectiveCons.isBlank() || effectiveSecret.isBlank()) {
            showCredsDialog = true
            Toast.makeText(context, "Isi Cons ID dan Secret Key BPJS terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (bpjsResolvedPath.contains("{")) {
            Toast.makeText(context, "Lengkapi semua parameter wajib di tab Params", Toast.LENGTH_SHORT).show()
            bpjsSection = HealthSectionTab.PARAMS
            return
        }
        if (ep.method in setOf("POST", "PUT", "DELETE") && bpjsBodyText.isNotBlank()) {
            val (valid, err) = HealthCatalogHelper.isValidJson(bpjsBodyText)
            if (!valid) {
                Toast.makeText(context, "JSON Body tidak valid: ${err.orEmpty()}", Toast.LENGTH_SHORT).show()
                bpjsSection = HealthSectionTab.BODY
                return
            }
        }
        bpjsSending = true
        scope.launch {
            val freshTs = BpjsCrypto.generateTimestampSeconds()
            bpjsTimestamp = freshTs
            val bodyToSend = if (ep.method == "GET") null else bpjsBodyText.takeIf { it.isNotBlank() }
            val resp = repository.executeBpjsRequest(
                creds = bpjsCreds,
                fullUrl = bpjsFullUrl,
                method = ep.method,
                contentType = ep.contentType,
                bodyJson = bodyToSend,
                overrideConsId = bpjsOverrideConsId.takeIf { it.isNotBlank() },
                overrideUserKey = bpjsOverrideUserKey.takeIf { it.isNotBlank() },
                overrideTimestamp = freshTs,
            )
            bpjsResponse = resp
            bpjsSection = HealthSectionTab.RESPONSE
            appLogger.log(
                "BPJS",
                "REQUEST",
                "${ep.method} ${ep.pathTemplate} → HTTP ${resp.statusCode} (${resp.latencyMs} ms, ${resp.decryptStatus})",
                if (resp.statusCode in 200..299 && resp.decryptStatus != "decrypt-failed") LogLevel.INFO else LogLevel.WARNING,
            )
            bpjsSending = false
        }
    }

    fun sendCustomRequest() {
        val url = customUrl.trim()
        if (url.isBlank() || customSending) return
        customSending = true
        scope.launch {
            val resp = repository.executeCustomRequest(
                fullUrl = url,
                method = customMethod,
                bodyJson = if (customMethod == "GET") null else customBody.takeIf { it.isNotBlank() },
            )
            customResponse = resp
            customSending = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        CompactTopAppBar(
            title = {
                Text(
                    text = "SATUSEHAT & JKN",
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
                FilterChip(
                    selected = isProduction,
                    onClick = { isProduction = !isProduction },
                    label = {
                        Text(
                            text = if (isProduction) "Prod" else if (provider == HealthProviderTab.BPJS) "Dev" else "Staging",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    },
                    modifier = Modifier
                        .height(30.dp)
                        .padding(end = 2.dp),
                )
                IconButton(
                    onClick = { showCredsDialog = true },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = "Kredensial API",
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )

        // Provider switcher
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                HealthProviderTab.entries.forEachIndexed { idx, tab ->
                    SegmentedButton(
                        selected = provider == tab,
                        onClick = { provider = tab },
                        shape = SegmentedButtonDefaults.itemShape(idx, HealthProviderTab.entries.size),
                        label = { Text(tab.label, maxLines = 1) },
                    )
                }
            }
        }

        if (isLoadingCatalog && provider != HealthProviderTab.CUSTOM) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Memuat katalog endpoint...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            // Scrollable workspace
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (provider) {
                    HealthProviderTab.SATUSEHAT -> SatuSehatWorkspace(
                        ssCreds = ssCreds,
                        isProduction = isProduction,
                        searchQuery = ssSearchQuery,
                        onSearchQueryChange = { ssSearchQuery = it },
                        searchResults = ssSearchResults,
                        selectedResource = selectedResource,
                        selectedOp = selectedOp,
                        resourceCount = resourceGroups.sumOf { it.items.size },
                        opCount = resourceOps.size,
                        sessionVarCount = effectiveSessionVars().size,
                        activeSection = ssSection,
                        onSectionChange = { ssSection = it },
                        resolvedRelative = ssResolvedRelative,
                        fullUrl = ssFullUrl,
                        pathVars = ssPathVars,
                        queryRows = ssQueryRows,
                        bodyText = ssBodyText,
                        onBodyChange = { ssBodyText = it },
                        quickMode = ssBodyQuickMode,
                        onQuickModeChange = { ssBodyQuickMode = it },
                        response = ssResponse,
                        fetchingToken = ssFetchingToken,
                        sessionVars = effectiveSessionVars(),
                        onPickResource = { showFhirResourceSheet = true },
                        onPickOp = { showFhirOpSheet = true },
                        onSelectSearchOp = {
                            selectSatuSehatOp(it)
                            ssSearchQuery = ""
                        },
                        onFetchToken = { fetchSatuSehatToken(switchToResponse = true) },
                        onOpenVars = { showVarsDialog = true },
                        onOpenCreds = { showCredsDialog = true },
                        onCopyUrl = {
                            if (ssFullUrl.isNotBlank()) {
                                clipboard.setText(AnnotatedString(ssFullUrl))
                                Toast.makeText(context, "URL disalin", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onFillBodyVars = {
                            ssBodyText = HealthCatalogHelper.resolveVariables(ssBodyText, effectiveSessionVars())
                        },
                        onFormatBody = {
                            ssBodyText = HealthResponseParser.prettyPrintJson(ssBodyText)
                        },
                        onResetBody = {
                            selectedOp?.let {
                                ssBodyText = HealthCatalogHelper.resolveVariables(it.bodyTemplate, effectiveSessionVars())
                            }
                        },
                        onUseResponseVar = { key, value -> saveCapturedVar(key, value) },
                    )

                    HealthProviderTab.BPJS -> BpjsWorkspace(
                        bpjsCreds = bpjsCreds,
                        isProduction = isProduction,
                        selectedModule = selectedModule,
                        selectedEndpoint = selectedBpjsEndpoint,
                        moduleEndpointCount = moduleEndpoints.size,
                        totalEndpointCount = bpjsCatalog.endpoints.size,
                        activeSection = bpjsSection,
                        onSectionChange = { bpjsSection = it },
                        resolvedPath = bpjsResolvedPath,
                        fullUrl = bpjsFullUrl,
                        paramValues = bpjsParamValues,
                        overrideConsId = bpjsOverrideConsId,
                        onOverrideConsIdChange = { bpjsOverrideConsId = it },
                        overrideUserKey = bpjsOverrideUserKey,
                        onOverrideUserKeyChange = { bpjsOverrideUserKey = it },
                        timestamp = bpjsTimestamp,
                        onRefreshTimestamp = { bpjsTimestamp = BpjsCrypto.generateTimestampSeconds() },
                        bodyText = bpjsBodyText,
                        onBodyChange = { bpjsBodyText = it },
                        response = bpjsResponse,
                        onPickModule = { showBpjsModuleSheet = true },
                        onPickEndpoint = {
                            bpjsEndpointSheetGlobal = false
                            showBpjsEndpointSheet = true
                        },
                        onGlobalSearch = {
                            bpjsEndpointSheetGlobal = true
                            showBpjsEndpointSheet = true
                        },
                        onOpenCreds = { showCredsDialog = true },
                        onCopyUrl = {
                            if (bpjsFullUrl.isNotBlank()) {
                                clipboard.setText(AnnotatedString(bpjsFullUrl))
                                Toast.makeText(context, "URL VClaim disalin", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onFormatBody = {
                            bpjsBodyText = HealthResponseParser.prettyPrintJson(bpjsBodyText)
                        },
                        onResetBody = {
                            selectedBpjsEndpoint?.let { ep ->
                                bpjsBodyText = HealthCatalogHelper.buildBpjsBodyWithDefaults(
                                    bodyTemplate = ep.bodyTemplate,
                                    moduleId = ep.moduleId,
                                    kodePpk = bpjsCreds.kodePpk,
                                    userWs = bpjsCreds.userWs,
                                )
                            }
                        },
                    )

                    HealthProviderTab.CUSTOM -> CustomEndpointWorkspace(
                        method = customMethod,
                        onMethodChange = { customMethod = it },
                        url = customUrl,
                        onUrlChange = { customUrl = it },
                        body = customBody,
                        onBodyChange = { customBody = it },
                        sending = customSending,
                        response = customResponse,
                        onSend = { sendCustomRequest() },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Sticky bottom CTA for SATUSEHAT & BPJS
            if (provider != HealthProviderTab.CUSTOM) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val isBusy = if (provider == HealthProviderTab.SATUSEHAT) (ssSending || ssFetchingToken) else bpjsSending
                        val label = when {
                            provider == HealthProviderTab.SATUSEHAT && selectedOp?.isAuthEndpoint == true -> "Generate OAuth2 Token"
                            provider == HealthProviderTab.SATUSEHAT -> "Send FHIR Request"
                            else -> "Send VClaim Request"
                        }
                        val canSend = when (provider) {
                            HealthProviderTab.SATUSEHAT -> selectedOp != null && selectedOp?.isExampleOnly == false && !isBusy
                            HealthProviderTab.BPJS -> selectedBpjsEndpoint != null && !isBusy
                            else -> false
                        }
                        Button(
                            onClick = {
                                if (provider == HealthProviderTab.SATUSEHAT) sendSatuSehatRequest() else sendBpjsRequest()
                            },
                            enabled = canSend,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Mengirim...")
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(label, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom sheets & dialogs
    if (showFhirResourceSheet) {
        FhirResourcePickerSheet(
            groups = resourceGroups,
            selectedResource = selectedResource,
            onSelect = { resName ->
                val firstOp = ssOperations.firstOrNull { it.resource == resName }
                if (firstOp != null) selectSatuSehatOp(firstOp)
            },
            onDismiss = { showFhirResourceSheet = false },
        )
    }

    if (showFhirOpSheet) {
        FhirOperationPickerSheet(
            resourceName = selectedResource,
            operations = resourceOps,
            selectedOpId = selectedOp?.id,
            onSelect = { selectSatuSehatOp(it) },
            onDismiss = { showFhirOpSheet = false },
        )
    }

    if (showBpjsModuleSheet) {
        BpjsModulePickerSheet(
            modules = bpjsCatalog.modules,
            selectedModuleId = selectedModuleId,
            onSelect = { mod ->
                val first = bpjsCatalog.endpoints.firstOrNull { it.moduleId == mod.id }
                if (first != null) selectBpjsEndpoint(first) else selectedModuleId = mod.id
            },
            onDismiss = { showBpjsModuleSheet = false },
        )
    }

    if (showBpjsEndpointSheet) {
        val list = if (bpjsEndpointSheetGlobal) bpjsCatalog.endpoints else moduleEndpoints
        val title = if (bpjsEndpointSheetGlobal) {
            "Cari Semua Endpoint BPJS"
        } else {
            "Endpoint ${selectedModule?.name ?: "VClaim"}"
        }
        BpjsEndpointPickerSheet(
            title = title,
            endpoints = list,
            selectedEndpointId = selectedBpjsEndpoint?.id,
            showGroupTag = bpjsEndpointSheetGlobal,
            onSelect = { selectBpjsEndpoint(it) },
            onDismiss = { showBpjsEndpointSheet = false },
        )
    }

    if (showVarsDialog) {
        SessionVarsDialog(
            currentVars = sessionVars.toMap(),
            onSave = { updated ->
                val removed = sessionVars.keys - updated.keys
                removed.forEach { k ->
                    sessionVars.remove(k)
                    credentialsStore.saveSessionVar(k, "")
                }
                updated.forEach { (k, v) ->
                    val trimmed = v.trim()
                    if (trimmed.isEmpty()) {
                        sessionVars.remove(k)
                    } else {
                        sessionVars[k] = trimmed
                    }
                    credentialsStore.saveSessionVar(k, trimmed)
                }
                updated["Org_id"]?.trim()?.takeIf { it.isNotEmpty() }?.let { org ->
                    ssCreds = ssCreds.copy(organizationId = org)
                    credentialsStore.saveSatuSehat(ssCreds)
                }
                showVarsDialog = false
                Toast.makeText(context, "Variabel sesi disimpan", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showVarsDialog = false },
        )
    }

    if (showCredsDialog) {
        val platformForDialog = if (provider == HealthProviderTab.BPJS) "BPJS" else "SATUSEHAT"
        CredentialsDialog(
            platform = platformForDialog,
            isProduction = isProduction,
            ssCreds = ssCreds,
            bpjsCreds = bpjsCreds,
            onSaveSatuSehat = { updated ->
                val credsChanged = updated.clientId.trim() != ssCreds.clientId.trim() ||
                    updated.clientSecret.trim() != ssCreds.clientSecret.trim() ||
                    updated.authUrl.trim() != ssCreds.authUrl.trim()
                val finalCreds = if (credsChanged) {
                    updated.copy(accessToken = "", tokenExpiresAt = 0L)
                } else {
                    updated
                }
                ssCreds = finalCreds
                credentialsStore.saveSatuSehat(finalCreds)
                if (finalCreds.organizationId.isNotBlank()) {
                    sessionVars["Org_id"] = finalCreds.organizationId.trim()
                    credentialsStore.saveSessionVar("Org_id", finalCreds.organizationId.trim())
                }
                showCredsDialog = false
                Toast.makeText(context, "Kredensial SATUSEHAT disimpan", Toast.LENGTH_SHORT).show()
            },
            onSaveBpjs = { updated ->
                bpjsCreds = updated
                credentialsStore.saveBpjs(updated)
                showCredsDialog = false
                Toast.makeText(context, "Kredensial BPJS disimpan", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showCredsDialog = false },
        )
    }
}

@Composable
private fun SatuSehatWorkspace(
    ssCreds: SatuSehatCredentials,
    isProduction: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchResults: List<FhirOperation>,
    selectedResource: String,
    selectedOp: FhirOperation?,
    resourceCount: Int,
    opCount: Int,
    sessionVarCount: Int,
    activeSection: HealthSectionTab,
    onSectionChange: (HealthSectionTab) -> Unit,
    resolvedRelative: String,
    fullUrl: String,
    pathVars: MutableMap<String, String>,
    queryRows: MutableList<FhirQueryRow>,
    bodyText: String,
    onBodyChange: (String) -> Unit,
    quickMode: Boolean,
    onQuickModeChange: (Boolean) -> Unit,
    response: HealthApiResponse?,
    fetchingToken: Boolean,
    sessionVars: Map<String, String>,
    onPickResource: () -> Unit,
    onPickOp: () -> Unit,
    onSelectSearchOp: (FhirOperation) -> Unit,
    onFetchToken: () -> Unit,
    onOpenVars: () -> Unit,
    onOpenCreds: () -> Unit,
    onCopyUrl: () -> Unit,
    onFillBodyVars: () -> Unit,
    onFormatBody: () -> Unit,
    onResetBody: () -> Unit,
    onUseResponseVar: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val semantic = WorkBenchColors
    val now = System.currentTimeMillis()
    val hasToken = ssCreds.accessToken.isNotBlank()
    val isExpired = hasToken && ssCreds.tokenExpiresAt in 1L..now
    val remainingMin = if (hasToken && ssCreds.tokenExpiresAt > now) {
        ((ssCreds.tokenExpiresAt - now) / 60_000L).coerceAtLeast(1L)
    } else {
        null
    }

    // Search bar with live dropdown results
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HealthSearchField(
            query = searchQuery,
            onQueryChange = onSearchQueryChange,
            placeholder = "Cari endpoint SATUSEHAT (Patient, NIK, Encounter...)",
            modifier = Modifier.fillMaxWidth(),
        )
        if (searchResults.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    searchResults.forEachIndexed { idx, op ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSearchOp(op) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MethodBadge(op.method)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${op.resource} · ${op.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (op.pathTemplate.isNotBlank()) {
                                    Text(
                                        text = op.pathTemplate,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (idx < searchResults.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }

    // Action row & OAuth2 status pill
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onFetchToken,
            enabled = !fetchingToken,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (hasToken) "Refresh Token" else "Ambil Token",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        OutlinedButton(
            onClick = onOpenVars,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Variabel ($sessionVarCount)",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        OutlinedButton(
            onClick = onOpenCreds,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Keys", style = MaterialTheme.typography.labelMedium)
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = when {
            hasToken && !isExpired -> semantic.successContainer
            isExpired -> semantic.warningContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (hasToken && !isExpired) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = when {
                    hasToken && !isExpired -> semantic.onSuccessContainer
                    isExpired -> semantic.onWarningContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(16.dp),
            )
            val envName = if (isProduction) "Production" else "Staging"
            Text(
                text = when {
                    hasToken && !isExpired && remainingMin != null -> "Token $envName aktif (~$remainingMin mnt)"
                    hasToken && !isExpired -> "Token $envName aktif"
                    isExpired -> "Token $envName kedaluwarsa — akan auto-refresh saat kirim"
                    ssCreds.clientId.isBlank() -> "Kredensial $envName belum diatur — tekan Keys"
                    else -> "Belum ada token $envName — otomatis diambil saat kirim"
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = when {
                    hasToken && !isExpired -> semantic.onSuccessContainer
                    isExpired -> semantic.onWarningContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }

    // Resource + Operation picker card
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PickerSelectorRow(
                label = "Resource FHIR ($resourceCount)",
                value = selectedResource.ifBlank { "Pilih resource..." },
                leading = null,
                onClick = onPickResource,
            )
            PickerSelectorRow(
                label = "Operasi ($opCount)",
                value = selectedOp?.name ?: "Pilih operasi...",
                leading = selectedOp?.let { { MethodBadge(it.method) } },
                onClick = onPickOp,
            )
            if (selectedOp != null && !selectedOp.isExampleOnly) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (selectedOp.isAuthEndpoint) fullUrl else resolvedRelative.ifBlank { selectedOp.pathTemplate },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onCopyUrl, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Salin URL",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // 4-Tab section switcher
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        HealthSectionTab.entries.forEachIndexed { idx, tab ->
            SegmentedButton(
                selected = activeSection == tab,
                onClick = { onSectionChange(tab) },
                shape = SegmentedButtonDefaults.itemShape(idx, HealthSectionTab.entries.size),
                label = {
                    val text = if (tab == HealthSectionTab.RESPONSE && response != null) {
                        "Res ${response.statusCode}"
                    } else {
                        tab.label
                    }
                    Text(text, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                },
            )
        }
    }

    when (activeSection) {
        HealthSectionTab.PARAMS -> {
            val op = selectedOp
            if (op == null) {
                EmptyHintCard("Pilih resource dan operasi FHIR terlebih dahulu.")
            } else {
                // Quick-fill template variables if present
                if (op.templateVars.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Variabel Sesi yang Dipakai",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                op.templateVars.forEach { v ->
                                    val filled = !sessionVars[v].isNullOrBlank()
                                    FilterChip(
                                        selected = filled,
                                        onClick = onOpenVars,
                                        label = {
                                            Text(
                                                text = if (filled) "$v ✓" else "{{$v}}",
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Path variables
                if (op.pathVars.isNotEmpty()) {
                    SectionCardTitle("Path Variables")
                    op.pathVars.forEach { pv ->
                        HealthCompactTextField(
                            value = pathVars[pv.key].orEmpty(),
                            onValueChange = { pathVars[pv.key] = it },
                            label = ":${pv.key}",
                            supportingText = pv.description.takeIf { it.isNotBlank() },
                            isMonospace = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Query parameters
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionCardTitle("Query Parameters (${queryRows.size})")
                    TextButton(
                        onClick = {
                            queryRows.add(
                                FhirQueryRow(
                                    id = UUID.randomUUID().toString(),
                                    key = "",
                                    value = "",
                                    isCustom = true,
                                    enabled = true,
                                ),
                            )
                        },
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Tambah Parameter")
                    }
                }

                if (queryRows.isEmpty() && op.pathVars.isEmpty()) {
                    EmptyHintCard("Endpoint ini tidak membutuhkan parameter tambahan.")
                } else {
                    queryRows.forEachIndexed { index, row ->
                        FhirQueryRowEditor(
                            row = row,
                            onChange = { updated -> queryRows[index] = updated },
                            onDelete = { queryRows.removeAt(index) },
                            onPickDate = {
                                openDatePickerDialog(context, row.value) { picked ->
                                    queryRows[index] = row.copy(value = picked)
                                }
                            },
                        )
                    }
                }
            }
        }

        HealthSectionTab.HEADERS -> {
            val m = selectedOp?.method ?: "GET"
            val ct = if (m == "PATCH") "application/json-patch+json" else "application/fhir+json"
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeaderInfoRow("Base URL", ssCreds.baseUrl)
                    HeaderInfoRow("Auth URL", ssCreds.authUrl)
                    HeaderInfoRow("Accept", "application/fhir+json")
                    HeaderInfoRow("Content-Type", ct)
                    HeaderInfoRow(
                        "Authorization",
                        if (ssCreds.accessToken.isNotBlank()) "Bearer ${ssCreds.accessToken.take(22)}..." else "(Belum ada token)",
                    )
                    HeaderInfoRow("Organization ID", ssCreds.organizationId.ifBlank { "(belum diisi)" })
                }
            }
        }

        HealthSectionTab.BODY -> {
            val op = selectedOp
            if (op?.isExampleOnly == true) {
                EmptyHintCard("Entri ini hanya contoh dokumentasi (tidak ada request body).")
            } else if (op != null && op.method == "GET" && bodyText.isBlank()) {
                EmptyHintCard("Operasi GET tidak memerlukan request body.")
            } else {
                val quickFields = remember(bodyText) {
                    HealthCatalogHelper.extractQuickBodyFields(bodyText)
                }
                val (validJson, jsonErr) = remember(bodyText) {
                    if (bodyText.isBlank()) true to null else HealthCatalogHelper.isValidJson(bodyText)
                }

                // Form Cepat | JSON Body toggle
                if (quickFields.isNotEmpty() || quickMode) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = quickMode,
                            onClick = { onQuickModeChange(true) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            label = { Text("Form Cepat") },
                        )
                        SegmentedButton(
                            selected = !quickMode,
                            onClick = { onQuickModeChange(false) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            label = { Text("JSON Body") },
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = onFillBodyVars,
                        label = { Text("Isi Variabel") },
                        leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = onFormatBody,
                        label = { Text("Rapikan JSON") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = onResetBody,
                        label = { Text("Reset") },
                        leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }

                if (!validJson && jsonErr != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "JSON belum valid: $jsonErr",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                if (quickMode && quickFields.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickFields.forEach { field ->
                            when (field.inputType) {
                                "select" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = field.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        field.options.forEachIndexed { idx, opt ->
                                            SegmentedButton(
                                                selected = field.value.equals(opt, ignoreCase = true),
                                                onClick = {
                                                    onBodyChange(HealthCatalogHelper.updateJsonAtPath(bodyText, field.path, opt))
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(idx, field.options.size),
                                                label = { Text(opt.replaceFirstChar { it.uppercase() }) },
                                            )
                                        }
                                    }
                                }
                                "date" -> HealthCompactTextField(
                                    value = field.value,
                                    onValueChange = {
                                        onBodyChange(HealthCatalogHelper.updateJsonAtPath(bodyText, field.path, it))
                                    },
                                    label = field.label,
                                    placeholder = "yyyy-MM-dd",
                                    isMonospace = true,
                                    trailingContent = {
                                        IconButton(onClick = {
                                            openDatePickerDialog(context, field.value) { picked ->
                                                onBodyChange(HealthCatalogHelper.updateJsonAtPath(bodyText, field.path, picked))
                                            }
                                        }) {
                                            Icon(Icons.Outlined.CalendarMonth, contentDescription = "Pilih tanggal", modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                else -> HealthCompactTextField(
                                    value = field.value,
                                    onValueChange = {
                                        onBodyChange(HealthCatalogHelper.updateJsonAtPath(bodyText, field.path, it))
                                    },
                                    label = field.label,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                } else {
                    HealthCompactTextField(
                        value = bodyText,
                        onValueChange = onBodyChange,
                        label = "JSON Payload",
                        isMonospace = true,
                        singleLine = false,
                        minLines = 10,
                        maxLines = 20,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        HealthSectionTab.RESPONSE -> {
            if (response == null) {
                EmptyHintCard("Belum ada respons. Tekan tombol kirim di bawah untuk memanggil SATUSEHAT.")
            } else {
                HealthResponseViewer(
                    response = response,
                    platform = "SATUSEHAT",
                    onUseVariable = onUseResponseVar,
                )
            }
        }
    }
}

@Composable
private fun FhirQueryRowEditor(
    row: FhirQueryRow,
    onChange: (FhirQueryRow) -> Unit,
    onDelete: () -> Unit,
    onPickDate: () -> Unit,
) {
    var prefixMenuExpanded by remember { mutableStateOf(false) }
    val isIdentifier = row.systemPrefix.isNotBlank() || row.key.equals("identifier", ignoreCase = true)
    val isGender = row.key.equals("gender", ignoreCase = true)
    val isDate = row.key.contains("date", true) || row.key.contains("birthdate", true) || row.key.contains("tgl", true)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Checkbox(
                    checked = row.enabled,
                    onCheckedChange = { onChange(row.copy(enabled = it)) },
                )
                if (row.isCustom) {
                    HealthCompactTextField(
                        value = row.key,
                        onValueChange = { onChange(row.copy(key = it)) },
                        label = "Key",
                        isMonospace = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        text = row.key,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.isCustom) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Hapus",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (isIdentifier) {
                val activeLabel = HealthCatalogHelper.IDENTIFIER_PREFIX_OPTIONS
                    .firstOrNull { it.second == row.systemPrefix }?.first ?: "Prefix"
                Box {
                    FilterChip(
                        selected = row.systemPrefix.isNotBlank(),
                        onClick = { prefixMenuExpanded = true },
                        label = { Text("Sistem: $activeLabel") },
                        trailingIcon = { Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    DropdownMenu(
                        expanded = prefixMenuExpanded,
                        onDismissRequest = { prefixMenuExpanded = false },
                    ) {
                        HealthCatalogHelper.IDENTIFIER_PREFIX_OPTIONS.forEach { (label, prefix) ->
                            DropdownMenuItem(
                                text = { Text("$label ($prefix)") },
                                onClick = {
                                    onChange(row.copy(systemPrefix = prefix))
                                    prefixMenuExpanded = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Tanpa Prefix") },
                            onClick = {
                                onChange(row.copy(systemPrefix = ""))
                                prefixMenuExpanded = false
                            },
                        )
                    }
                }
            }

            if (isGender) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("male" to "Male", "female" to "Female").forEachIndexed { idx, (value, label) ->
                        SegmentedButton(
                            selected = row.value.equals(value, ignoreCase = true),
                            onClick = { onChange(row.copy(value = value)) },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                            label = { Text(label) },
                        )
                    }
                }
            } else {
                HealthCompactTextField(
                    value = row.value,
                    onValueChange = { onChange(row.copy(value = it)) },
                    label = if (isIdentifier) "Nilai Identifier" else "Nilai",
                    isMonospace = isIdentifier || isDate,
                    trailingContent = if (isDate) {
                        {
                            IconButton(onClick = onPickDate) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = "Pilih tanggal", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BpjsWorkspace(
    bpjsCreds: BpjsCredentials,
    isProduction: Boolean,
    selectedModule: BpjsModuleDef?,
    selectedEndpoint: BpjsEndpointDef?,
    moduleEndpointCount: Int,
    totalEndpointCount: Int,
    activeSection: HealthSectionTab,
    onSectionChange: (HealthSectionTab) -> Unit,
    resolvedPath: String,
    fullUrl: String,
    paramValues: MutableMap<String, String>,
    overrideConsId: String,
    onOverrideConsIdChange: (String) -> Unit,
    overrideUserKey: String,
    onOverrideUserKeyChange: (String) -> Unit,
    timestamp: String,
    onRefreshTimestamp: () -> Unit,
    bodyText: String,
    onBodyChange: (String) -> Unit,
    response: HealthApiResponse?,
    onPickModule: () -> Unit,
    onPickEndpoint: () -> Unit,
    onGlobalSearch: () -> Unit,
    onOpenCreds: () -> Unit,
    onCopyUrl: () -> Unit,
    onFormatBody: () -> Unit,
    onResetBody: () -> Unit,
) {
    val context = LocalContext.current
    val semantic = WorkBenchColors

    // Module + Endpoint Selector Card
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PickerSelectorRow(
                        label = "Modul BPJS VClaim",
                        value = selectedModule?.let { "${it.name} (${it.endpointCount})" } ?: "Pilih modul...",
                        leading = selectedModule?.let { mod ->
                            {
                                Icon(
                                    imageVector = bpjsModuleIcon(mod.icon),
                                    contentDescription = null,
                                    tint = semantic.tileTealFg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        onClick = onPickModule,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.clickable(onClick = onGlobalSearch),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ManageSearch,
                            contentDescription = "Cari semua $totalEndpointCount endpoint",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "$totalEndpointCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            PickerSelectorRow(
                label = "Endpoint ($moduleEndpointCount)",
                value = selectedEndpoint?.title ?: "Pilih endpoint...",
                leading = selectedEndpoint?.let { { MethodBadge(it.method) } },
                onClick = onPickEndpoint,
            )

            if (!selectedEndpoint?.description.isNullOrBlank()) {
                Text(
                    text = selectedEndpoint?.description.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (fullUrl.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = fullUrl,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onCopyUrl, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Salin URL",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Credentials quick warning
    if (bpjsCreds.consId.isBlank() || bpjsCreds.secretKey.isBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = semantic.warningContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenCreds),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    tint = semantic.onWarningContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Cons ID / Secret Key BPJS (${if (isProduction) "Prod" else "Dev"}) belum diisi — ketuk untuk mengatur",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = semantic.onWarningContainer,
                )
            }
        }
    }

    // 4-Tab section switcher
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        HealthSectionTab.entries.forEachIndexed { idx, tab ->
            SegmentedButton(
                selected = activeSection == tab,
                onClick = { onSectionChange(tab) },
                shape = SegmentedButtonDefaults.itemShape(idx, HealthSectionTab.entries.size),
                label = {
                    val text = if (tab == HealthSectionTab.RESPONSE && response != null) {
                        "Res ${response.statusCode}"
                    } else {
                        tab.label
                    }
                    Text(text, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                },
            )
        }
    }

    when (activeSection) {
        HealthSectionTab.PARAMS -> {
            val ep = selectedEndpoint
            if (ep == null || ep.params.isEmpty()) {
                EmptyHintCard("Endpoint ini tidak membutuhkan parameter URL.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ep.params.forEach { param ->
                        val valStr = paramValues[param.key].orEmpty()
                        val displayLabel = if (param.required) "${param.label} *" else param.label
                        when {
                            param.kind == "select" && param.options.isNotEmpty() -> {
                                var expanded by remember(ep.id, param.key) { mutableStateOf(false) }
                                val selectedOpt = param.options.firstOrNull { it.value == valStr }
                                ExposedDropdownMenuBox(
                                    expanded = expanded,
                                    onExpandedChange = { expanded = !expanded },
                                ) {
                                    HealthCompactTextField(
                                        value = selectedOpt?.let { "${it.value} — ${it.label}" } ?: valStr,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = displayLabel,
                                        trailingContent = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expanded,
                                        onDismissRequest = { expanded = false },
                                    ) {
                                        param.options.forEach { opt ->
                                            DropdownMenuItem(
                                                text = { Text("${opt.value} — ${opt.label}") },
                                                onClick = {
                                                    paramValues[param.key] = opt.value
                                                    expanded = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            param.kind == "date" -> {
                                HealthCompactTextField(
                                    value = valStr,
                                    onValueChange = { paramValues[param.key] = it },
                                    label = displayLabel,
                                    placeholder = param.placeholder.ifBlank { "yyyy-MM-dd" },
                                    isMonospace = true,
                                    trailingContent = {
                                        IconButton(onClick = {
                                            openDatePickerDialog(context, valStr) { picked ->
                                                paramValues[param.key] = picked
                                            }
                                        }) {
                                            Icon(Icons.Outlined.CalendarMonth, contentDescription = "Pilih tanggal", modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            else -> {
                                val isPpk = param.key.equals("kodePpk", true) ||
                                    param.key.equals("kdPpk", true) ||
                                    param.key.equals("ppkPelayanan", true)
                                val showPpkButton = isPpk && bpjsCreds.kodePpk.isNotBlank()
                                HealthCompactTextField(
                                    value = valStr,
                                    onValueChange = { paramValues[param.key] = it },
                                    label = displayLabel,
                                    placeholder = param.placeholder,
                                    isMonospace = true,
                                    fieldHeight = if (showPpkButton) 44.dp else 40.dp,
                                    trailingContent = if (showPpkButton) {
                                        {
                                            TextButton(
                                                onClick = { paramValues[param.key] = bpjsCreds.kodePpk },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            ) {
                                                Text("PPK", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Path hasil: $resolvedPath",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }

        HealthSectionTab.HEADERS -> {
            val effConsId = overrideConsId.ifBlank { bpjsCreds.consId }
            val effUserKey = overrideUserKey.ifBlank { bpjsCreds.userKey }
            val signaturePreview = remember(effConsId, bpjsCreds.secretKey, timestamp) {
                if (effConsId.isNotBlank() && bpjsCreds.secretKey.isNotBlank()) {
                    runCatching { BpjsCrypto.generateSignature(effConsId, bpjsCreds.secretKey, timestamp) }
                        .getOrDefault("(gagal menghitung)")
                } else {
                    "(isi Cons ID & Secret Key)"
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantic.tileTealBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Auto LZ-String + AES-256-CBC Dekripsi aktif untuk semua respons BPJS VClaim.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = semantic.tileTealFg,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                HealthCompactTextField(
                    value = overrideConsId,
                    onValueChange = onOverrideConsIdChange,
                    label = "X-cons-id (opsional override)",
                    placeholder = bpjsCreds.consId.ifBlank { "Dari Keys" },
                    isMonospace = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                HealthCompactTextField(
                    value = timestamp,
                    onValueChange = {},
                    readOnly = true,
                    label = "X-timestamp (epoch detik)",
                    isMonospace = true,
                    trailingContent = {
                        IconButton(onClick = onRefreshTimestamp) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Perbarui timestamp", modifier = Modifier.size(18.dp))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                HealthCompactTextField(
                    value = overrideUserKey,
                    onValueChange = onOverrideUserKeyChange,
                    label = "user_key (opsional override)",
                    placeholder = if (effUserKey.isNotBlank()) "Tersimpan (${effUserKey.take(6)}...)" else "Dari Keys",
                    isMonospace = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HeaderInfoRow("X-signature (HMAC)", signaturePreview)
                        HeaderInfoRow("Content-Type", selectedEndpoint?.contentType ?: "application/json; charset=utf-8")
                        HeaderInfoRow("Default kode_ppk", bpjsCreds.kodePpk.ifBlank { "-" })
                        HeaderInfoRow("Default user_ws", bpjsCreds.userWs.ifBlank { "-" })
                    }
                }
            }
        }

        HealthSectionTab.BODY -> {
            val ep = selectedEndpoint
            if (ep == null || ep.method == "GET") {
                EmptyHintCard("Endpoint GET tidak membutuhkan JSON request body.")
            } else {
                val (validJson, jsonErr) = remember(bodyText) {
                    HealthCatalogHelper.isValidJson(bodyText)
                }
                if (ep.bodyNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = ep.bodyNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = onFormatBody,
                        label = { Text("Format JSON") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = onResetBody,
                        label = { Text("Reset Template") },
                        leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                if (!validJson && jsonErr != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "JSON tidak valid: $jsonErr",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                HealthCompactTextField(
                    value = bodyText,
                    onValueChange = onBodyChange,
                    label = "JSON Body (${ep.method})",
                    isMonospace = true,
                    singleLine = false,
                    minLines = 10,
                    maxLines = 22,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        HealthSectionTab.RESPONSE -> {
            if (response == null) {
                EmptyHintCard("Belum ada respons VClaim. Tekan Send VClaim Request di bawah.")
            } else {
                HealthResponseViewer(
                    response = response,
                    platform = "BPJS",
                )
            }
        }
    }
}

@Composable
private fun CustomEndpointWorkspace(
    method: String,
    onMethodChange: (String) -> Unit,
    url: String,
    onUrlChange: (String) -> Unit,
    body: String,
    onBodyChange: (String) -> Unit,
    sending: Boolean,
    response: HealthApiResponse?,
    onSend: () -> Unit,
) {
    val methods = listOf("GET", "POST", "PUT", "DELETE")
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        methods.forEachIndexed { idx, m ->
            SegmentedButton(
                selected = method == m,
                onClick = { onMethodChange(m) },
                shape = SegmentedButtonDefaults.itemShape(idx, methods.size),
                label = { Text(m) },
            )
        }
    }
    HealthCompactTextField(
        value = url,
        onValueChange = onUrlChange,
        label = "URL Endpoint",
        placeholder = "https://...",
        isMonospace = true,
        keyboardType = KeyboardType.Uri,
        modifier = Modifier.fillMaxWidth(),
    )
    if (method != "GET") {
        HealthCompactTextField(
            value = body,
            onValueChange = onBodyChange,
            label = "JSON Body (opsional)",
            isMonospace = true,
            singleLine = false,
            minLines = 5,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Button(
        onClick = onSend,
        enabled = url.isNotBlank() && !sending,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp),
    ) {
        if (sending) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Mengirim...")
        } else {
            Text("Send Request", fontWeight = FontWeight.SemiBold)
        }
    }
    if (response != null) {
        HealthResponseViewer(response = response, platform = "CUSTOM")
    }
}

@Composable
private fun PickerSelectorRow(
    label: String,
    value: String,
    leading: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            leading?.invoke()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionCardTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun HeaderInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun EmptyHintCard(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun CredentialsDialog(
    platform: String,
    isProduction: Boolean,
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
    val envLabel = if (isProduction) "Production" else if (platform == "BPJS") "Development" else "Staging"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kredensial $platform ($envLabel)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Disimpan aman di Android EncryptedSharedPreferences (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (platform == "SATUSEHAT") {
                    HealthCompactTextField(
                        value = ssState.baseUrl,
                        onValueChange = { ssState = ssState.copy(baseUrl = it) },
                        label = "Base URL FHIR",
                        isMonospace = true,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = ssState.authUrl,
                        onValueChange = { ssState = ssState.copy(authUrl = it) },
                        label = "Auth URL OAuth2",
                        isMonospace = true,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = ssState.organizationId,
                        onValueChange = { ssState = ssState.copy(organizationId = it) },
                        label = "Organization ID",
                        isMonospace = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = ssState.clientId,
                        onValueChange = { ssState = ssState.copy(clientId = it) },
                        label = "Client ID",
                        isMonospace = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = ssState.clientSecret,
                        onValueChange = { ssState = ssState.copy(clientSecret = it) },
                        label = "Client Secret",
                        isMonospace = true,
                        keyboardType = KeyboardType.Password,
                        visualTransformation = secretTransform,
                        trailingContent = {
                            IconButton(onClick = { showSecrets = !showSecrets }) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showSecrets) "Sembunyikan" else "Tampilkan",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    HealthCompactTextField(
                        value = bpjsState.baseUrl,
                        onValueChange = { bpjsState = bpjsState.copy(baseUrl = it) },
                        label = "Base URL VClaim",
                        isMonospace = true,
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = bpjsState.consId,
                        onValueChange = { bpjsState = bpjsState.copy(consId = it) },
                        label = "Cons ID",
                        isMonospace = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = bpjsState.secretKey,
                        onValueChange = { bpjsState = bpjsState.copy(secretKey = it) },
                        label = "Secret Key",
                        isMonospace = true,
                        keyboardType = KeyboardType.Password,
                        visualTransformation = secretTransform,
                        trailingContent = {
                            IconButton(onClick = { showSecrets = !showSecrets }) {
                                Icon(
                                    imageVector = if (showSecrets) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showSecrets) "Sembunyikan" else "Tampilkan",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = bpjsState.userKey,
                        onValueChange = { bpjsState = bpjsState.copy(userKey = it) },
                        label = "User Key",
                        isMonospace = true,
                        keyboardType = KeyboardType.Password,
                        visualTransformation = secretTransform,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = bpjsState.kodePpk,
                        onValueChange = { bpjsState = bpjsState.copy(kodePpk = it) },
                        label = "Default Kode PPK",
                        isMonospace = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HealthCompactTextField(
                        value = bpjsState.userWs,
                        onValueChange = { bpjsState = bpjsState.copy(userWs = it) },
                        label = "Default User WS",
                        isMonospace = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (platform == "SATUSEHAT") onSaveSatuSehat(ssState) else onSaveBpjs(bpjsState)
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
