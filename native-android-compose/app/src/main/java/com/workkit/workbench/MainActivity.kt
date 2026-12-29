package com.workkit.workbench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.datastore.HealthCredentialsStore
import com.workkit.workbench.core.navigation.WorkBenchAppRoot
import com.workkit.workbench.feature.browser.BrowserTabManager
import com.workkit.workbench.feature.downloads.DownloadManagerController
import com.workkit.workbench.feature.health.HealthApiRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var browserTabManager: BrowserTabManager
    @Inject lateinit var downloadManagerController: DownloadManagerController
    @Inject lateinit var healthCredentialsStore: HealthCredentialsStore
    @Inject lateinit var healthApiRepository: HealthApiRepository
    @Inject lateinit var mediaTaskDao: MediaTaskDao
    @Inject lateinit var appLogger: AppLogger

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorkBenchAppRoot(
                browserTabManager = browserTabManager,
                downloadManagerController = downloadManagerController,
                healthCredentialsStore = healthCredentialsStore,
                healthApiRepository = healthApiRepository,
                mediaTaskDao = mediaTaskDao,
                appLogger = appLogger,
                onExitApp = { finish() },
            )
        }
    }
}
