package com.workkit.workbench.plugin.videograb

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class PluginSemanticColors(
    val tileBlueBg: Color,
    val tileBlueFg: Color,
    val tileTealBg: Color,
    val tileTealFg: Color,
    val tileGreenBg: Color,
    val tileGreenFg: Color,
)

private val LightPluginSemantic = PluginSemanticColors(
    tileBlueBg = Color(0xFFE6F4FE),
    tileBlueFg = Color(0xFF1565A8),
    tileTealBg = Color(0xFFE1F7F7),
    tileTealFg = Color(0xFF0E747A),
    tileGreenBg = Color(0xFFE0F7EF),
    tileGreenFg = Color(0xFF14835E),
)

private val DarkPluginSemantic = PluginSemanticColors(
    tileBlueBg = Color(0xFF17364F),
    tileBlueFg = Color(0xFF7CC4FA),
    tileTealBg = Color(0xFF133A3E),
    tileTealFg = Color(0xFF6EE7EA),
    tileGreenBg = Color(0xFF123A2E),
    tileGreenFg = Color(0xFF6FE5BA),
)

private val LocalPluginSemanticColors = staticCompositionLocalOf { LightPluginSemantic }

val PluginColors: PluginSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalPluginSemanticColors.current

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1976B9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F2FD),
    onPrimaryContainer = Color(0xFF0F4C7A),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF172033),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF172033),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF2F7),
    surfaceContainerHigh = Color(0xFFE4EAF3),
    surfaceContainerHighest = Color(0xFFCFD9E6),
    onSurfaceVariant = Color(0xFF657184),
    outlineVariant = Color(0xFFDFE5EC),
    error = Color(0xFFD9534F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCEBEA),
    onErrorContainer = Color(0xFF8A2623),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF83C5F4),
    onPrimary = Color(0xFF0B2236),
    primaryContainer = Color(0xFF1B3B5A),
    onPrimaryContainer = Color(0xFFD3ECFD),
    background = Color(0xFF101722),
    onBackground = Color(0xFFEDF3FA),
    surface = Color(0xFF101722),
    onSurface = Color(0xFFEDF3FA),
    surfaceContainerLowest = Color(0xFF0B1018),
    surfaceContainerLow = Color(0xFF192433),
    surfaceContainer = Color(0xFF202D40),
    surfaceContainerHigh = Color(0xFF27364D),
    surfaceContainerHighest = Color(0xFF30425D),
    onSurfaceVariant = Color(0xFFA8B5C5),
    outlineVariant = Color(0xFF2A394F),
    error = Color(0xFFEA6E6A),
    onError = Color(0xFF3B0B0A),
    errorContainer = Color(0xFF3F1B1D),
    onErrorContainer = Color(0xFFF7B3B1),
)

@Composable
fun VideoGrabPluginTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalPluginSemanticColors provides if (darkTheme) DarkPluginSemantic else LightPluginSemantic,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            content = content,
        )
    }
}
