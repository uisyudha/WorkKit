package com.workkit.workbench.feature.health

import android.content.Context
import com.workkit.workbench.core.datastore.BpjsCredentials
import com.workkit.workbench.core.datastore.SatuSehatCredentials
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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

data class HealthEndpointItem(
    val id: String,
    val group: String,
    val method: String,
    val title: String,
    val pathTemplate: String,
    val contentType: String = "application/json; charset=utf-8",
)

data class HealthApiResponse(
    val statusCode: Int,
    val latencyMs: Long,
    val url: String,
    val body: String,
    val decrypted: Boolean = false,
    val error: String? = null,
)

@Singleton
class HealthApiRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    private var cachedSatuSehatOps: List<HealthEndpointItem>? = null
    private var cachedBpjsOps: List<HealthEndpointItem>? = null

    suspend fun loadSatuSehatCatalog(): List<HealthEndpointItem> = withContext(Dispatchers.IO) {
        cachedSatuSehatOps?.let { return@withContext it }
        runCatching {
            val raw = context.assets.open("satusehatCatalog.json").bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(raw).jsonObject
            val ops = root["operations"]?.jsonArray.orEmpty().mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val resource = obj["resource"]?.jsonPrimitive?.content ?: "FHIR"
                val name = obj["name"]?.jsonPrimitive?.content ?: id
                val method = obj["method"]?.jsonPrimitive?.content ?: "GET"
                val path = obj["pathTemplate"]?.jsonPrimitive?.content ?: ""
                HealthEndpointItem(id = id, group = resource, method = method, title = name, pathTemplate = path)
            }
            cachedSatuSehatOps = ops
            ops
        }.getOrElse { emptyList() }
    }

    suspend fun loadBpjsCatalog(): List<HealthEndpointItem> = withContext(Dispatchers.IO) {
        cachedBpjsOps?.let { return@withContext it }
        runCatching {
            val raw = context.assets.open("bpjsVclaimCatalog.json").bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(raw).jsonObject
            val eps = root["endpoints"]?.jsonArray.orEmpty().mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val group = obj["group"]?.jsonPrimitive?.content ?: "VClaim"
                val method = obj["method"]?.jsonPrimitive?.content ?: "GET"
                val title = obj["title"]?.jsonPrimitive?.content ?: id
                val path = obj["pathTemplate"]?.jsonPrimitive?.content ?: ""
                val ct = obj["contentType"]?.jsonPrimitive?.content ?: "application/json; charset=utf-8"
                HealthEndpointItem(id = id, group = group, method = method, title = title, pathTemplate = path, contentType = ct)
            }
            if (eps.isNotEmpty()) {
                cachedBpjsOps = eps
                eps
            } else {
                getBpjsCoreEndpoints()
            }
        }.getOrElse { getBpjsCoreEndpoints() }
    }

    fun getBpjsCoreEndpoints(): List<HealthEndpointItem> = listOf(
        HealthEndpointItem("peserta-nokartu", "Peserta", "GET", "Cari Peserta by No. Kartu BPJS", "/Peserta/nokartu/{noKartu}/tglSEP/{tglSEP}"),
        HealthEndpointItem("peserta-nik", "Peserta", "GET", "Cari Peserta by NIK", "/Peserta/nik/{nik}/tglSEP/{tglSEP}"),
        HealthEndpointItem("sep-cari", "SEP", "GET", "Cari SEP", "/SEP/{noSep}"),
        HealthEndpointItem("sep-last-rujukan", "SEP", "GET", "SEP Terakhir by No. Rujukan", "/Rujukan/lastsep/norujukan/{noRujukan}"),
        HealthEndpointItem("rujukan-p1", "Rujukan", "GET", "Rujukan Faskes 1 by No. Rujukan", "/Rujukan/{noRujukan}"),
        HealthEndpointItem("rujukan-p2", "Rujukan", "GET", "Rujukan RS (Faskes 2)", "/Rujukan/RS/{noRujukan}"),
        HealthEndpointItem("ref-poli", "Referensi", "GET", "Referensi Poli", "/referensi/poli/{keyword}"),
        HealthEndpointItem("ref-diagnosa", "Referensi", "GET", "Referensi Diagnosa ICD-10", "/referensi/diagnosa/{keyword}"),
        HealthEndpointItem("ref-faskes", "Referensi", "GET", "Referensi Faskes", "/referensi/faskes/{keyword}/{jenisFaskes}"),
        HealthEndpointItem("monitoring-kunjungan", "Monitoring", "GET", "Data Kunjungan", "/Monitoring/Kunjungan/Tanggal/{tglSep}/JnsPelayanan/{jnsPelayanan}"),
        HealthEndpointItem("sep-v2-insert", "SEP", "POST", "Insert SEP 2.0", "/SEP/2.0/insert", "Application/x-www-form-urlencoded"),
        HealthEndpointItem("prb-cari", "PRB", "GET", "Cari PRB by No. SRB", "/prb/{noSrb}/nosep/{noSep}"),
    )

    suspend fun requestSatuSehatToken(creds: SatuSehatCredentials): Result<String> = withContext(Dispatchers.IO) {
        if (creds.clientId.isBlank() || creds.clientSecret.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Client ID dan Client Secret wajib diisi"))
        }
        val url = "${creds.authUrl.trimEnd('/')}/accesstoken?grant_type=client_credentials"
        val form = FormBody.Builder()
            .add("client_id", creds.clientId)
            .add("client_secret", creds.clientSecret)
            .build()
        runCatching {
            okHttpClient.newCall(Request.Builder().url(url).post(form).build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}: $raw")
                }
                val token = json.parseToJsonElement(raw).jsonObject["access_token"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException("access_token tidak ditemukan di respons")
                token
            }
        }
    }

    suspend fun executeSatuSehatRequest(
        creds: SatuSehatCredentials,
        method: String,
        path: String,
        bodyJson: String? = null,
    ): HealthApiResponse = withContext(Dispatchers.IO) {
        val fullUrl = "${creds.baseUrl.trimEnd('/')}/${path.trimStart('/')}"
        val startMs = System.currentTimeMillis()
        runCatching {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Authorization", "Bearer ${creds.accessToken}")
                .header("Accept", "application/fhir+json, application/json")
            val m = method.uppercase()
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val reqBody = when {
                m == "GET" || m == "HEAD" -> null
                m == "DELETE" && bodyJson.isNullOrBlank() -> null
                else -> (bodyJson ?: "").toRequestBody(mediaType)
            }
            reqBuilder.method(m, reqBody)
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                HealthApiResponse(
                    statusCode = resp.code,
                    latencyMs = System.currentTimeMillis() - startMs,
                    url = fullUrl,
                    body = resp.body?.string().orEmpty(),
                )
            }
        }.getOrElse { err ->
            HealthApiResponse(0, System.currentTimeMillis() - startMs, fullUrl, "", error = err.message)
        }
    }

    suspend fun executeBpjsRequest(
        creds: BpjsCredentials,
        method: String,
        path: String,
        contentType: String,
        bodyJson: String? = null,
    ): HealthApiResponse = withContext(Dispatchers.IO) {
        val fullUrl = "${creds.baseUrl.trimEnd('/')}/${path.trimStart('/')}"
        val timestamp = BpjsCrypto.generateTimestampSeconds()
        val signature = BpjsCrypto.generateSignature(creds.consId, creds.secretKey, timestamp)
        val startMs = System.currentTimeMillis()

        runCatching {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("X-cons-id", creds.consId)
                .header("X-timestamp", timestamp)
                .header("X-signature", signature)
                .header("user_key", creds.userKey)
                .header("Content-Type", contentType)
            val m = method.uppercase()
            val mediaType = contentType.toMediaType()
            val reqBody = when {
                m == "GET" || m == "HEAD" -> null
                m == "DELETE" && bodyJson.isNullOrBlank() -> null
                else -> (bodyJson ?: "").toRequestBody(mediaType)
            }
            reqBuilder.method(m, reqBody)

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                var finalBody = raw
                var didDecrypt = false
                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val encrypted = obj["response"]?.jsonPrimitive?.content
                    if (!encrypted.isNullOrBlank() && creds.consId.isNotBlank() && creds.secretKey.isNotBlank()) {
                        finalBody = BpjsCrypto.decryptResponse(creds.consId, creds.secretKey, timestamp, encrypted)
                        didDecrypt = true
                    }
                }
                HealthApiResponse(
                    statusCode = resp.code,
                    latencyMs = System.currentTimeMillis() - startMs,
                    url = fullUrl,
                    body = finalBody,
                    decrypted = didDecrypt,
                )
            }
        }.getOrElse { err ->
            HealthApiResponse(0, System.currentTimeMillis() - startMs, fullUrl, "", error = err.message)
        }
    }
}
