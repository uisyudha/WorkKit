package com.workkit.workbench.feature.browser

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the process-wide GeckoRuntime instance so GeckoSession tabs survive
 * navigation between Browser, Tools, Queue, and Logs without recreating the engine.
 *
 * Phase 6 hook: browser-scoped DoH (network.trr.* / bootstrap / strict mode) will be
 * wired via GeckoRuntimeSettings / runtime config YAML or WebExtension prefs without
 * touching Android Private DNS or system VPN.
 */
@Singleton
class GeckoRuntimeHolder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var runtime: GeckoRuntime? = null

    fun getOrCreateRuntime(): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: GeckoRuntime.create(
                context,
                GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .consoleOutput(false)
                    .aboutConfigEnabled(false)
                    .build(),
            ).also { runtime = it }
        }
    }
}
