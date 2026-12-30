package com.workkit.workbench.feature.health

import android.content.Context
import com.workkit.workbench.core.datastore.BpjsCredentials
import com.workkit.workbench.core.datastore.SatuSehatCredentials
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

data class HealthApiResponse(
    val statusCode: Int,
    val latencyMs: Long,
    val url: String,
    val method: String = "GET",
    val body: String,
    val rawBody: String = body,
    val decrypted: Boolean = false,
    val decryptStatus: String = "plain", // decrypted | plain | decrypt-failed | none
    val decryptError: String? = null,
    val sentHeaders: Map<String, String> = emptyMap(),
    val error: String? = null,
)

data class SatuSehatTokenOutcome(
    val accessToken: String? = null,
    val expiresInSec: Long = 3599L,
    val statusCode: Int,
    val latencyMs: Long,
    val targetUrl: String,
    val body: String,
    val error: String? = null,
)

@Singleton
class HealthApiRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private var cachedSatuSehatOps: List<FhirOperation>? = null
    private var cachedBpjsCatalog: BpjsCatalogData? = null

    suspend fun loadSatuSehatOperations(): List<FhirOperation> = withContext(Dispatchers.IO) {
        cachedSatuSehatOps?.let { return@withContext it }
        runCatching {
            val raw = context.assets.open("satusehatCatalog.json").bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(raw).jsonObject
            val ops = root["operations"]?.jsonArray.orEmpty().mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: return@mapNotNull null
                val pathVars = (obj["pathVars"] as? JsonArray).orEmpty().mapNotNull { pvElem ->
                    val pv = pvElem as? JsonObject ?: return@mapNotNull null
                    val key = pv.str("key") ?: return@mapNotNull null
                    FhirPathVar(
                        key = key,
                        defaultValue = pv.str("defaultValue").orEmpty(),
                        description = pv.str("description").orEmpty(),
                    )
                }
                val queryParams = (obj["queryParams"] as? JsonArray).orEmpty().mapNotNull { qpElem ->
                    val qp = qpElem as? JsonObject ?: return@mapNotNull null
                    val key = qp.str("key") ?: return@mapNotNull null
                    FhirQueryParam(
                        key = key,
                        defaultValue = qp.str("defaultValue").orEmpty(),
                        systemPrefix = qp.str("systemPrefix").orEmpty(),
                        enabled = qp.bool("enabled") ?: true,
                        description = qp.str("description").orEmpty(),
                    )
                }
                val templateVars = (obj["templateVars"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                FhirOperation(
                    id = id,
                    resource = obj.str("resource") ?: "FHIR",
                    subGroup = obj.str("subGroup").orEmpty(),
                    name = obj.str("name") ?: id,
                    method = (obj.str("method") ?: "GET").uppercase(),
                    pathTemplate = obj.str("pathTemplate").orEmpty(),
                    isAuthEndpoint = obj.bool("isAuthEndpoint") ?: false,
                    isExampleOnly = obj.bool("isExampleOnly") ?: false,
                    pathVars = pathVars,
                    queryParams = queryParams,
                    bodyTemplate = obj.str("bodyTemplate").orEmpty(),
                    templateVars = templateVars,
                )
            }
            cachedSatuSehatOps = ops
            ops
        }.getOrElse { emptyList() }
    }

    suspend fun loadBpjsCatalogData(): BpjsCatalogData = withContext(Dispatchers.IO) {
        cachedBpjsCatalog?.let { return@withContext it }
        runCatching {
            val raw = context.assets.open("bpjsVclaimCatalog.json").bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(raw).jsonObject
            val modules = (root["modules"] as? JsonArray).orEmpty().mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: return@mapNotNull null
                BpjsModuleDef(
                    id = id,
                    name = obj.str("name") ?: id,
                    shortDesc = obj.str("shortDesc").orEmpty(),
                    icon = obj.str("icon") ?: "folder",
                    endpointCount = obj.str("endpointCount")?.toIntOrNull() ?: 0,
                )
            }
            val endpoints = (root["endpoints"] as? JsonArray).orEmpty().mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: return@mapNotNull null
                val params = (obj["params"] as? JsonArray).orEmpty().mapNotNull { pElem ->
                    val pObj = pElem as? JsonObject ?: return@mapNotNull null
                    val key = pObj.str("key") ?: return@mapNotNull null
                    val opts = (pObj["options"] as? JsonArray).orEmpty().mapNotNull { oElem ->
                        val oObj = oElem as? JsonObject ?: return@mapNotNull null
                        val v = oObj.str("value") ?: return@mapNotNull null
                        BpjsSelectOption(value = v, label = oObj.str("label") ?: v)
                    }
                    BpjsParamDef(
                        key = key,
                        label = pObj.str("label") ?: key,
                        placeholder = pObj.str("placeholder").orEmpty(),
                        defaultValue = pObj.str("defaultValue").orEmpty(),
                        required = pObj.bool("required") ?: false,
                        kind = pObj.str("kind") ?: "text",
                        options = opts,
                    )
                }
                BpjsEndpointDef(
                    id = id,
                    moduleId = obj.str("moduleId") ?: (obj.str("group") ?: "vclaim").lowercase(),
                    group = obj.str("group") ?: "VClaim",
                    method = (obj.str("method") ?: "GET").uppercase(),
                    title = obj.str("title") ?: id,
                    pathTemplate = obj.str("pathTemplate").orEmpty(),
                    description = obj.str("description").orEmpty(),
                    contentType = obj.str("contentType") ?: "application/json; charset=utf-8",
                    params = params,
                    bodyTemplate = obj.str("bodyTemplate").orEmpty(),
                    bodyNotes = obj.str("bodyNotes").orEmpty(),
                )
            }
            val effectiveModules = if (modules.isNotEmpty()) {
                modules
            } else {
                endpoints.groupBy { it.moduleId }.map { (modId, list) ->
                    BpjsModuleDef(
                        id = modId,
                        name = list.first().group,
                        shortDesc = "${list.size} endpoint VClaim",
                        icon = "folder",
                        endpointCount = list.size,
                    )
                }
            }
            val catalog = BpjsCatalogData(modules = effectiveModules, endpoints = endpoints)
            if (endpoints.isNotEmpty()) cachedBpjsCatalog = catalog
            catalog
        }.getOrElse {
            BpjsCatalogData(modules = emptyList(), endpoints = emptyList())
        }
    }

    suspend fun requestSatuSehatTokenDetailed(
        creds: SatuSehatCredentials,
        otherEnvConfigured: Boolean = false,
    ): SatuSehatTokenOutcome = withContext(Dispatchers.IO) {
        val authBase = creds.authUrl.trim().trimEnd('/').replace(Regex("/accesstoken$", RegexOption.IGNORE_CASE), "")
        val tokenUrl = "$authBase/accesstoken?grant_type=client_credentials"
        val envLabel = if (creds.isProduction) "PRODUCTION" else "STAGING"
        val otherLabel = if (creds.isProduction) "Staging" else "Production"

        if (creds.clientId.isBlank() || creds.clientSecret.isBlank() || authBase.isBlank()) {
            val hint = if (otherEnvConfigured) {
                "Kredensial saat ini terdeteksi hanya terisi di tab $otherLabel, bukan $envLabel."
            } else {
                "Klik tombol Keys untuk mengisi Client ID & Client Secret SATUSEHAT $envLabel."
            }
            val errJson = """{"error":"Kredensial SATUSEHAT $envLabel belum lengkap.","hint":"$hint"}"""
            return@withContext SatuSehatTokenOutcome(
                statusCode = 400,
                latencyMs = 0L,
                targetUrl = tokenUrl,
                body = errJson,
                error = "Client ID dan Client Secret $envLabel wajib diisi",
            )
        }

        val form = FormBody.Builder()
            .add("client_id", creds.clientId.trim())
            .add("client_secret", creds.clientSecret.trim())
            .build()
        val startMs = System.currentTimeMillis()
        runCatching {
            val req = Request.Builder()
                .url(tokenUrl)
                .header("Accept", "application/json")
                .post(form)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - startMs
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val diag = if (resp.code == 401) {
                        "Pastikan Client ID/Secret sesuai environment $envLabel. SATUSEHAT memberi penalti blokir sementara (~60 detik) setelah 401."
                    } else {
                        "HTTP ${resp.code} dari server OAuth2 SATUSEHAT."
                    }
                    return@use SatuSehatTokenOutcome(
                        statusCode = resp.code,
                        latencyMs = elapsed,
                        targetUrl = tokenUrl,
                        body = raw.ifBlank { """{"error":"$diag"}""" },
                        error = diag,
                    )
                }
                val parsed = json.parseToJsonElement(raw).jsonObject
                val token = parsed["access_token"]?.jsonPrimitive?.contentOrNull
                val expiresIn = parsed["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3599L
                if (token.isNullOrBlank()) {
                    SatuSehatTokenOutcome(
                        statusCode = resp.code,
                        latencyMs = elapsed,
                        targetUrl = tokenUrl,
                        body = raw,
                        error = "access_token tidak ditemukan di respons OAuth2",
                    )
                } else {
                    SatuSehatTokenOutcome(
                        accessToken = token,
                        expiresInSec = expiresIn,
                        statusCode = resp.code,
                        latencyMs = elapsed,
                        targetUrl = tokenUrl,
                        body = raw,
                    )
                }
            }
        }.getOrElse { err ->
            SatuSehatTokenOutcome(
                statusCode = 0,
                latencyMs = System.currentTimeMillis() - startMs,
                targetUrl = tokenUrl,
                body = "",
                error = err.message ?: "Gagal menghubungi server OAuth2 SATUSEHAT",
            )
        }
    }

    suspend fun executeSatuSehatRequest(
        fullUrl: String,
        accessToken: String,
        method: String,
        bodyJson: String? = null,
    ): HealthApiResponse = withContext(Dispatchers.IO) {
        val m = method.uppercase()
        val contentType = if (m == "PATCH") "application/json-patch+json" else "application/fhir+json"
        val headers = linkedMapOf(
            "Accept" to "application/fhir+json",
            "Content-Type" to contentType,
        )
        if (accessToken.isNotBlank()) {
            headers["Authorization"] = "Bearer ${accessToken.take(18)}..."
        }

        val startMs = System.currentTimeMillis()
        runCatching {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Accept", "application/fhir+json")
            if (accessToken.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $accessToken")
            }
            val reqBody = when {
                m == "GET" || m == "HEAD" -> null
                m == "DELETE" && bodyJson.isNullOrBlank() -> null
                else -> (bodyJson ?: "").toRequestBody(contentType.toMediaType())
            }
            reqBuilder.method(m, reqBody)
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                HealthApiResponse(
                    statusCode = resp.code,
                    latencyMs = System.currentTimeMillis() - startMs,
                    url = fullUrl,
                    method = m,
                    body = raw,
                    rawBody = raw,
                    decryptStatus = "plain",
                    sentHeaders = headers,
                )
            }
        }.getOrElse { err ->
            HealthApiResponse(
                statusCode = 0,
                latencyMs = System.currentTimeMillis() - startMs,
                url = fullUrl,
                method = m,
                body = "",
                rawBody = "",
                decryptStatus = "none",
                sentHeaders = headers,
                error = err.message ?: "Request SATUSEHAT gagal",
            )
        }
    }

    suspend fun executeBpjsRequest(
        creds: BpjsCredentials,
        fullUrl: String,
        method: String,
        contentType: String,
        bodyJson: String? = null,
        overrideConsId: String? = null,
        overrideUserKey: String? = null,
        overrideTimestamp: String? = null,
    ): HealthApiResponse = withContext(Dispatchers.IO) {
        val m = method.uppercase()
        val effectiveConsId = overrideConsId?.trim().takeUnless { it.isNullOrEmpty() } ?: creds.consId.trim()
        val effectiveSecretKey = creds.secretKey.trim()
        val effectiveUserKey = overrideUserKey?.trim().takeUnless { it.isNullOrEmpty() } ?: creds.userKey.trim()
        val timestamp = overrideTimestamp?.trim().takeUnless { it.isNullOrEmpty() } ?: BpjsCrypto.generateTimestampSeconds()
        val signature = if (effectiveConsId.isNotEmpty() && effectiveSecretKey.isNotEmpty()) {
            BpjsCrypto.generateSignature(effectiveConsId, effectiveSecretKey, timestamp)
        } else {
            ""
        }
        val effectiveCt = if (m == "GET") "application/json; charset=utf-8" else contentType.ifBlank { "Application/x-www-form-urlencoded" }
        val sentHeaders = linkedMapOf(
            "Accept" to "application/json",
            "X-cons-id" to effectiveConsId,
            "X-timestamp" to timestamp,
            "Content-Type" to effectiveCt,
        )
        if (signature.isNotEmpty()) sentHeaders["X-signature"] = signature
        if (effectiveUserKey.isNotEmpty()) sentHeaders["user_key"] = effectiveUserKey

        val startMs = System.currentTimeMillis()
        runCatching {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Accept", "application/json")
                .header("X-timestamp", timestamp)
                .header("Content-Type", effectiveCt)
            if (effectiveConsId.isNotEmpty()) reqBuilder.header("X-cons-id", effectiveConsId)
            if (signature.isNotEmpty()) reqBuilder.header("X-signature", signature)
            if (effectiveUserKey.isNotEmpty()) reqBuilder.header("user_key", effectiveUserKey)

            val reqBody = when {
                m == "GET" || m == "HEAD" -> null
                m == "DELETE" && bodyJson.isNullOrBlank() -> null
                else -> (bodyJson ?: "").toRequestBody(effectiveCt.toMediaType())
            }
            reqBuilder.method(m, reqBody)

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                var finalBody = raw
                var didDecrypt = false
                var decryptStatus = "plain"
                var decryptError: String? = null

                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val encryptedElem = obj["response"]
                    val encrypted = (encryptedElem as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
                    if (!encrypted.isNullOrBlank() && effectiveConsId.isNotEmpty() && effectiveSecretKey.isNotEmpty()) {
                        try {
                            val decryptedStr = BpjsCrypto.decryptResponse(
                                effectiveConsId,
                                effectiveSecretKey,
                                timestamp,
                                encrypted,
                            )
                            val decryptedElem: JsonElement = runCatching {
                                json.parseToJsonElement(decryptedStr)
                            }.getOrElse { JsonPrimitive(decryptedStr) }
                            val combined = JsonObject(obj.toMutableMap().apply { put("response", decryptedElem) })
                            finalBody = json.encodeToString(JsonElement.serializer(), combined)
                            didDecrypt = true
                            decryptStatus = "decrypted"
                        } catch (decErr: Throwable) {
                            decryptStatus = "decrypt-failed"
                            decryptError = decErr.message ?: "Gagal mendekripsi payload AES-256 + LZ-String"
                        }
                    }
                }

                HealthApiResponse(
                    statusCode = resp.code,
                    latencyMs = System.currentTimeMillis() - startMs,
                    url = fullUrl,
                    method = m,
                    body = finalBody,
                    rawBody = raw,
                    decrypted = didDecrypt,
                    decryptStatus = decryptStatus,
                    decryptError = decryptError,
                    sentHeaders = sentHeaders,
                )
            }
        }.getOrElse { err ->
            HealthApiResponse(
                statusCode = 0,
                latencyMs = System.currentTimeMillis() - startMs,
                url = fullUrl,
                method = m,
                body = "",
                rawBody = "",
                decryptStatus = "none",
                sentHeaders = sentHeaders,
                error = err.message ?: "Request BPJS VClaim gagal",
            )
        }
    }

    suspend fun executeCustomRequest(
        fullUrl: String,
        method: String,
        bodyJson: String? = null,
    ): HealthApiResponse = withContext(Dispatchers.IO) {
        val m = method.uppercase()
        val headers = linkedMapOf("Accept" to "application/json")
        if (m != "GET" && m != "HEAD") {
            headers["Content-Type"] = "application/json"
        }
        val startMs = System.currentTimeMillis()
        runCatching {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Accept", "application/json")
            val reqBody = when {
                m == "GET" || m == "HEAD" -> null
                m == "DELETE" && bodyJson.isNullOrBlank() -> null
                else -> (bodyJson ?: "").toRequestBody("application/json; charset=utf-8".toMediaType())
            }
            reqBuilder.method(m, reqBody)
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                HealthApiResponse(
                    statusCode = resp.code,
                    latencyMs = System.currentTimeMillis() - startMs,
                    url = fullUrl,
                    method = m,
                    body = raw,
                    rawBody = raw,
                    decryptStatus = "plain",
                    sentHeaders = headers,
                )
            }
        }.getOrElse { err ->
            HealthApiResponse(
                statusCode = 0,
                latencyMs = System.currentTimeMillis() - startMs,
                url = fullUrl,
                method = m,
                body = "",
                rawBody = "",
                decryptStatus = "none",
                sentHeaders = headers,
                error = err.message ?: "Request gagal",
            )
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
