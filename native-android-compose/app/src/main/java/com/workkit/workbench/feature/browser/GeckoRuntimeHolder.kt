package com.workkit.workbench.feature.browser

import android.content.Context
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.DohConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.StorageController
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

    fun getAppliedDohConfig(): DohConfig? = appliedDohConfig

    fun isDohRestartRequired(currentConfig: DohConfig): Boolean {
        val applied = appliedDohConfig ?: return false
        return applied != currentConfig
    }

    fun getOrCreateRuntime(): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: run {
                val prefs = runCatching {
                    runBlocking { preferencesDataStore.preferences.first() }
                }.getOrNull()
                val dohConfig = prefs?.dohConfig ?: DohConfig()
                val configFile = runCatching {
                    GeckoDohConfigWriter.writeRuntimeConfig(context, dohConfig)
                }.getOrNull()

                val contentBlocking = ContentBlocking.Settings.Builder()
                    .antiTracking(
                        if (prefs?.adShieldEnabled != false) {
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
                GeckoRuntime.create(context, builder.build()).also { runtime = it }
            }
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
}
