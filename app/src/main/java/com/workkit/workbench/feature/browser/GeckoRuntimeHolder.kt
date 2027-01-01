package com.workkit.workbench.feature.browser

import android.content.Context
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.DohConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the process-wide GeckoRuntime instance so GeckoSession tabs survive
 * navigation between Browser, Tools, Queue, and Logs without recreating the engine.
 *
 * Applies browser-scoped DoH (`network.trr.*`) via GeckoView YAML configFilePath
 * and native Gecko ContentBlocking without modifying Android Private DNS or using VPN.
 */
@Singleton
class GeckoRuntimeHolder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataStore: UserPreferencesDataStore,
) {
    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var appliedDohConfig: DohConfig? = null

    @Volatile
    private var shieldPort: WebExtension.Port? = null

    @Volatile
    private var domShieldInstalled: Boolean = false

    @Volatile
    private var lastShieldEnabled: Boolean = true

    @Volatile
    private var lastShieldExceptions: Set<String> = emptySet()

    @Volatile
    private var cachedDohConfig: DohConfig? = null

    @Volatile
    var onRuntimeShutdown: (() -> Unit)? = null

    fun getAppliedDohConfig(): DohConfig? = appliedDohConfig

    fun isDomShieldInstalled(): Boolean = domShieldInstalled

    fun isDohRestartRequired(currentConfig: DohConfig): Boolean {
        val applied = appliedDohConfig ?: return false
        return applied != currentConfig
    }

    fun updateCachedConfig(
        adShieldEnabled: Boolean,
        adBlockExceptions: Set<String>,
        dohConfig: DohConfig,
    ) {
        lastShieldEnabled = adShieldEnabled
        lastShieldExceptions = adBlockExceptions
        cachedDohConfig = dohConfig
    }

    fun getOrCreateRuntime(): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: run {
                val cachedDoh = cachedDohConfig
                val dohConfig = if (cachedDoh != null) {
                    cachedDoh
                } else {
                    val prefs = runCatching {
                        runBlocking { preferencesDataStore.preferences.first() }
                    }.getOrNull()
                    if (prefs != null) {
                        lastShieldEnabled = prefs.adShieldEnabled
                        lastShieldExceptions = prefs.adBlockExceptions
                        cachedDohConfig = prefs.dohConfig
                    }
                    prefs?.dohConfig ?: DohConfig()
                }
                val configFile = runCatching {
                    GeckoDohConfigWriter.writeRuntimeConfig(context, dohConfig)
                }.getOrNull()

                val contentBlocking = ContentBlocking.Settings.Builder()
                    .antiTracking(
                        if (lastShieldEnabled) {
                            ContentBlocking.AntiTracking.DEFAULT
                        } else {
                            ContentBlocking.AntiTracking.NONE
                        }
                    )
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                    .build()

                val builder = GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .consoleOutput(false)
                    .aboutConfigEnabled(false)
                    .contentBlocking(contentBlocking)

                if (configFile != null) {
                    builder.configFilePath(configFile.absolutePath)
                }

                appliedDohConfig = dohConfig
                GeckoRuntime.create(context, builder.build()).also { created ->
                    created.delegate = object : GeckoRuntime.Delegate {
                        override fun onShutdown() {
                            handleRuntimeShutdown()
                        }
                    }
                    runtime = created
                    installDomShieldExtension(created)
                }
            }
        }
    }

    fun resetAfterFailure() {
        handleRuntimeShutdown()
    }

    private fun handleRuntimeShutdown() {
        synchronized(this) {
            runtime = null
            appliedDohConfig = null
            shieldPort = null
            domShieldInstalled = false
        }
        onRuntimeShutdown?.invoke()
    }

    fun pushShieldConfig(enabled: Boolean, exceptions: Set<String>) {
        lastShieldEnabled = enabled
        lastShieldExceptions = exceptions
        val port = shieldPort ?: return
        runCatching {
            val payload = JSONObject()
                .put("type", "SHIELD_CONFIG")
                .put("enabled", enabled)
                .put("exceptions", JSONArray(exceptions.toList()))
            port.postMessage(payload)
        }
    }

    private fun installDomShieldExtension(geckoRuntime: GeckoRuntime) {
        runCatching {
            val portDelegate = object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, port: WebExtension.Port) {
                    if (message is JSONObject && message.optString("type") == "READY") {
                        pushShieldConfig(lastShieldEnabled, lastShieldExceptions)
                    }
                }

                override fun onDisconnect(port: WebExtension.Port) {
                    if (shieldPort == port) {
                        shieldPort = null
                    }
                }
            }

            val messageDelegate = object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    shieldPort = port
                    port.setDelegate(portDelegate)
                    pushShieldConfig(lastShieldEnabled, lastShieldExceptions)
                }
            }

            geckoRuntime.webExtensionController
                .ensureBuiltIn(SHIELD_EXTENSION_URI, SHIELD_EXTENSION_ID)
                .accept(
                    { extension ->
                        domShieldInstalled = true
                        extension?.setMessageDelegate(messageDelegate, SHIELD_NATIVE_APP_ID)
                    },
                    {
                        domShieldInstalled = false
                    },
                )
        }
    }

    fun persistDohConfigForNextRuntime(config: DohConfig) {
        runCatching {
            GeckoDohConfigWriter.writeRuntimeConfig(context, config)
        }
    }

    fun clearCookies(onComplete: (Boolean, String?) -> Unit) {
        clearStorageFlags(StorageController.ClearFlags.COOKIES, onComplete)
    }

    fun clearCaches(onComplete: (Boolean, String?) -> Unit) {
        clearStorageFlags(StorageController.ClearFlags.ALL_CACHES, onComplete)
    }

    fun clearAllSiteData(onComplete: (Boolean, String?) -> Unit) {
        clearStorageFlags(StorageController.ClearFlags.ALL, onComplete)
    }

    private fun clearStorageFlags(flags: Long, onComplete: (Boolean, String?) -> Unit) {
        val activeRuntime = runtime
        if (activeRuntime == null) {
            onComplete(true, "Mesin browser belum aktif")
            return
        }
        activeRuntime.storageController.clearData(flags).accept(
            { onComplete(true, null) },
            { err -> onComplete(false, err?.message) },
        )
    }

    companion object {
        const val SHIELD_EXTENSION_URI = "resource://android/assets/extensions/workbench-shield/"
        const val SHIELD_EXTENSION_ID = "workbench-shield@workkit.local"
        const val SHIELD_NATIVE_APP_ID = "workkit_shield"
    }
}
