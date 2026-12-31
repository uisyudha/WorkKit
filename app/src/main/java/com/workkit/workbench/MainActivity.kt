package com.workkit.workbench

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.navigation.WorkBenchAppRoot
import com.workkit.workbench.feature.browser.BrowserTabManager
import com.workkit.workbench.feature.downloads.DownloadManagerController
import com.workkit.workbench.feature.plugins.PluginManagerRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var browserTabManager: BrowserTabManager
    @Inject lateinit var downloadManagerController: DownloadManagerController
    @Inject lateinit var pluginManagerRepository: PluginManagerRepository
    @Inject lateinit var mediaTaskDao: MediaTaskDao
    @Inject lateinit var appLogger: AppLogger

    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorkBenchAppRoot(
                browserTabManager = browserTabManager,
                downloadManagerController = downloadManagerController,
                pluginManagerRepository = pluginManagerRepository,
                mediaTaskDao = mediaTaskDao,
                appLogger = appLogger,
                onEnterPip = ::enterPipIfSupported,
                isInPipMode = isInPipMode,
                onExitApp = { finish() },
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && browserTabManager.isMediaPlaying()) {
            enterPipSilently()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun enterPipSilently() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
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
