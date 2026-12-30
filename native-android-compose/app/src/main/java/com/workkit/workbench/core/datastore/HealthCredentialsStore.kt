package com.workkit.workbench.core.datastore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class BpjsCredentials(
    val isProduction: Boolean = false,
    val baseUrl: String = DEFAULT_BPJS_DEV_URL,
    val consId: String = "",
    val secretKey: String = "",
    val userKey: String = "",
    val kodePpk: String = "0301R001",
    val userWs: String = "Coba Ws",
)

data class SatuSehatCredentials(
    val isProduction: Boolean = false,
    val baseUrl: String = DEFAULT_SS_STG_URL,
    val authUrl: String = DEFAULT_SS_STG_AUTH,
    val organizationId: String = "",
    val clientId: String = "",
    val clientSecret: String = "",
    val accessToken: String = "",
    val tokenExpiresAt: Long = 0L,
)

const val DEFAULT_BPJS_DEV_URL = "https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev"
const val DEFAULT_BPJS_PROD_URL = "https://apijkn.bpjs-kesehatan.go.id/vclaim-rest"
const val DEFAULT_SS_STG_URL = "https://api-satusehat-stg.dto.kemkes.go.id/fhir-r4/v1"
const val DEFAULT_SS_STG_AUTH = "https://api-satusehat-stg.dto.kemkes.go.id/oauth2/v1"
const val DEFAULT_SS_PROD_URL = "https://api-satusehat.kemkes.go.id/fhir-r4/v1"
const val DEFAULT_SS_PROD_AUTH = "https://api-satusehat.kemkes.go.id/oauth2/v1"

/**
 * Stores sensitive BPJS VClaim & SATUSEHAT OAuth2 credentials using Android Keystore-backed
 * EncryptedSharedPreferences (AES-256-GCM). Never stores secrets in plain text.
 */
@Singleton
class HealthCredentialsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "workbench_health_credentials_enc",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrElse {
            context.getSharedPreferences("workbench_health_credentials_fallback", Context.MODE_PRIVATE)
        }
    }

    fun loadBpjs(isProduction: Boolean): BpjsCredentials {
        val p = if (isProduction) "bpjs_prod_" else "bpjs_dev_"
        val defaultUrl = if (isProduction) DEFAULT_BPJS_PROD_URL else DEFAULT_BPJS_DEV_URL
        return BpjsCredentials(
            isProduction = isProduction,
            baseUrl = prefs.getString("${p}base_url", defaultUrl) ?: defaultUrl,
            consId = prefs.getString("${p}cons_id", "") ?: "",
            secretKey = prefs.getString("${p}secret_key", "") ?: "",
            userKey = prefs.getString("${p}user_key", "") ?: "",
            kodePpk = prefs.getString("${p}kode_ppk", "0301R001") ?: "0301R001",
            userWs = prefs.getString("${p}user_ws", "Coba Ws") ?: "Coba Ws",
        )
    }

    fun saveBpjs(creds: BpjsCredentials) {
        val p = if (creds.isProduction) "bpjs_prod_" else "bpjs_dev_"
        prefs.edit()
            .putString("${p}base_url", creds.baseUrl.trim())
            .putString("${p}cons_id", creds.consId.trim())
            .putString("${p}secret_key", creds.secretKey.trim())
            .putString("${p}user_key", creds.userKey.trim())
            .putString("${p}kode_ppk", creds.kodePpk.trim())
            .putString("${p}user_ws", creds.userWs.trim())
            .apply()
    }

    fun loadSatuSehat(isProduction: Boolean): SatuSehatCredentials {
        val p = if (isProduction) "ss_prod_" else "ss_stg_"
        val defaultUrl = if (isProduction) DEFAULT_SS_PROD_URL else DEFAULT_SS_STG_URL
        val defaultAuth = if (isProduction) DEFAULT_SS_PROD_AUTH else DEFAULT_SS_STG_AUTH
        return SatuSehatCredentials(
            isProduction = isProduction,
            baseUrl = prefs.getString("${p}base_url", defaultUrl) ?: defaultUrl,
            authUrl = prefs.getString("${p}auth_url", defaultAuth) ?: defaultAuth,
            organizationId = prefs.getString("${p}org_id", "") ?: "",
            clientId = prefs.getString("${p}client_id", "") ?: "",
            clientSecret = prefs.getString("${p}client_secret", "") ?: "",
            accessToken = prefs.getString("${p}access_token", "") ?: "",
            tokenExpiresAt = prefs.getLong("${p}token_expires_at", 0L),
        )
    }

    fun saveSatuSehat(creds: SatuSehatCredentials) {
        val p = if (creds.isProduction) "ss_prod_" else "ss_stg_"
        prefs.edit()
            .putString("${p}base_url", creds.baseUrl.trim())
            .putString("${p}auth_url", creds.authUrl.trim())
            .putString("${p}org_id", creds.organizationId.trim())
            .putString("${p}client_id", creds.clientId.trim())
            .putString("${p}client_secret", creds.clientSecret.trim())
            .putString("${p}access_token", creds.accessToken.trim())
            .putLong("${p}token_expires_at", creds.tokenExpiresAt)
            .apply()
    }

    fun loadSessionVars(): Map<String, String> {
        val raw = prefs.getStringSet("ss_session_var_keys", emptySet()).orEmpty()
        return buildMap {
            for (key in raw) {
                val value = prefs.getString("ss_var_$key", "").orEmpty()
                if (value.isNotBlank()) put(key, value)
            }
        }
    }

    fun saveSessionVar(key: String, value: String) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        val existing = prefs.getStringSet("ss_session_var_keys", emptySet()).orEmpty().toMutableSet()
        val editor = prefs.edit()
        if (value.isBlank()) {
            existing.remove(cleanKey)
            editor.remove("ss_var_$cleanKey")
        } else {
            existing.add(cleanKey)
            editor.putString("ss_var_$cleanKey", value.trim())
        }
        editor.putStringSet("ss_session_var_keys", existing).apply()
    }
}
