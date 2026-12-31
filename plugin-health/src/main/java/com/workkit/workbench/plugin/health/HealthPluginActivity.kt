package com.workkit.workbench.plugin.health

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class HealthPluginActivity : ComponentActivity() {

    private lateinit var credentialsStore: HealthCredentialsStore
    private lateinit var repository: HealthApiRepository
    private lateinit var appLogger: AppLogger

    private var darkTheme by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                R.anim.plugin_slide_in_right,
                R.anim.plugin_slide_out_left,
            )
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.plugin_slide_in_left,
                R.anim.plugin_slide_out_right,
            )
        }
        enableEdgeToEdge()

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        credentialsStore = HealthCredentialsStore(applicationContext)
        repository = HealthApiRepository(applicationContext, httpClient, json)
        appLogger = AppLogger()
        applyLaunchIntent(intent)

        setContent {
            HealthPluginTheme(darkTheme = darkTheme) {
                HealthApiScreen(
                    credentialsStore = credentialsStore,
                    repository = repository,
                    appLogger = appLogger,
                    onBack = { finish() },
                )
            }
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.plugin_slide_in_left, R.anim.plugin_slide_out_right)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLaunchIntent(intent)
    }

    private fun applyLaunchIntent(src: Intent?) {
        if (src == null) return
        if (src.hasExtra(EXTRA_DARK_THEME)) {
            darkTheme = src.getBooleanExtra(EXTRA_DARK_THEME, false)
        }
    }

    companion object {
        const val EXTRA_DARK_THEME = "dark_theme"
    }
}
