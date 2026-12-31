package com.workkit.workbench

import android.app.Application
import com.workkit.workbench.feature.plugins.PluginManagerRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class WorkBenchApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            PluginManagerRepository.cleanupInstalledOrStaleApks(applicationContext)
        }
    }
}
