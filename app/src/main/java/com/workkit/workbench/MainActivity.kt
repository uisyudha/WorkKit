package com.workkit.workbench

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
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
import com.workkit.workbench.feature.videograb.VideoGrabExtractorEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var browserTabManager: BrowserTabManager
    @Inject lateinit var downloadManagerController: DownloadManagerController
    @Inject lateinit var healthCredentialsStore: HealthCredentialsStore
    @Inject lateinit var healthApiRepository: HealthApiRepository
    @Inject lateinit var videoGrabExtractorEngine: VideoGrabExtractorEngine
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
                videoGrabExtractorEngine = videoGrabExtractorEngine,
                mediaTaskDao = mediaTaskDao,
                appLogger = appLogger,
                onEnterPip = ::enterPipIfSupported,
                onExitApp = { finish() },
            )
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }.onFailure {
                Toast.makeText(this, "PiP tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "PiP membutuhkan Android 8.0 ke atas", Toast.LENGTH_SHORT).show()
        }
    }
}
