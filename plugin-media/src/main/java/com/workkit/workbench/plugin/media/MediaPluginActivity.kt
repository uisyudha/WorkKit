package com.workkit.workbench.plugin.media

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MediaPluginActivity : ComponentActivity() {

    private lateinit var mediaTaskDao: MediaTaskDao
    private lateinit var appLogger: AppLogger

    private var activeMode by mutableStateOf(MODE_COMPRESSOR)
    private var videoOutputDir by mutableStateOf("/Movies/WorkKit")
    private var autoRegisterGallery by mutableStateOf(true)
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

        mediaTaskDao = MediaTaskDao()
        appLogger = AppLogger()
        applyLaunchIntent(intent)

        setContent {
            MediaPluginTheme(darkTheme = darkTheme) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    if (activeMode == MODE_EDITOR) {
                        VideoEditorScreen(
                            mediaTaskDao = mediaTaskDao,
                            appLogger = appLogger,
                            videoOutputDir = videoOutputDir,
                            autoRegisterGallery = autoRegisterGallery,
                            onBack = { finish() },
                        )
                    } else {
                        VideoCompressorScreen(
                            mediaTaskDao = mediaTaskDao,
                            appLogger = appLogger,
                            videoOutputDir = videoOutputDir,
                            autoRegisterGallery = autoRegisterGallery,
                            onBack = { finish() },
                        )
                    }
                }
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
        val mode = src.getStringExtra(EXTRA_MEDIA_MODE)?.trim()?.lowercase()
        if (mode == MODE_EDITOR || mode == MODE_COMPRESSOR) {
            activeMode = mode
        }
        src.getStringExtra(EXTRA_VIDEO_OUTPUT_DIR)?.takeIf { it.isNotBlank() }?.let {
            videoOutputDir = it
        }
        if (src.hasExtra(EXTRA_AUTO_REGISTER_GALLERY)) {
            autoRegisterGallery = src.getBooleanExtra(EXTRA_AUTO_REGISTER_GALLERY, true)
        }
        if (src.hasExtra(EXTRA_DARK_THEME)) {
            darkTheme = src.getBooleanExtra(EXTRA_DARK_THEME, false)
        }
    }

    companion object {
        const val MODE_COMPRESSOR = "compressor"
        const val MODE_EDITOR = "editor"

        const val EXTRA_MEDIA_MODE = "media_mode"
        const val EXTRA_VIDEO_OUTPUT_DIR = "video_output_dir"
        const val EXTRA_AUTO_REGISTER_GALLERY = "auto_register_gallery"
        const val EXTRA_DARK_THEME = "dark_theme"
    }
}
