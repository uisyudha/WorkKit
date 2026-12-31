package com.workkit.workbench.plugin.videograb

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class VideoGrabPluginActivity : ComponentActivity() {

    private lateinit var extractorEngine: VideoGrabExtractorEngine

    private var initialUrl by mutableStateOf<String?>(null)
    private var videoOutputDir by mutableStateOf("/Movies/WorkKit")
    private var audioOutputDir by mutableStateOf("/Music/WorkKit")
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
        extractorEngine = VideoGrabExtractorEngine(applicationContext)
        applyLaunchIntent(intent)

        setContent {
            VideoGrabPluginTheme(darkTheme = darkTheme) {
                VideoGrabScreen(
                    extractorEngine = extractorEngine,
                    initialUrl = initialUrl,
                    videoOutputDir = videoOutputDir,
                    audioOutputDir = audioOutputDir,
                    autoRegisterGallery = autoRegisterGallery,
                    onOpenInBrowser = ::openInWorkBenchBrowser,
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
        val incomingUrl = src.getStringExtra(EXTRA_INITIAL_URL)?.trim()
        if (!incomingUrl.isNullOrEmpty() && VideoGrabParser.isValidHttpUrl(incomingUrl)) {
            initialUrl = incomingUrl
        }
        src.getStringExtra(EXTRA_VIDEO_OUTPUT_DIR)?.takeIf { it.isNotBlank() }?.let {
            videoOutputDir = it
        }
        src.getStringExtra(EXTRA_AUDIO_OUTPUT_DIR)?.takeIf { it.isNotBlank() }?.let {
            audioOutputDir = it
        }
        if (src.hasExtra(EXTRA_AUTO_REGISTER_GALLERY)) {
            autoRegisterGallery = src.getBooleanExtra(EXTRA_AUTO_REGISTER_GALLERY, true)
        }
        if (src.hasExtra(EXTRA_DARK_THEME)) {
            darkTheme = src.getBooleanExtra(EXTRA_DARK_THEME, false)
        }
    }

    private fun openInWorkBenchBrowser(url: String) {
        if (!VideoGrabParser.isValidHttpUrl(url)) return
        val coreIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(CORE_PACKAGE_NAME)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openedCore = runCatching { startActivity(coreIntent) }.isSuccess
        if (!openedCore) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    companion object {
        const val CORE_PACKAGE_NAME = "com.workkit.workbench"
        const val EXTRA_INITIAL_URL = "initial_url"
        const val EXTRA_VIDEO_OUTPUT_DIR = "video_output_dir"
        const val EXTRA_AUDIO_OUTPUT_DIR = "audio_output_dir"
        const val EXTRA_AUTO_REGISTER_GALLERY = "auto_register_gallery"
        const val EXTRA_DARK_THEME = "dark_theme"
    }
}
