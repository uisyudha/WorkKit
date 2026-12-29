package com.workkit.workbench.feature.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

/**
 * Full-screen GeckoView Smart Browser shell (Phase 4 foundation).
 *
 * Uses a compact TOP toolbar only (no permanent browser bottom toolbar),
 * allowing websites like YouTube Mobile to own their bottom navigation cleanly.
 * No Android WebView fallback is used anywhere.
 */
@Composable
fun SmartBrowserScreen(
    runtime: GeckoRuntime,
    initialUrl: String,
    isPrivate: Boolean,
    onNavigateSubmit: (String) -> String,
    onCloseToHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = remember(isPrivate) {
        GeckoSession(
            GeckoSessionSettings.Builder()
                .usePrivateMode(isPrivate)
                .build()
        )
    }

    var currentUrl by remember { mutableStateOf(initialUrl) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var loadingProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }

    DisposableEffect(session, runtime) {
        session.open(runtime)
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    addressText = url
                }
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                isLoading = true
                loadingProgress = 10
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                loadingProgress = progress
                isLoading = progress in 1..99
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                isLoading = false
                loadingProgress = 100
            }
        }
        session.loadUri(initialUrl)
        onDispose {
            session.close()
        }
    }

    LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank() && initialUrl != currentUrl) {
            currentUrl = initialUrl
            addressText = initialUrl
            session.loadUri(initialUrl)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { session.goBack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                        )
                    }
                    OutlinedTextField(
                        value = addressText,
                        onValueChange = { addressText = it },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (addressText.isNotBlank()) {
                                    val resolved = onNavigateSubmit(addressText)
                                    session.loadUri(resolved)
                                }
                            }
                        ),
                    )
                    IconButton(
                        onClick = {
                            if (isLoading) session.stop() else session.reload()
                        }
                    ) {
                        Icon(
                            imageVector = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                            contentDescription = if (isLoading) "Hentikan" else "Muat ulang",
                        )
                    }
                    IconButton(onClick = onCloseToHome) {
                        Icon(
                            imageVector = Icons.Outlined.Home,
                            contentDescription = "Beranda WorkBench",
                        )
                    }
                }
                if (isLoading) {
                    LinearProgressIndicator(
                        progress = { loadingProgress.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                GeckoView(ctx).apply {
                    setSession(session)
                }
            },
            update = { view ->
                if (view.session != session) {
                    view.setSession(session)
                }
            },
        )
    }
}
