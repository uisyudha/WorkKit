package com.workkit.workbench.feature.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.BrowserHistoryDao
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.LogEntryDao
import com.workkit.workbench.core.database.QuickAccessDao
import com.workkit.workbench.core.datastore.LegacyStorageMigrator
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.AppLogEntry
import com.workkit.workbench.domain.model.BrowserHistoryItem
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DownloadItem
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.MediaTaskItem
import com.workkit.workbench.domain.model.QuickAccessShortcut
import com.workkit.workbench.domain.model.SearchEngineId
import com.workkit.workbench.domain.model.TaskStatus
import com.workkit.workbench.domain.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.net.URI
import java.util.UUID
import javax.inject.Inject

data class WorkBenchUiState(
    val preferences: UserPreferences = UserPreferences(),
    val shortcuts: List<QuickAccessShortcut> = emptyList(),
    val history: List<BrowserHistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val mediaTasks: List<MediaTaskItem> = emptyList(),
    val logs: List<AppLogEntry> = emptyList(),
    val settingsOpen: Boolean = false,
    val logModuleFilter: String = "ALL",
) {
    val activeDownloadCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.CONNECTING ||
                it.status == DownloadStatus.DOWNLOADING
        }

    val activeTaskCount: Int
        get() = mediaTasks.count { it.status == TaskStatus.RUNNING }

    val effectiveSearchEngine: SearchEngineId
        get() = if (preferences.privacyMode) SearchEngineId.DUCKDUCKGO else preferences.searchEngine
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesDataStore: UserPreferencesDataStore,
    private val quickAccessDao: QuickAccessDao,
    private val browserHistoryDao: BrowserHistoryDao,
    private val downloadDao: DownloadDao,
    private val mediaTaskDao: MediaTaskDao,
    private val logEntryDao: LogEntryDao,
    private val appLogger: AppLogger,
    private val legacyStorageMigrator: LegacyStorageMigrator,
) : ViewModel() {

    private val settingsOpen = MutableStateFlow(false)
    private val logModuleFilter = MutableStateFlow("ALL")

    init {
        viewModelScope.launch {
            legacyStorageMigrator.ensureDefaultsAndMigrateLegacy()
        }
    }

    val uiState: StateFlow<WorkBenchUiState> = combine(
        preferencesDataStore.preferences,
        quickAccessDao.observeAll(),
        browserHistoryDao.observeRecent(100),
        downloadDao.observeAll(),
        mediaTaskDao.observeAll(),
        logEntryDao.observeRecent(250),
        settingsOpen,
        logModuleFilter,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val prefs = values[0] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val shortcuts = (values[1] as List<com.workkit.workbench.core.database.QuickAccessEntity>).map {
            QuickAccessShortcut(it.id, it.label, it.url, it.brandKey)
        }
        @Suppress("UNCHECKED_CAST")
        val history = (values[2] as List<com.workkit.workbench.core.database.BrowserHistoryEntity>).map {
            BrowserHistoryItem(it.id, it.url, it.title, it.domain, it.visitedAt)
        }
        @Suppress("UNCHECKED_CAST")
        val downloads = (values[3] as List<com.workkit.workbench.core.database.DownloadEntity>).map {
            val st = DownloadStatus.entries.firstOrNull { s -> s.name == it.status } ?: DownloadStatus.QUEUED
            DownloadItem(
                it.id, it.title, it.filename, it.url, it.source, st,
                it.progress, it.downloadedBytes, it.totalBytes, it.supportsRange,
                it.targetDir, it.errorMessage, it.createdAt,
            )
        }
        @Suppress("UNCHECKED_CAST")
        val tasks = (values[4] as List<com.workkit.workbench.core.database.MediaTaskEntity>).map {
            val st = TaskStatus.entries.firstOrNull { s -> s.name == it.status } ?: TaskStatus.RUNNING
            MediaTaskItem(it.id, it.tool, it.filename, it.detailLabel, it.progress, st, it.errorMessage, it.createdAt)
        }
        @Suppress("UNCHECKED_CAST")
        val logs = (values[5] as List<com.workkit.workbench.core.database.LogEntryEntity>).map {
            val lv = LogLevel.entries.firstOrNull { l -> l.name == it.level } ?: LogLevel.INFO
            AppLogEntry(it.id, it.module, it.eventType, it.message, lv, it.errorDetail, it.timestamp)
        }
        WorkBenchUiState(
            preferences = prefs,
            shortcuts = shortcuts,
            history = history,
            downloads = downloads,
            mediaTasks = tasks,
            logs = logs,
            settingsOpen = values[6] as Boolean,
            logModuleFilter = values[7] as String,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WorkBenchUiState(),
    )

    fun setSettingsOpen(open: Boolean) {
        settingsOpen.value = open
    }

    fun setLogModuleFilter(module: String) {
        logModuleFilter.value = module
    }

    fun toggleDarkTheme() {
        val next = !uiState.value.preferences.darkTheme
        viewModelScope.launch { preferencesDataStore.setDarkTheme(next) }
    }

    fun setAdShieldEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesDataStore.setAdShieldEnabled(enabled)
            appLogger.log("Smart Browser", "AD_SHIELD", if (enabled) "AdShield diaktifkan" else "AdShield dinonaktifkan")
        }
    }

    fun setPrivacyMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesDataStore.setPrivacyMode(enabled)
            appLogger.log(
                "Smart Browser",
                "PRIVACY_MODE",
                if (enabled) "Mode Privasi aktif (mesin pencari DuckDuckGo)" else "Mode Privasi nonaktif"
            )
        }
    }

    fun setSearchEngine(engine: SearchEngineId) {
        viewModelScope.launch {
            preferencesDataStore.setSearchEngine(engine)
            appLogger.log("Smart Browser", "SEARCH_ENGINE", "Mesin pencari default: ${engine.label}")
        }
    }

    fun updateDohConfig(config: DohConfig) {
        viewModelScope.launch {
            preferencesDataStore.setDohConfig(config)
            appLogger.log(
                "Smart Browser",
                "DOH_CONFIG",
                if (config.enabled) "DoH aktif (${config.provider.label})" else "DoH nonaktif"
            )
        }
    }

    fun setWifiOnlyDownloads(wifiOnly: Boolean) {
        viewModelScope.launch { preferencesDataStore.setWifiOnlyDownloads(wifiOnly) }
    }

    fun recordBrowserNavigation(rawInput: String): String {
        val trimmed = rawInput.trim()
        val resolvedUrl = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "${uiState.value.effectiveSearchEngine.queryUrlPrefix}${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
        val host = runCatching { URI(resolvedUrl).host ?: resolvedUrl }.getOrDefault(resolvedUrl)
        viewModelScope.launch {
            if (!uiState.value.preferences.privacyMode) {
                browserHistoryDao.upsert(
                    com.workkit.workbench.core.database.BrowserHistoryEntity(
                        id = UUID.randomUUID().toString(),
                        url = resolvedUrl,
                        title = host,
                        domain = host.removePrefix("www."),
                        visitedAt = System.currentTimeMillis(),
                    )
                )
            }
            appLogger.log("Smart Browser", "NAVIGATE", "Membuka $host")
        }
        return resolvedUrl
    }

    fun clearLogs() {
        viewModelScope.launch { appLogger.clearAll() }
    }

    fun clearHistory() {
        viewModelScope.launch {
            browserHistoryDao.clearAll()
            appLogger.log("Smart Browser", "HISTORY_CLEAR", "Riwayat browser dihapus")
        }
    }

    fun cancelDownload(id: String) {
        viewModelScope.launch {
            downloadDao.updateStatus(id, DownloadStatus.CANCELLED.name)
            appLogger.log("Download Manager", "CANCEL", "Unduhan dibatalkan ($id)", LogLevel.WARNING)
        }
    }
}
