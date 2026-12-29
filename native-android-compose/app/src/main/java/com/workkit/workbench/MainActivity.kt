package com.workkit.workbench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.workkit.workbench.core.navigation.WorkBenchAppRoot
import com.workkit.workbench.feature.browser.GeckoRuntimeHolder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var geckoRuntimeHolder: GeckoRuntimeHolder

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorkBenchAppRoot(
                geckoRuntimeHolder = geckoRuntimeHolder,
                onExitApp = { finish() },
            )
        }
    }
}
