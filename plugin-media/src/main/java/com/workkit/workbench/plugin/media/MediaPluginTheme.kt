package com.workkit.workbench.plugin.media

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class LogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

enum class TaskStatus {
    QUEUED,
    RUNNING,
    SUCCESS,
    FAILED,
}

data class MediaTaskEntity(
    val id: String,
    val tool: String,
    val filename: String,
    val detailLabel: String,
    val progress: Int,
    val status: String,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Lightweight standalone task recorder used inside :plugin-media so it does not require Room.
 */
class MediaTaskDao {
    private val tasks = LinkedHashMap<String, MediaTaskEntity>()

    suspend fun upsert(entity: MediaTaskEntity) {
        synchronized(tasks) {
            tasks[entity.id] = entity
        }
    }

    suspend fun updateProgress(
        id: String,
        status: String,
        progress: Int,
        errorMessage: String? = null,
    ) {
        synchronized(tasks) {
            val prev = tasks[id] ?: return
            tasks[id] = prev.copy(
                status = status,
                progress = progress,
                errorMessage = errorMessage,
            )
        }
    }
}

class AppLogger {
    fun log(
        module: String,
        action: String,
        message: String,
        level: LogLevel = LogLevel.INFO,
        errorDetail: String? = null,
    ) {
        val tag = "WorkBenchMedia/$module"
        val line = if (errorDetail.isNullOrBlank()) {
            "[$action] $message"
        } else {
            "[$action] $message | $errorDetail"
        }
        when (level) {
            LogLevel.ERROR -> Log.e(tag, line)
            LogLevel.WARNING -> Log.w(tag, line)
            LogLevel.SUCCESS, LogLevel.INFO -> Log.i(tag, line)
        }
    }
}

@Immutable
data class MediaSemanticColors(
    val isDark: Boolean,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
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

private val LightSemanticColors = MediaSemanticColors(
    isDark = false,
    success = Color(0xFF239B62),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE6F6EE),
    onSuccessContainer = Color(0xFF145E3B),
    warning = Color(0xFFE5A33B),
    onWarning = Color(0xFF382504),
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

private val DarkSemanticColors = MediaSemanticColors(
    isDark = true,
    success = Color(0xFF34B67A),
    onSuccess = Color(0xFF072919),
    successContainer = Color(0xFF123828),
    onSuccessContainer = Color(0xFF8AE1B7),
    warning = Color(0xFFF0B44C),
    onWarning = Color(0xFF332004),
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

private val LocalMediaSemanticColors = staticCompositionLocalOf { LightSemanticColors }

val WorkBenchColors: MediaSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMediaSemanticColors.current

private val LightColors = lightColorScheme(
    primary = Color(0xFF1976B9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F2FD),
    onPrimaryContainer = Color(0xFF0F4C7A),
    secondary = Color(0xFF526579),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3F2FD),
    onSecondaryContainer = Color(0xFF155E94),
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
    secondary = Color(0xFFA8B5C5),
    onSecondary = Color(0xFF101722),
    secondaryContainer = Color(0xFF203146),
    onSecondaryContainer = Color(0xFF83C5F4),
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
fun MediaPluginTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalMediaSemanticColors provides if (darkTheme) DarkSemanticColors else LightSemanticColors,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content,
        )
    }
}

@Composable
fun CompactTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    showDivider: Boolean = true,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .padding(
                        start = if (navigationIcon != null) 4.dp else 14.dp,
                        end = 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (navigationIcon != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(end = 2.dp),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
                            navigationIcon()
                        }
                    }
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    ProvideTextStyle(
                        value = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp,
                        ),
                    ) {
                        title()
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    content = actions,
                )
            }
            if (showDivider) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}
