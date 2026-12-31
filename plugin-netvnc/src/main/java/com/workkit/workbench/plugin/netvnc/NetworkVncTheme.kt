package com.workkit.workbench.plugin.netvnc

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class NetVncSemanticColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val tileBlueBg: Color,
    val tileBlueFg: Color,
    val tileTealBg: Color,
    val tileTealFg: Color,
    val tileGreenBg: Color,
    val tileGreenFg: Color,
    val tileIndigoBg: Color,
    val tileIndigoFg: Color,
)

private val LightSemanticColors = NetVncSemanticColors(
    isDark = false,
    success = Color(0xFF239B62),
    successContainer = Color(0xFFE6F6EE),
    onSuccessContainer = Color(0xFF145E3B),
    warning = Color(0xFFE5A33B),
    warningContainer = Color(0xFFFDF4E3),
    onWarningContainer = Color(0xFF7A4F0B),
    tileBlueBg = Color(0xFFE6F4FE),
    tileBlueFg = Color(0xFF1565A8),
    tileTealBg = Color(0xFFE1F7F7),
    tileTealFg = Color(0xFF0E747A),
    tileGreenBg = Color(0xFFE0F7EF),
    tileGreenFg = Color(0xFF14835E),
    tileIndigoBg = Color(0xFFE9EEFC),
    tileIndigoFg = Color(0xFF2D55B8),
)

private val DarkSemanticColors = NetVncSemanticColors(
    isDark = true,
    success = Color(0xFF34B67A),
    successContainer = Color(0xFF123828),
    onSuccessContainer = Color(0xFF8AE1B7),
    warning = Color(0xFFF0B44C),
    warningContainer = Color(0xFF3D2B10),
    onWarningContainer = Color(0xFFFAD58A),
    tileBlueBg = Color(0xFF17364F),
    tileBlueFg = Color(0xFF7CC4FA),
    tileTealBg = Color(0xFF133A3E),
    tileTealFg = Color(0xFF6EE7EA),
    tileGreenBg = Color(0xFF123A2E),
    tileGreenFg = Color(0xFF6FE5BA),
    tileIndigoBg = Color(0xFF1D2D52),
    tileIndigoFg = Color(0xFF9CB8FF),
)

private val LocalNetVncSemanticColors = staticCompositionLocalOf { LightSemanticColors }

val WorkBenchColors: NetVncSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalNetVncSemanticColors.current

private val LightColors = lightColorScheme(
    primary = Color(0xFF1976B9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F2FD),
    onPrimaryContainer = Color(0xFF0F4C7A),
    secondary = Color(0xFF0F766E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF115E59),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF172033),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF172033),
    surfaceVariant = Color(0xFFEEF2F7),
    onSurfaceVariant = Color(0xFF657184),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF2F7),
    surfaceContainerHigh = Color(0xFFE4EAF3),
    surfaceContainerHighest = Color(0xFFCFD9E6),
    outline = Color(0xFF798699),
    outlineVariant = Color(0xFFDFE5EC),
    error = Color(0xFFD9534F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCEBEA),
    onErrorContainer = Color(0xFF8A2623),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF83C5F4),
    onPrimary = Color(0xFF0B2236),
    primaryContainer = Color(0xFF1B3B5A),
    onPrimaryContainer = Color(0xFFD3ECFD),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = Color(0xFF99F6E4),
    background = Color(0xFF101722),
    onBackground = Color(0xFFEDF3FA),
    surface = Color(0xFF101722),
    onSurface = Color(0xFFEDF3FA),
    surfaceVariant = Color(0xFF202D40),
    onSurfaceVariant = Color(0xFFA8B5C5),
    surfaceContainerLowest = Color(0xFF0B1018),
    surfaceContainerLow = Color(0xFF192433),
    surfaceContainer = Color(0xFF202D40),
    surfaceContainerHigh = Color(0xFF27364D),
    surfaceContainerHighest = Color(0xFF30425D),
    outline = Color(0xFF6E8098),
    outlineVariant = Color(0xFF2A394F),
    error = Color(0xFFEA6E6A),
    onError = Color(0xFF3B0B0A),
    errorContainer = Color(0xFF3F1B1D),
    onErrorContainer = Color(0xFFF7B3B1),
)

@Composable
fun NetworkVncTheme(
    darkTheme: Boolean = false,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(
        LocalNetVncSemanticColors provides if (darkTheme) DarkSemanticColors else LightSemanticColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}

@Composable
fun WorkBenchModuleTopBar(
    title: String,
    subtitle: String = "WorkBench",
    onBackToWorkBench: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackToWorkBench) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}
