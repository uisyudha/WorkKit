package com.workkit.workbench.feature.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.BookmarkDao
import com.workkit.workbench.core.database.BookmarkEntity
import com.workkit.workbench.core.database.BrowserHistoryDao
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.LogEntryDao
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.QuickAccessDao
import com.workkit.workbench.core.datastore.LegacyStorageMigrator
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.AppLogEntry
import com.workkit.workbench.domain.model.BookmarkItem
import com.workkit.workbench.domain.model.BrowserHistoryItem
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DownloadItem
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.MediaTaskItem
import com.workkit.workbench.domain.model.QuickAccessShortcut
import com.workkit.workbench.domain.model.SearchEngineId
import com.workkit.workbench.domain.model.TaskStatus
import com.workkit.workbench.domain.model.ToolId
import com.workkit.workbench.domain.model.UserPreferences
import com.workkit.workbench.feature.browser.DohDiagnosticClient
import com.workkit.workbench.feature.browser.DohTestOutcome
import com.workkit.workbench.feature.browser.GeckoRuntimeHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject

data class WorkBenchUiState(
    val preferences: UserPreferences = UserPreferences(),
    val shortcuts: List<QuickAccessShortcut> = emptyList(),
    val history: List<BrowserHistoryItem> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val mediaTasks: List<MediaTaskItem> = emptyList(),
    val logs: List<AppLogEntry> = emptyList(),
    val settingsOpen: Boolean = false,
    val logModuleFilter: String = "ALL",
    val dohTesting: Boolean = false,
    val dohTestOutcome: DohTestOutcome? = null,
    val dohRestartRequired: Boolean = false,
) {
    val activeDownloadCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.CONNECTING ||
                it.status == DownloadStatus.DOWNLOADING
        }

    val activeTaskCount: Int
        get() = mediaTasks.count { it.status == TaskStatus.RUNNING }

    val errorLogCount: Int
        get() = logs.count { it.level == LogLevel.ERROR }

    val effectiveSearchEngine: SearchEngineId
        get() = if (preferences.privacyMode) SearchEngineId.DUCKDUCKGO else preferences.searchEngine
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesDataStore: UserPreferencesDataStore,
    private val quickAccessDao: QuickAccessDao,
    private val browserHistoryDao: BrowserHistoryDao,
    private val bookmarkDao: BookmarkDao,
    private val downloadDao: DownloadDao,
    private val mediaTaskDao: MediaTaskDao,
    private val logEntryDao: LogEntryDao,
    private val appLogger: AppLogger,
    private val legacyStorageMigrator: LegacyStorageMigrator,
    private val dohDiagnosticClient: DohDiagnosticClient,
    private val geckoRuntimeHolder: GeckoRuntimeHolder,
) : ViewModel() {

    private val settingsOpen = MutableStateFlow(false)
    private val logModuleFilter = MutableStateFlow("ALL")
    private val dohTesting = MutableStateFlow(false)
    private val dohTestOutcome = MutableStateFlow<DohTestOutcome?>(null)
    private val dohPersistMutex = Mutex()
    @Volatile
    private var pendingDohConfig: DohConfig? = null
    @Volatile
    private var lastPersistedDohConfig: DohConfig? = null

    init {
        viewModelScope.launch {
            legacyStorageMigrator.ensureDefaultsAndMigrateLegacy()
        }
    }

    private val shortcutsFlow = quickAccessDao.observeAll()
        .distinctUntilChanged()
        .map { list ->
            list.map { QuickAccessShortcut(it.id, it.label, it.url, it.brandKey) }
        }
        .flowOn(Dispatchers.Default)

    private val historyFlow = browserHistoryDao.observeRecent(100)
        .distinctUntilChanged()
        .map { list ->
            list.map { BrowserHistoryItem(it.id, it.url, it.title, it.domain, it.visitedAt) }
        }
        .flowOn(Dispatchers.Default)

    private val bookmarksFlow = bookmarkDao.observeAll()
        .distinctUntilChanged()
        .map { list ->
            list.map { BookmarkItem(it.id, it.url, it.title, it.createdAt) }
        }
        .flowOn(Dispatchers.Default)

    private val downloadsFlow = downloadDao.observeAll()
        .distinctUntilChanged()
        .map { list ->
            list.map {
                val st = DownloadStatus.entries.firstOrNull { s -> s.name == it.status } ?: DownloadStatus.QUEUED
                DownloadItem(
                    it.id, it.title, it.filename, it.url, it.source, st,
                    it.progress, it.downloadedBytes, it.totalBytes, it.supportsRange,
                    it.targetDir, it.errorMessage, it.createdAt,
                )
            }
        }
        .flowOn(Dispatchers.Default)

    private val mediaTasksFlow = mediaTaskDao.observeAll()
        .distinctUntilChanged()
        .map { list ->
            list.map {
                val st = TaskStatus.entries.firstOrNull { s -> s.name == it.status } ?: TaskStatus.RUNNING
                MediaTaskItem(it.id, it.tool, it.filename, it.detailLabel, it.progress, st, it.errorMessage, it.createdAt)
            }
        }
        .flowOn(Dispatchers.Default)

    private val logsFlow = logEntryDao.observeRecent(250)
        .distinctUntilChanged()
        .map { list ->
            list.map {
                val lv = LogLevel.entries.firstOrNull { l -> l.name == it.level } ?: LogLevel.INFO
                AppLogEntry(it.id, it.module, it.eventType, it.message, lv, it.errorDetail, it.timestamp)
            }
        }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<WorkBenchUiState> = combine(
        preferencesDataStore.preferences.distinctUntilChanged(),
        shortcutsFlow,
        historyFlow,
        bookmarksFlow,
        downloadsFlow,
        mediaTasksFlow,
        logsFlow,
        settingsOpen,
        logModuleFilter,
        dohTesting,
        dohTestOutcome,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val prefs = values[0] as UserPreferences
        @Suppress("UNCHECKED_CAST")
        val shortcuts = values[1] as List<QuickAccessShortcut>
        @Suppress("UNCHECKED_CAST")
        val history = values[2] as List<BrowserHistoryItem>
        @Suppress("UNCHECKED_CAST")
        val bookmarks = values[3] as List<BookmarkItem>
        @Suppress("UNCHECKED_CAST")
        val downloads = values[4] as List<DownloadItem>
        @Suppress("UNCHECKED_CAST")
        val tasks = values[5] as List<MediaTaskItem>
        @Suppress("UNCHECKED_CAST")
        val logs = values[6] as List<AppLogEntry>
        WorkBenchUiState(
            preferences = prefs,
            shortcuts = shortcuts,
            history = history,
            bookmarks = bookmarks,
            downloads = downloads,
            mediaTasks = tasks,
            logs = logs,
            settingsOpen = values[7] as Boolean,
            logModuleFilter = values[8] as String,
            dohTesting = values[9] as Boolean,
            dohTestOutcome = values[10] as DohTestOutcome?,
            dohRestartRequired = geckoRuntimeHolder.isDohRestartRequired(prefs.dohConfig),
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
        pendingDohConfig = config
        geckoRuntimeHolder.updateCachedDohConfig(config)
        viewModelScope.launch {
            dohPersistMutex.withLock {
                while (true) {
                    val target = pendingDohConfig ?: break
                    val alreadyPersisted = lastPersistedDohConfig == target
                    if (alreadyPersisted) break
                    val persisted = withContext(NonCancellable) {
                        preferencesDataStore.setDohConfig(target)
                        withContext(Dispatchers.IO) {
                            geckoRuntimeHolder.persistDohConfigForNextRuntime(target)
                        }
                    }
                    if (persisted) {
                        lastPersistedDohConfig = target
                        appLogger.log(
                            "Smart Browser",
                            "DOH_CONFIG",
                            if (target.enabled) "DoH ${target.provider.label} (strict=${target.strictMode})" else "DoH nonaktif"
                        )
                    } else {
                        appLogger.log(
                            "Smart Browser",
                            "DOH_CONFIG",
                            "Gagal menyimpan konfigurasi DoH ke disk",
                            LogLevel.WARNING,
                        )
                        break
                    }
                    // Exit once no newer config arrived while writing.
                    if (pendingDohConfig == target) break
                }
            }
        }
    }

    fun runDohTest() {
        if (dohTesting.value) return
        val cfg = uiState.value.preferences.dohConfig
        viewModelScope.launch {
            dohTesting.value = true
            val outcome = dohDiagnosticClient.testConnection(cfg, "example.com")
            dohTestOutcome.value = outcome
            dohTesting.value = false
            appLogger.log(
                "Smart Browser",
                "DOH_TEST",
                if (outcome.ok) "DoH OK: ${outcome.resolvedIps.joinToString()} (${outcome.latencyMs} ms)"
                else "DoH gagal: ${outcome.error}",
                level = if (outcome.ok) LogLevel.SUCCESS else LogLevel.WARNING,
            )
        }
    }

    fun setWifiOnlyDownloads(wifiOnly: Boolean) {
        viewModelScope.launch { preferencesDataStore.setWifiOnlyDownloads(wifiOnly) }
    }

    fun setMaxConcurrentDownloads(count: Int) {
        viewModelScope.launch { preferencesDataStore.setMaxConcurrentDownloads(count) }
    }

    fun setOutputDirs(downloadDir: String, videoDir: String, audioDir: String) {
        viewModelScope.launch {
            preferencesDataStore.setOutputDirs(downloadDir, videoDir, audioDir)
            appLogger.log("Settings", "OUTPUT_DIRS", "Folder output diperbarui")
        }
    }

    fun setAutoRegisterGallery(enabled: Boolean) {
        viewModelScope.launch { preferencesDataStore.setAutoRegisterGallery(enabled) }
    }

    fun setModuleEnabled(toolId: ToolId, enabled: Boolean) {
        if (toolId == ToolId.SMART_BROWSER) return
        viewModelScope.launch {
            preferencesDataStore.setModuleEnabled(toolId.name, enabled)
            appLogger.log(
                "Plugin Manager",
                "MODULE_TOGGLE",
                "${toolId.displayName}: ${if (enabled) "diaktifkan" else "disembunyikan"}",
            )
        }
    }

    fun setPluginManifestUrl(url: String) {
        viewModelScope.launch {
            preferencesDataStore.setPluginManifestUrl(url.trim())
            appLogger.log("Plugin Manager", "CATALOG_URL", "Sumber katalog GitHub diperbarui")
        }
    }

    fun setFilterListEnabled(listKey: String, enabled: Boolean) {
        viewModelScope.launch {
            preferencesDataStore.setFilterListEnabled(listKey, enabled)
            appLogger.log(
                "Smart Browser",
                "FILTER_LIST",
                "$listKey: ${if (enabled) "diaktifkan" else "dinonaktifkan"}",
            )
        }
    }

    fun addAdBlockException(rawHost: String): Boolean {
        val host = com.workkit.workbench.feature.browser.AdBlockEngine.normalizeExceptionHost(rawHost)
            ?: return false
        viewModelScope.launch {
            preferencesDataStore.addAdBlockException(host)
            appLogger.log("Smart Browser", "ADBLOCK_ALLOW", "Situs dikecualikan: $host")
        }
        return true
    }

    fun removeAdBlockException(host: String) {
        viewModelScope.launch {
            preferencesDataStore.removeAdBlockException(host)
            appLogger.log("Smart Browser", "ADBLOCK_DENY", "Pengecualian dihapus: $host")
        }
    }

    fun resolveBrowserInput(rawInput: String): String {
        val trimmed = rawInput.trim()
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "${uiState.value.effectiveSearchEngine.queryUrlPrefix}${URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    fun recordBrowserNavigation(rawInput: String): String {
        val resolvedUrl = resolveBrowserInput(rawInput)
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

    fun toggleBookmark(url: String, title: String) {
        viewModelScope.launch {
            val existing = uiState.value.bookmarks.firstOrNull { it.url == url }
            if (existing != null) {
                bookmarkDao.deleteById(existing.id)
                appLogger.log("Smart Browser", "BOOKMARK_REMOVE", "Bookmark dihapus: $title")
            } else {
                bookmarkDao.upsert(
                    BookmarkEntity(
                        id = "bm_${UUID.randomUUID().toString().take(8)}",
                        url = url,
                        title = title.ifBlank { url },
                        createdAt = System.currentTimeMillis(),
                    )
                )
                appLogger.log("Smart Browser", "BOOKMARK_ADD", "Bookmark disimpan: $title")
            }
        }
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

    fun addShortcut(label: String, rawUrl: String) {
        val cleanLabel = label.trim()
        val normalizedUrl = normalizeShortcutUrl(rawUrl) ?: return
        if (cleanLabel.isEmpty()) return
        viewModelScope.launch {
            val order = (uiState.value.shortcuts.size)
            quickAccessDao.upsertAll(
                listOf(
                    com.workkit.workbench.core.database.QuickAccessEntity(
                        id = "qa_${UUID.randomUUID().toString().take(8)}",
                        label = cleanLabel,
                        url = normalizedUrl,
                        brandKey = inferBrandKey(normalizedUrl),
                        sortOrder = order,
                    )
                )
            )
            appLogger.log("Smart Browser", "SHORTCUT_ADD", "Pintasan ditambahkan: $cleanLabel")
        }
    }

    fun updateShortcut(id: String, label: String, rawUrl: String) {
        val cleanLabel = label.trim()
        val normalizedUrl = normalizeShortcutUrl(rawUrl) ?: return
        if (cleanLabel.isEmpty()) return
        val existingIdx = uiState.value.shortcuts.indexOfFirst { it.id == id }
        val existingBrand = inferBrandKey(normalizedUrl).takeIf { it != "custom" }
            ?: uiState.value.shortcuts.getOrNull(existingIdx)?.brandKey
            ?: "custom"
        val order = if (existingIdx >= 0) existingIdx else uiState.value.shortcuts.size
        viewModelScope.launch {
            quickAccessDao.upsertAll(
                listOf(
                    com.workkit.workbench.core.database.QuickAccessEntity(
                        id = id,
                        label = cleanLabel,
                        url = normalizedUrl,
                        brandKey = existingBrand,
                        sortOrder = order,
                    )
                )
            )
            appLogger.log("Smart Browser", "SHORTCUT_UPDATE", "Pintasan diperbarui: $cleanLabel")
        }
    }

    fun deleteShortcut(id: String) {
        viewModelScope.launch {
            quickAccessDao.deleteById(id)
            appLogger.log("Smart Browser", "SHORTCUT_DELETE", "Pintasan dihapus ($id)")
        }
    }

    fun resetShortcuts() {
        viewModelScope.launch {
            uiState.value.shortcuts.forEach { quickAccessDao.deleteById(it.id) }
            quickAccessDao.upsertAll(LegacyStorageMigrator.DEFAULT_SHORTCUTS)
            appLogger.log("Smart Browser", "SHORTCUT_RESET", "Pintasan dikembalikan ke default")
        }
    }

    private fun inferBrandKey(url: String): String {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return when {
            host.contains("music.youtube.") -> "youtube_music"
            host.contains("youtube.") || host == "youtu.be" -> "youtube"
            host.contains("spotify.") -> "spotify"
            host.contains("google.") -> "google"
            host.contains("wikipedia.") -> "wikipedia"
            host.contains("bpjs-kesehatan.") -> "jkn"
            else -> "custom"
        }
    }

    private fun normalizeShortcutUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        return if (uri.host.isNullOrBlank()) null else withScheme
    }
}
