package com.workkit.workbench.feature.browser

import android.content.Context
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.BrowserHistoryDao
import com.workkit.workbench.core.database.BrowserHistoryEntity
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.feature.downloads.DownloadManagerController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebResponse
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class DetectedMediaItem(
    val id: String,
    val url: String,
    val pageUrl: String,
    val title: String,
    val kind: String,
    val detectedAt: Long,
)

data class BrowserTabUiState(
    val id: String,
    val title: String,
    val url: String,
    val isPrivate: Boolean,
    val desktopMode: Boolean,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val blockedAds: Int = 0,
    val blockedPopups: Int = 0,
    val blockedRedirects: Int = 0,
    val detectedMedia: List<DetectedMediaItem> = emptyList(),
)

data class ContextMenuItemState(
    val linkUri: String? = null,
    val srcUri: String? = null,
    val title: String? = null,
    val altText: String? = null,
    val elementType: Int = 0,
) {
    val primaryUrl: String?
        get() = linkUri?.takeIf { it.isNotBlank() } ?: srcUri?.takeIf { it.isNotBlank() }
}

data class MiniPlayerState(
    val isVisible: Boolean = false,
    val isPlaying: Boolean = false,
    val queue: List<DetectedMediaItem> = emptyList(),
    val activeIndex: Int = 0,
) {
    val currentItem: DetectedMediaItem?
        get() = queue.getOrNull(activeIndex)
}

data class BrowserTabsSnapshot(
    val tabs: List<BrowserTabUiState> = emptyList(),
    val activeTabId: String? = null,
    val recentlyClosed: List<PersistedTabRecord> = emptyList(),
    val filterRuleCount: Int = AdBlockEngine.BUNDLED_DOMAINS.size,
    val filterLastUpdatedMs: Long = 0L,
    val updatingFilters: Boolean = false,
    val filterUpdateProgress: FilterUpdateProgress = FilterUpdateProgress(),
    val shieldLoggingEnabled: Boolean = true,
    val recentShieldLogs: List<ShieldBlockLogEntry> = emptyList(),
    val statusNotice: String? = null,
    val contextMenuItem: ContextMenuItemState? = null,
    val miniPlayer: MiniPlayerState = MiniPlayerState(),
    val domShieldInstalled: Boolean = false,
    val isFullscreen: Boolean = false,
    val fullscreenTabId: String? = null,
    val isMediaPlaying: Boolean = false,
    val sessionVersion: Int = 0,
) {
    val activeTab: BrowserTabUiState?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
}

/**
 * Owns live GeckoSession instances across the entire app lifetime so switching
 * between Browser, Tools, Queue, and Logs preserves open tabs and page state,
 * while persisting non-private tabs across process restarts via [BrowserTabStore].
 */
@Singleton
class BrowserTabManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val runtimeHolder: GeckoRuntimeHolder,
    private val adBlockEngine: AdBlockEngine,
    private val preferencesDataStore: UserPreferencesDataStore,
    private val browserHistoryDao: BrowserHistoryDao,
    private val browserTabStore: BrowserTabStore,
    private val downloadManagerController: DownloadManagerController,
    private val appLogger: AppLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sessions = LinkedHashMap<String, GeckoSession>()
    private val popupOpenerUrls = HashMap<String, String>()
    private val autoRecoverTimestamps = HashMap<String, ArrayDeque<Long>>()
    private val lastRecordedHistoryUrlByTab = HashMap<String, String>()
    @Volatile
    private var lastPushedShieldConfig: Pair<Boolean, Set<String>>? = null
    private var persistJob: Job? = null
    private var pendingClearMediaJob: Job? = null

    @Volatile
    private var activeMediaSession: MediaSession? = null

    @Volatile
    private var activeMediaTabId: String? = null

    @Volatile
    private var activeMediaTitle: String = ""

    @Volatile
    private var activeMediaArtist: String = ""

    @Volatile
    private var activeMediaDurationMs: Long = -1L

    @Volatile
    private var activeMediaPositionMs: Long = 0L

    @Volatile
    private var activeMediaRate: Float = 1f

    @Volatile
    private var activeMediaFeatures: Long = 0L

    @Volatile
    private var lastSyncedDurationMs: Long = -1L

    @Volatile
    private var lastSyncedPositionMs: Long = -1L

    @Volatile
    private var lastSyncedRate: Float = 1f

    @Volatile
    private var lastPositionSyncAtMs: Long = 0L

    @Volatile
    private var adShieldEnabled: Boolean = true

    @Volatile
    private var enabledFilterLists: Set<String> = com.workkit.workbench.domain.model.FilterListId.DEFAULT_ENABLED_KEYS

    @Volatile
    private var adBlockExceptions: Set<String> = emptySet()

    @Volatile
    private var shieldLoggingEnabled: Boolean = true

    private var filterUpdateJob: Job? = null

    private val _state = MutableStateFlow(BrowserTabsSnapshot())
    val state: StateFlow<BrowserTabsSnapshot> = _state.asStateFlow()

    init {
        scope.launch {
            adBlockEngine.ensureInitialized()
            _state.update {
                it.copy(
                    filterRuleCount = adBlockEngine.getRuleCount(),
                    filterLastUpdatedMs = adBlockEngine.getLastUpdatedAtMs(),
                )
            }
        }
        scope.launch {
            val persisted = browserTabStore.load()
            if (persisted.tabs.isNotEmpty() || persisted.recentlyClosed.isNotEmpty()) {
                _state.update { current ->
                    if (current.tabs.isEmpty()) {
                        val restoredTabs = persisted.tabs.map { rec ->
                            BrowserTabUiState(
                                id = rec.id,
                                title = rec.title.ifBlank { hostOf(rec.url) },
                                url = rec.url,
                                isPrivate = false,
                                desktopMode = rec.desktopMode,
                            )
                        }
                        val active = restoredTabs.firstOrNull { it.id == persisted.activeTabId }?.id
                            ?: restoredTabs.lastOrNull()?.id
                        current.copy(
                            tabs = restoredTabs,
                            activeTabId = active,
                            recentlyClosed = persisted.recentlyClosed,
                        )
                    } else {
                        current.copy(
                            recentlyClosed = (current.recentlyClosed + persisted.recentlyClosed)
                                .distinctBy { it.id }
                                .take(BrowserTabStore.MAX_RECENTLY_CLOSED),
                        )
                    }
                }
            }
        }
        scope.launch {
            preferencesDataStore.preferences.collect { prefs ->
                adShieldEnabled = prefs.adShieldEnabled
                enabledFilterLists = prefs.enabledFilterLists
                adBlockExceptions = prefs.adBlockExceptions
                runtimeHolder.updateCachedConfig(
                    adShieldEnabled = prefs.adShieldEnabled,
                    adBlockExceptions = prefs.adBlockExceptions,
                    dohConfig = prefs.dohConfig,
                )
                val shieldConfig = prefs.adShieldEnabled to prefs.adBlockExceptions
                if (lastPushedShieldConfig != shieldConfig) {
                    val submitted = runtimeHolder.pushShieldConfig(prefs.adShieldEnabled, prefs.adBlockExceptions)
                    if (submitted) {
                        lastPushedShieldConfig = shieldConfig
                    }
                }
                val installed = runtimeHolder.isDomShieldInstalled()
                if (_state.value.domShieldInstalled != installed) {
                    _state.update { it.copy(domShieldInstalled = installed) }
                }
            }
        }
        installMediaBridgeCallbacks()
        runtimeHolder.onDomShieldStatusChanged = { installed ->
            scope.launch {
                if (_state.value.domShieldInstalled != installed) {
                    _state.update { it.copy(domShieldInstalled = installed) }
                }
            }
        }
        runtimeHolder.onShieldConfigSubmitted = { submitted ->
            lastPushedShieldConfig = submitted
        }
        runtimeHolder.onRuntimeShutdown = {
            scope.launch {
                handleRuntimeShutdown()
            }
        }
    }

    private fun bumpSessionVersion() {
        _state.update { it.copy(sessionVersion = it.sessionVersion + 1) }
    }

    private fun handleRuntimeShutdown() {
        sessions.values.forEach { s -> runCatching { s.close() } }
        sessions.clear()
        popupOpenerUrls.clear()
        lastRecordedHistoryUrlByTab.clear()
        autoRecoverTimestamps.clear()
        lastPushedShieldConfig = null
        clearActiveMediaPlayback()
        _state.update {
            it.copy(
                isFullscreen = false,
                fullscreenTabId = null,
                domShieldInstalled = false,
                sessionVersion = it.sessionVersion + 1,
                statusNotice = "Mesin browser direset — membuka ulang halaman",
            )
        }
        scope.launch {
            appLogger.log("Smart Browser", "RUNTIME_SHUTDOWN", "GeckoRuntime berhenti dan akan dibuat ulang", LogLevel.WARNING)
        }
    }

    fun onBrowserResumed() {
        val activeTab = _state.value.activeTab ?: return
        val existing = sessions[activeTab.id]
        if (existing == null || !existing.isOpen) {
            ensureSessionOpened(activeTab.id, loadInitialUrl = true)
        } else {
            runCatching { existing.setActive(true) }
        }
    }

    private fun installMediaBridgeCallbacks() {
        BrowserMediaBridge.onPlay = {
            scope.launch {
                activeMediaTabId?.let { sessions[it]?.setActive(true) }
                runCatching { activeMediaSession?.play() }
                syncMediaPlaybackState(isPlaying = true)
            }
        }
        BrowserMediaBridge.onPause = {
            scope.launch {
                runCatching { activeMediaSession?.pause() }
                syncMediaPlaybackState(isPlaying = false)
            }
        }
        BrowserMediaBridge.onNext = {
            scope.launch {
                activeMediaTabId?.let { sessions[it]?.setActive(true) }
                val ms = activeMediaSession
                if (ms != null) {
                    runCatching { ms.nextTrack() }
                } else {
                    nextMiniPlayerTrack()
                }
            }
        }
        BrowserMediaBridge.onPrevious = {
            scope.launch {
                activeMediaTabId?.let { sessions[it]?.setActive(true) }
                val ms = activeMediaSession
                if (ms != null) {
                    runCatching { ms.previousTrack() }
                } else {
                    prevMiniPlayerTrack()
                }
            }
        }
        BrowserMediaBridge.onSeekTo = { positionMs ->
            scope.launch {
                activeMediaPositionMs = positionMs
                runCatching { activeMediaSession?.seekTo(positionMs / 1000.0, false) }
            }
        }
        BrowserMediaBridge.onStop = {
            scope.launch {
                runCatching { activeMediaSession?.stop() }
                clearActiveMediaPlayback()
            }
        }
    }

    fun isMediaPlaying(): Boolean = _state.value.isMediaPlaying

    fun exitFullScreen() {
        val targetId = _state.value.fullscreenTabId ?: _state.value.activeTabId
        targetId?.let { sessions[it]?.exitFullScreen() }
        _state.update { it.copy(isFullscreen = false, fullscreenTabId = null) }
    }

    fun getSession(tabId: String?): GeckoSession? {
        if (tabId == null) return sessions.values.firstOrNull()
        return sessions[tabId]
    }

    /**
     * Lazily creates and opens a GeckoSession for a restored tab only when the user
     * actually views or interacts with it, avoiding eager cold-start memory spikes.
     */
    fun ensureSessionOpened(tabId: String?, loadInitialUrl: Boolean = true): GeckoSession? {
        val targetTab = if (tabId != null) {
            _state.value.tabs.firstOrNull { it.id == tabId }
        } else {
            _state.value.activeTab
        } ?: return null

        val existing = sessions[targetTab.id]
        if (existing != null && existing.isOpen) {
            return existing
        }
        if (existing != null) {
            runCatching { existing.close() }
            sessions.remove(targetTab.id)
        }

        val created = runCatching {
            openFreshSessionForTab(targetTab, loadInitialUrl)
        }.getOrElse {
            runtimeHolder.resetAfterFailure()
            runCatching {
                openFreshSessionForTab(targetTab, loadInitialUrl)
            }.getOrNull()
        }
        if (created == null) {
            _state.update {
                it.copy(
                    statusNotice = "Browser gagal diinisialisasi. Ketuk muat ulang untuk mencoba lagi.",
                    sessionVersion = it.sessionVersion + 1,
                )
            }
            scope.launch {
                appLogger.log("Smart Browser", "SESSION_OPEN_FAIL", "Gagal membuka GeckoSession untuk ${targetTab.url}", LogLevel.ERROR)
            }
        }
        return created
    }

    private fun openFreshSessionForTab(targetTab: BrowserTabUiState, loadInitialUrl: Boolean): GeckoSession {
        val runtime = runtimeHolder.getOrCreateRuntime()
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(targetTab.isPrivate)
            .useTrackingProtection(adShieldEnabled)
            .userAgentMode(
                if (targetTab.desktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .build()
        val session = GeckoSession(settings)
        attachDelegates(targetTab.id, session, targetTab.isPrivate)
        session.open(runtime)
        session.setActive(true)
        sessions[targetTab.id] = session
        if (loadInitialUrl) {
            updateTab(targetTab.id) { it.copy(isLoading = true, progress = 5) }
            session.loadUri(targetTab.url.ifBlank { defaultHomeUrl(targetTab.isPrivate) })
        }
        bumpSessionVersion()
        return session
    }

    fun ensureTabForUrl(url: String, isPrivate: Boolean): String {
        val current = _state.value.activeTab
        if (current != null && current.isPrivate == isPrivate) {
            val hadSession = sessions.containsKey(current.id)
            val willNavigate = url.isNotBlank() && (url != current.url || !hadSession)
            ensureSessionOpened(current.id, loadInitialUrl = !willNavigate)
            if (willNavigate) {
                navigateTab(current.id, url)
            }
            return current.id
        }
        return openNewTab(url.ifBlank { defaultHomeUrl(isPrivate) }, isPrivate)
    }

    fun openNewTab(url: String, isPrivate: Boolean): String {
        val tabId = "tab_${UUID.randomUUID().toString().take(8)}"
        val runtime = runtimeHolder.getOrCreateRuntime()
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(adShieldEnabled)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .build()
        val session = GeckoSession(settings)
        attachDelegates(tabId, session, isPrivate)
        session.open(runtime)
        session.setActive(true)
        sessions[tabId] = session

        val initial = BrowserTabUiState(
            id = tabId,
            title = hostOf(url),
            url = url,
            isPrivate = isPrivate,
            desktopMode = false,
            isLoading = true,
            progress = 5,
        )
        _state.update { snap ->
            snap.copy(
                tabs = snap.tabs + initial,
                activeTabId = tabId,
                sessionVersion = snap.sessionVersion + 1,
            )
        }
        session.loadUri(url)
        if (!isPrivate) schedulePersist()
        return tabId
    }

    private fun createPopupSessionUnopened(
        url: String,
        isPrivate: Boolean,
        openerUrl: String? = null,
    ): GeckoSession {
        val tabId = "tab_${UUID.randomUUID().toString().take(8)}"
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(adShieldEnabled)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .build()
        val session = GeckoSession(settings)
        if (!openerUrl.isNullOrBlank()) {
            popupOpenerUrls[tabId] = openerUrl
        }
        attachDelegates(tabId, session, isPrivate)
        sessions[tabId] = session
        val initial = BrowserTabUiState(
            id = tabId,
            title = hostOf(url),
            url = url,
            isPrivate = isPrivate,
            desktopMode = false,
            isLoading = true,
            progress = 5,
        )
        _state.update { snap ->
            snap.copy(
                tabs = snap.tabs + initial,
                activeTabId = tabId,
            )
        }
        if (!isPrivate) schedulePersist()
        return session
    }

    fun switchTab(tabId: String) {
        if (_state.value.tabs.any { it.id == tabId }) {
            _state.update { it.copy(activeTabId = tabId) }
            ensureSessionOpened(tabId)
            schedulePersist()
        }
    }

    fun closeTab(tabId: String) {
        val closedTab = _state.value.tabs.firstOrNull { it.id == tabId }
        popupOpenerUrls.remove(tabId)
        autoRecoverTimestamps.remove(tabId)
        lastRecordedHistoryUrlByTab.remove(tabId)
        val session = sessions.remove(tabId)
        if (activeMediaTabId == tabId) {
            clearActiveMediaPlayback()
        }
        if (_state.value.fullscreenTabId == tabId) {
            _state.update { it.copy(isFullscreen = false, fullscreenTabId = null) }
        }
        session?.close()
        _state.update { snap ->
            val remaining = snap.tabs.filterNot { it.id == tabId }
            val nextActive = when {
                snap.activeTabId != tabId -> snap.activeTabId
                closedTab != null -> remaining.lastOrNull { it.isPrivate == closedTab.isPrivate }?.id
                    ?: remaining.lastOrNull()?.id
                else -> remaining.lastOrNull()?.id
            }
            val updatedClosed = if (
                closedTab != null &&
                !closedTab.isPrivate &&
                (closedTab.url.startsWith("http://") || closedTab.url.startsWith("https://"))
            ) {
                val rec = PersistedTabRecord(
                    id = "closed_${UUID.randomUUID().toString().take(8)}",
                    title = closedTab.title.ifBlank { hostOf(closedTab.url) },
                    url = closedTab.url,
                    desktopMode = closedTab.desktopMode,
                )
                (listOf(rec) + snap.recentlyClosed.filterNot { it.url == rec.url })
                    .take(BrowserTabStore.MAX_RECENTLY_CLOSED)
            } else {
                snap.recentlyClosed
            }
            snap.copy(
                tabs = remaining,
                activeTabId = nextActive,
                recentlyClosed = updatedClosed,
            )
        }
        if (closedTab?.isPrivate != true) schedulePersist()
    }

    fun restoreLastClosedTab() {
        val latest = _state.value.recentlyClosed.firstOrNull() ?: return
        restoreClosedTab(latest.id)
    }

    fun restoreClosedTab(closedId: String) {
        val record = _state.value.recentlyClosed.firstOrNull { it.id == closedId } ?: return
        val tabId = "tab_${UUID.randomUUID().toString().take(8)}"
        val runtime = runtimeHolder.getOrCreateRuntime()
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(false)
            .useTrackingProtection(adShieldEnabled)
            .userAgentMode(
                if (record.desktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .build()
        val session = GeckoSession(settings)
        attachDelegates(tabId, session, isPrivate = false)
        session.open(runtime)
        session.setActive(true)
        sessions[tabId] = session
        val restored = BrowserTabUiState(
            id = tabId,
            title = record.title.ifBlank { hostOf(record.url) },
            url = record.url,
            isPrivate = false,
            desktopMode = record.desktopMode,
            isLoading = true,
            progress = 5,
        )
        _state.update { snap ->
            snap.copy(
                tabs = snap.tabs + restored,
                activeTabId = tabId,
                recentlyClosed = snap.recentlyClosed.filterNot { it.id == closedId },
                statusNotice = "Tab dipulihkan: ${restored.title}",
            )
        }
        session.loadUri(record.url)
        schedulePersist()
    }

    fun closeAllPrivateTabs() {
        val privateIds = _state.value.tabs.filter { it.isPrivate }.map { it.id }
        if (activeMediaTabId in privateIds) {
            clearActiveMediaPlayback()
        }
        privateIds.forEach { id ->
            popupOpenerUrls.remove(id)
            autoRecoverTimestamps.remove(id)
            lastRecordedHistoryUrlByTab.remove(id)
            sessions.remove(id)?.close()
        }
        _state.update { snap ->
            val remaining = snap.tabs.filterNot { it.isPrivate }
            val nextActive = if (snap.activeTabId in privateIds) remaining.lastOrNull()?.id else snap.activeTabId
            snap.copy(
                tabs = remaining,
                activeTabId = nextActive,
                statusNotice = null,
            )
        }
    }

    fun navigateTab(tabId: String, url: String) {
        val current = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val existing = sessions[tabId]
        val session = if (existing != null && existing.isOpen) {
            existing
        } else {
            ensureSessionOpened(tabId, loadInitialUrl = false) ?: return
        }
        updateTab(tabId) { it.copy(url = url, isLoading = true, progress = 5) }
        session.loadUri(url)
        if (!current.isPrivate) schedulePersist()
    }

    fun goBack(tabId: String) {
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            existing.goBack()
        } else {
            ensureSessionOpened(tabId, loadInitialUrl = true)
        }
    }

    fun goForward(tabId: String) {
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            existing.goForward()
        } else {
            ensureSessionOpened(tabId, loadInitialUrl = true)
        }
    }

    fun reload(tabId: String) {
        autoRecoverTimestamps.remove(tabId)
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            runCatching { existing.setActive(true) }
            existing.reload()
        } else {
            ensureSessionOpened(tabId, loadInitialUrl = true)
        }
    }

    fun stop(tabId: String) {
        val existing = sessions[tabId]
        if (existing != null && existing.isOpen) {
            existing.stop()
        }
    }

    fun toggleDesktopMode(tabId: String) {
        val session = sessions[tabId] ?: return
        val current = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
        val nextDesktop = !current.desktopMode
        session.settings.userAgentMode = if (nextDesktop) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        updateTab(tabId) { it.copy(desktopMode = nextDesktop) }
        session.reload()
        if (!current.isPrivate) schedulePersist()
    }

    fun clearNotice() {
        _state.update { it.copy(statusNotice = null) }
    }

    fun setShieldLoggingEnabled(enabled: Boolean) {
        shieldLoggingEnabled = enabled
        _state.update { it.copy(shieldLoggingEnabled = enabled) }
    }

    fun clearShieldLogs() {
        _state.update { it.copy(recentShieldLogs = emptyList()) }
    }

    private fun recordShieldBlock(typeLabel: String, url: String) {
        if (!shieldLoggingEnabled) return
        val host = hostOf(url).ifBlank { url.take(48) }
        val entry = ShieldBlockLogEntry(
            timestampMs = System.currentTimeMillis(),
            typeLabel = typeLabel,
            host = host,
        )
        _state.update { snap ->
            snap.copy(recentShieldLogs = (listOf(entry) + snap.recentShieldLogs).take(30))
        }
        scope.launch {
            appLogger.log("Smart Browser", "SHIELD_BLOCKED", "$typeLabel diblokir: $host")
        }
    }

    fun cancelFilterUpdate() {
        val job = filterUpdateJob ?: return
        job.cancel()
        filterUpdateJob = null
        _state.update {
            it.copy(
                updatingFilters = false,
                filterUpdateProgress = FilterUpdateProgress(
                    isUpdating = false,
                    statusText = "Pembaruan dibatalkan",
                ),
            )
        }
    }

    fun refreshAdBlockFilters() {
        if (_state.value.updatingFilters) return
        val activeCount = enabledFilterLists.size
        filterUpdateJob = scope.launch {
            _state.update {
                it.copy(
                    updatingFilters = true,
                    filterUpdateProgress = FilterUpdateProgress(
                        isUpdating = true,
                        progressPercent = 0.02f,
                        completedLists = 0,
                        totalLists = activeCount,
                        processedDomains = it.filterRuleCount,
                        totalDomains = it.filterRuleCount,
                        statusText = "Menghubungkan ke $activeCount sumber filter...",
                    ),
                )
            }
            try {
                val result = adBlockEngine.refreshFromRemoteLists(
                    enabledListKeys = enabledFilterLists,
                    onProgress = { progress ->
                        _state.update { it.copy(filterUpdateProgress = progress) }
                    },
                )
                result.onSuccess { count ->
                    val updatedAt = adBlockEngine.getLastUpdatedAtMs()
                    _state.update {
                        it.copy(
                            updatingFilters = false,
                            filterRuleCount = count,
                            filterLastUpdatedMs = updatedAt,
                            filterUpdateProgress = it.filterUpdateProgress.copy(
                                isUpdating = false,
                                progressPercent = 1f,
                                processedDomains = count,
                                totalDomains = count,
                                lastError = null,
                                statusText = "Selesai · $count domain aktif",
                            ),
                        )
                    }
                    appLogger.log("Smart Browser", "ADBLOCK_UPDATE", "Filter diperbarui ($activeCount daftar): $count domain", LogLevel.SUCCESS)
                }.onFailure { err ->
                    val msg = err.message ?: "Gagal memperbarui filter"
                    _state.update {
                        it.copy(
                            updatingFilters = false,
                            filterUpdateProgress = FilterUpdateProgress(
                                isUpdating = false,
                                statusText = msg,
                                lastError = msg,
                            ),
                        )
                    }
                    appLogger.log("Smart Browser", "ADBLOCK_UPDATE", "Gagal memperbarui filter", LogLevel.WARNING, err.message)
                }
            } catch (_: CancellationException) {
                _state.update {
                    it.copy(
                        updatingFilters = false,
                        filterUpdateProgress = FilterUpdateProgress(
                            isUpdating = false,
                            statusText = "Pembaruan dibatalkan",
                        ),
                    )
                }
            } finally {
                filterUpdateJob = null
            }
        }
    }

    fun clearCookies() {
        runtimeHolder.clearCookies { ok, err ->
            scope.launch {
                val msg = if (ok) "Cookie browser dibersihkan" else "Gagal membersihkan cookie: $err"
                _state.update { it.copy(statusNotice = msg) }
                appLogger.log("Smart Browser", "CLEAR_COOKIES", msg, if (ok) LogLevel.SUCCESS else LogLevel.WARNING)
            }
        }
    }

    fun clearCaches() {
        runtimeHolder.clearCaches { ok, err ->
            scope.launch {
                val msg = if (ok) "Cache browser dibersihkan" else "Gagal membersihkan cache: $err"
                _state.update { it.copy(statusNotice = msg) }
                appLogger.log("Smart Browser", "CLEAR_CACHE", msg, if (ok) LogLevel.SUCCESS else LogLevel.WARNING)
            }
        }
    }

    fun clearAllSiteData() {
        runtimeHolder.clearAllSiteData { ok, err ->
            scope.launch {
                val historyCleared = runCatching {
                    browserHistoryDao.clearAll()
                    lastRecordedHistoryUrlByTab.clear()
                }.isSuccess
                val msg = when {
                    ok && historyCleared -> "Semua data situs, cookie & riwayat dibersihkan"
                    !ok && historyCleared -> "Riwayat dibersihkan, gagal menghapus data situs: $err"
                    ok -> "Data situs & cookie dibersihkan, gagal menghapus riwayat"
                    else -> "Gagal menghapus data situs: $err"
                }
                val level = if (ok && historyCleared) LogLevel.SUCCESS else LogLevel.WARNING
                _state.update { it.copy(statusNotice = msg) }
                appLogger.log("Smart Browser", "CLEAR_SITE_DATA", msg, level)
            }
        }
    }

    fun queueDownloadFromBrowser(url: String, filenameHint: String? = null, source: String = "browser") {
        val filename = filenameHint?.takeIf { it.isNotBlank() } ?: guessFilename(url)
        downloadManagerController.enqueueHttpDownload(
            url = url,
            filenameHint = filename,
            source = source,
        )
        _state.update { it.copy(statusNotice = "Unduhan dimulai: $filename") }
    }

    fun dismissContextMenu() {
        _state.update { it.copy(contextMenuItem = null) }
    }

    fun openMiniPlayerFromMedia(items: List<DetectedMediaItem>, startItemId: String? = null) {
        if (items.isEmpty()) return
        val startIndex = if (startItemId != null) {
            items.indexOfFirst { it.id == startItemId }.coerceAtLeast(0)
        } else {
            0
        }
        _state.update { snap ->
            snap.copy(
                miniPlayer = MiniPlayerState(
                    isVisible = true,
                    isPlaying = true,
                    queue = items,
                    activeIndex = startIndex,
                ),
            )
        }
    }

    fun openMiniPlayerFromActiveTab() {
        val tab = _state.value.activeTab ?: return
        val ytMeta = DomShieldHelper.extractYouTubeMeta(tab.url)
        val queue = buildList {
            if (ytMeta != null) {
                add(
                    DetectedMediaItem(
                        id = "yt_${ytMeta.videoId}",
                        url = ytMeta.canonicalUrl,
                        pageUrl = tab.url,
                        title = tab.title.ifBlank { "YouTube Video" },
                        kind = "youtube",
                        detectedAt = System.currentTimeMillis(),
                    )
                )
            }
            tab.detectedMedia.forEach { media ->
                if (none { it.url == media.url }) add(media)
            }
        }
        if (queue.isNotEmpty()) {
            openMiniPlayerFromMedia(queue)
        } else {
            _state.update { it.copy(statusNotice = "Belum ada media/YouTube aktif untuk mini player") }
        }
    }

    fun toggleMiniPlayerPlayPause() {
        val willPlay = !_state.value.miniPlayer.isPlaying
        activeMediaSession?.let { ms ->
            runCatching { if (willPlay) ms.play() else ms.pause() }
        }
        syncMediaPlaybackState(isPlaying = willPlay)
        _state.update { snap ->
            if (!snap.miniPlayer.isVisible) snap
            else snap.copy(miniPlayer = snap.miniPlayer.copy(isPlaying = willPlay))
        }
    }

    fun nextMiniPlayerTrack() {
        activeMediaSession?.let { ms ->
            runCatching { ms.nextTrack() }
        }
        _state.update { snap ->
            val mp = snap.miniPlayer
            if (mp.queue.isEmpty()) return@update snap
            val nextIdx = (mp.activeIndex + 1) % mp.queue.size
            snap.copy(miniPlayer = mp.copy(activeIndex = nextIdx, isPlaying = true))
        }
    }

    fun prevMiniPlayerTrack() {
        activeMediaSession?.let { ms ->
            runCatching { ms.previousTrack() }
        }
        _state.update { snap ->
            val mp = snap.miniPlayer
            if (mp.queue.isEmpty()) return@update snap
            val prevIdx = if (mp.activeIndex - 1 < 0) mp.queue.lastIndex else mp.activeIndex - 1
            snap.copy(miniPlayer = mp.copy(activeIndex = prevIdx, isPlaying = true))
        }
    }

    fun dismissMiniPlayer() {
        runCatching { activeMediaSession?.stop() }
        clearActiveMediaPlayback()
        _state.update { snap ->
            snap.copy(miniPlayer = MiniPlayerState())
        }
    }

    private fun syncMediaPlaybackState(isPlaying: Boolean) {
        val tab = activeMediaTabId?.let { id -> _state.value.tabs.firstOrNull { it.id == id } }
            ?: _state.value.activeTab
        val title = activeMediaTitle.ifBlank { tab?.title.orEmpty().ifBlank { "Smart Browser" } }
        val artist = activeMediaArtist.ifBlank {
            tab?.url?.takeIf { it.isNotBlank() }?.let(::hostOf) ?: "WorkBench"
        }
        val currentSnap = _state.value
        val needsUiUpdate = currentSnap.isMediaPlaying != isPlaying ||
            (currentSnap.miniPlayer.isVisible && currentSnap.miniPlayer.isPlaying != isPlaying)
        if (needsUiUpdate) {
            _state.update { snap ->
                val updatedMini = if (snap.miniPlayer.isVisible && snap.miniPlayer.isPlaying != isPlaying) {
                    snap.miniPlayer.copy(isPlaying = isPlaying)
                } else {
                    snap.miniPlayer
                }
                snap.copy(isMediaPlaying = isPlaying, miniPlayer = updatedMini)
            }
        }
        val features = activeMediaFeatures
        val canSeek = activeMediaDurationMs > 0L && (
            features == 0L || (features and MediaSession.Feature.SEEK_TO) != 0L
        )
        val canNext = features == 0L || (features and MediaSession.Feature.NEXT_TRACK) != 0L
        val canPrevious = features == 0L || (features and MediaSession.Feature.PREVIOUS_TRACK) != 0L
        lastSyncedDurationMs = activeMediaDurationMs
        lastSyncedPositionMs = activeMediaPositionMs
        lastSyncedRate = activeMediaRate
        lastPositionSyncAtMs = System.currentTimeMillis()
        BrowserMediaPlaybackService.syncState(
            context,
            ActiveMediaNotificationState(
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                durationMs = activeMediaDurationMs,
                positionMs = activeMediaPositionMs,
                playbackRate = activeMediaRate,
                canSeek = canSeek,
                canNext = canNext,
                canPrevious = canPrevious,
            ),
        )
    }

    private fun clearActiveMediaPlayback() {
        pendingClearMediaJob?.cancel()
        pendingClearMediaJob = null
        activeMediaSession = null
        activeMediaTabId = null
        activeMediaTitle = ""
        activeMediaArtist = ""
        activeMediaDurationMs = -1L
        activeMediaPositionMs = 0L
        activeMediaRate = 1f
        activeMediaFeatures = 0L
        lastSyncedDurationMs = -1L
        lastSyncedPositionMs = -1L
        lastSyncedRate = 1f
        lastPositionSyncAtMs = 0L
        _state.update { snap ->
            val updatedMini = if (snap.miniPlayer.isVisible) {
                snap.miniPlayer.copy(isPlaying = false)
            } else {
                snap.miniPlayer
            }
            snap.copy(isMediaPlaying = false, miniPlayer = updatedMini)
        }
        BrowserMediaPlaybackService.stop(context)
    }

    private fun scheduleDeferredMediaClear(expectedSession: MediaSession) {
        pendingClearMediaJob?.cancel()
        pendingClearMediaJob = scope.launch {
            delay(1_200L)
            if (activeMediaSession == expectedSession) {
                clearActiveMediaPlayback()
            }
        }
    }

    private fun handleSessionTerminated(tabId: String, deadSession: GeckoSession, reason: String) {
        if (sessions[tabId] === deadSession) {
            sessions.remove(tabId)
        }
        runCatching { deadSession.close() }
        if (activeMediaTabId == tabId) {
            clearActiveMediaPlayback()
        }
        if (_state.value.fullscreenTabId == tabId) {
            _state.update { it.copy(isFullscreen = false, fullscreenTabId = null) }
        }
        val isActive = _state.value.activeTabId == tabId
        val now = System.currentTimeMillis()
        val history = autoRecoverTimestamps.getOrPut(tabId) { ArrayDeque() }
        while (history.isNotEmpty() && now - history.first() > 15_000L) {
            history.removeFirst()
        }
        scope.launch {
            appLogger.log("Smart Browser", "SESSION_$reason", "Sesi tab $tabId berakhir ($reason)", LogLevel.WARNING)
        }
        if (isActive && history.size < 2) {
            history.addLast(now)
            ensureSessionOpened(tabId, loadInitialUrl = true)
            _state.update { it.copy(statusNotice = "Halaman dipulihkan otomatis") }
        } else {
            bumpSessionVersion()
            if (isActive) {
                _state.update {
                    it.copy(statusNotice = "Tab terhenti. Ketuk Muat Ulang untuk membuka kembali.")
                }
            }
        }
    }

    fun refreshDomShieldStatus() {
        _state.update { it.copy(domShieldInstalled = runtimeHolder.isDomShieldInstalled()) }
    }

    private fun attachDelegates(tabId: String, session: GeckoSession, isPrivate: Boolean) {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                updateTab(tabId) { if (it.canGoBack == canGoBack) it else it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                updateTab(tabId) { if (it.canGoForward == canGoForward) it else it.copy(canGoForward = canGoForward) }
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url.isNullOrBlank()) return
                updateTab(tabId) { if (it.url == url) it else it.copy(url = url) }
                sniffMediaUrl(tabId, url, url)
                if (!isPrivate && (url.startsWith("http://") || url.startsWith("https://")) &&
                    lastRecordedHistoryUrlByTab[tabId] != url
                ) {
                    lastRecordedHistoryUrlByTab[tabId] = url
                    schedulePersist()
                    scope.launch {
                        val host = hostOf(url)
                        browserHistoryDao.upsert(
                            BrowserHistoryEntity(
                                id = UUID.randomUUID().toString(),
                                url = url,
                                title = _state.value.tabs.firstOrNull { it.id == tabId }?.title ?: host,
                                domain = host,
                                visitedAt = System.currentTimeMillis(),
                            )
                        )
                    }
                }
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                val uri = request.uri
                val pageUrl = _state.value.tabs.firstOrNull { it.id == tabId }?.url
                val popupOpener = popupOpenerUrls[tabId]
                sniffMediaUrl(tabId, uri, pageUrl ?: uri)

                if (popupOpener != null &&
                    adBlockEngine.shouldCloseHijackedPopup(uri, popupOpener, adShieldEnabled, adBlockExceptions)
                ) {
                    updateTab(tabId) { it.copy(blockedRedirects = it.blockedRedirects + 1) }
                    scope.launch { preferencesDataStore.incrementBlockedRedirects() }
                    recordShieldBlock("Tab Iklan", uri)
                    scope.launch { closeTab(tabId) }
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                val decision = adBlockEngine.evaluateNavigation(
                    targetUrl = uri,
                    currentPageUrl = pageUrl ?: popupOpener,
                    adShieldEnabled = adShieldEnabled,
                    isRedirect = request.isRedirect,
                    hasUserGesture = request.hasUserGesture,
                    exceptions = adBlockExceptions,
                )
                return when (decision) {
                    NavigationDecision.ALLOW -> GeckoResult.fromValue(AllowOrDeny.ALLOW)
                    NavigationDecision.BLOCK_AD -> {
                        updateTab(tabId) { it.copy(blockedAds = it.blockedAds + 1) }
                        scope.launch { preferencesDataStore.incrementBlockedAds() }
                        recordShieldBlock("Iklan", uri)
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    NavigationDecision.BLOCK_REDIRECT,
                    NavigationDecision.BLOCK_EXTERNAL_INTENT -> {
                        updateTab(tabId) { it.copy(blockedRedirects = it.blockedRedirects + 1) }
                        scope.launch { preferencesDataStore.incrementBlockedRedirects() }
                        recordShieldBlock("Redirect/Intent", uri)
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    NavigationDecision.BLOCK_POPUP -> {
                        updateTab(tabId) { it.copy(blockedPopups = it.blockedPopups + 1) }
                        scope.launch { preferencesDataStore.incrementBlockedPopups() }
                        recordShieldBlock("Popup", uri)
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val openerUrl = _state.value.tabs.firstOrNull { it.id == tabId }?.url
                if (adBlockEngine.shouldBlockPopup(uri, openerUrl, adShieldEnabled, adBlockExceptions)) {
                    updateTab(tabId) { it.copy(blockedPopups = it.blockedPopups + 1) }
                    scope.launch { preferencesDataStore.incrementBlockedPopups() }
                    recordShieldBlock("Popup", uri)
                    return null
                }
                val newSession = createPopupSessionUnopened(uri, isPrivate, openerUrl)
                return GeckoResult.fromValue(newSession)
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    val prevTitle = _state.value.tabs.firstOrNull { it.id == tabId }?.title
                    if (prevTitle != title) {
                        updateTab(tabId) { it.copy(title = title) }
                        if (!isPrivate) schedulePersist()
                    }
                }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val uri = response.uri
                if (uri.startsWith("http://") || uri.startsWith("https://")) {
                    queueDownloadFromBrowser(uri, source = "browser")
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                _state.update { snap ->
                    snap.copy(
                        isFullscreen = fullScreen,
                        fullscreenTabId = if (fullScreen) tabId else null,
                    )
                }
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val link = element.linkUri?.takeIf { it.isNotBlank() }
                val src = element.srcUri?.takeIf { it.isNotBlank() }
                if (link == null && src == null) return
                _state.update { snap ->
                    snap.copy(
                        contextMenuItem = ContextMenuItemState(
                            linkUri = link,
                            srcUri = src,
                            title = element.title?.takeIf { it.isNotBlank() },
                            altText = element.altText?.takeIf { it.isNotBlank() },
                            elementType = element.type,
                        )
                    )
                }
            }

            override fun onCrash(session: GeckoSession) {
                handleSessionTerminated(tabId, session, "CRASH")
            }

            override fun onKill(session: GeckoSession) {
                handleSessionTerminated(tabId, session, "KILL")
            }

            override fun onCloseRequest(session: GeckoSession) {
                closeTab(tabId)
            }
        }

        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                pendingClearMediaJob?.cancel()
                val tabChanged = activeMediaTabId != tabId
                activeMediaSession = mediaSession
                activeMediaTabId = tabId
                if (tabChanged) {
                    activeMediaTitle = ""
                    activeMediaArtist = ""
                    activeMediaDurationMs = -1L
                    activeMediaPositionMs = 0L
                    activeMediaFeatures = 0L
                    lastSyncedDurationMs = -1L
                    lastSyncedPositionMs = -1L
                }
                val tab = _state.value.tabs.firstOrNull { it.id == tabId }
                if (activeMediaTitle.isBlank()) {
                    activeMediaTitle = tab?.title.orEmpty()
                }
                if (activeMediaArtist.isBlank()) {
                    activeMediaArtist = tab?.url?.let(::hostOf).orEmpty()
                }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                if (activeMediaSession == mediaSession) {
                    scheduleDeferredMediaClear(mediaSession)
                }
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                meta: MediaSession.Metadata,
            ) {
                pendingClearMediaJob?.cancel()
                activeMediaSession = mediaSession
                activeMediaTabId = tabId
                val tab = _state.value.tabs.firstOrNull { it.id == tabId }
                if (!meta.title.isNullOrBlank()) {
                    activeMediaTitle = meta.title!!
                } else if (activeMediaTitle.isBlank()) {
                    activeMediaTitle = tab?.title.orEmpty()
                }
                if (!meta.artist.isNullOrBlank()) {
                    activeMediaArtist = meta.artist!!
                } else if (!meta.album.isNullOrBlank()) {
                    activeMediaArtist = meta.album!!
                } else if (activeMediaArtist.isBlank()) {
                    activeMediaArtist = tab?.url?.let(::hostOf).orEmpty()
                }
                syncMediaPlaybackState(isPlaying = _state.value.isMediaPlaying)
            }

            override fun onFeatures(
                session: GeckoSession,
                mediaSession: MediaSession,
                features: Long,
            ) {
                if (activeMediaSession == mediaSession) {
                    val changed = activeMediaFeatures != features
                    activeMediaFeatures = features
                    if (changed && _state.value.isMediaPlaying) {
                        syncMediaPlaybackState(isPlaying = true)
                    }
                }
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                state: MediaSession.PositionState,
            ) {
                val newDurationMs = if (state.duration.isFinite() && state.duration > 0.0) {
                    (state.duration * 1000.0).toLong()
                } else {
                    -1L
                }
                val newPositionMs = if (state.position.isFinite() && state.position >= 0.0) {
                    (state.position * 1000.0).toLong()
                } else {
                    0L
                }
                val newRate = if (state.playbackRate.isFinite() && state.playbackRate > 0.0) {
                    state.playbackRate.toFloat()
                } else {
                    1f
                }
                activeMediaDurationMs = newDurationMs
                activeMediaPositionMs = newPositionMs
                activeMediaRate = newRate
                if (activeMediaSession == mediaSession) {
                    val now = System.currentTimeMillis()
                    val durationChanged = newDurationMs != lastSyncedDurationMs
                    val rateChanged = kotlin.math.abs(newRate - lastSyncedRate) > 0.01f
                    val posJumped = kotlin.math.abs(newPositionMs - lastSyncedPositionMs) >= 1_500L
                    if (durationChanged || rateChanged || (posJumped && now - lastPositionSyncAtMs >= 1_000L)) {
                        syncMediaPlaybackState(isPlaying = _state.value.isMediaPlaying)
                    }
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                pendingClearMediaJob?.cancel()
                activeMediaSession = mediaSession
                activeMediaTabId = tabId
                val tab = _state.value.tabs.firstOrNull { it.id == tabId }
                if (activeMediaTitle.isBlank()) activeMediaTitle = tab?.title.orEmpty()
                if (activeMediaArtist.isBlank()) activeMediaArtist = tab?.url?.let(::hostOf).orEmpty()
                session.setActive(true)
                syncMediaPlaybackState(isPlaying = true)
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                if (activeMediaSession == mediaSession) {
                    syncMediaPlaybackState(isPlaying = false)
                }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                if (activeMediaSession == mediaSession) {
                    scheduleDeferredMediaClear(mediaSession)
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                updateTab(tabId) { it.copy(isLoading = true, progress = 10, url = url) }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                val loading = progress in 1..99
                val current = _state.value.tabs.firstOrNull { it.id == tabId } ?: return
                if (current.progress == progress && current.isLoading == loading) return
                updateTab(tabId) { it.copy(progress = progress, isLoading = loading) }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                updateTab(tabId) { it.copy(isLoading = false, progress = 100) }
            }
        }
    }

    private fun sniffMediaUrl(tabId: String, candidateUrl: String, pageUrl: String) {
        val lower = candidateUrl.lowercase()
        val kind = when {
            lower.contains("youtube.com/watch?v=") || lower.contains("youtu.be/") -> "youtube"
            lower.contains(".m3u8") -> "m3u8"
            lower.contains(".mp4") -> "mp4"
            lower.contains(".webm") -> "webm"
            lower.contains(".mp3") || lower.contains(".m4a") -> "audio"
            else -> return
        }
        updateTab(tabId) { tab ->
            if (tab.detectedMedia.any { it.url == candidateUrl }) {
                tab
            } else {
                val item = DetectedMediaItem(
                    id = UUID.randomUUID().toString(),
                    url = candidateUrl,
                    pageUrl = pageUrl,
                    title = if (kind == "youtube") "YouTube Video" else guessFilename(candidateUrl),
                    kind = kind,
                    detectedAt = System.currentTimeMillis(),
                )
                tab.copy(detectedMedia = (listOf(item) + tab.detectedMedia).take(20))
            }
        }
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(350L)
            val snap = _state.value
            browserTabStore.save(
                tabs = snap.tabs,
                activeTabId = snap.activeTabId,
                recentlyClosed = snap.recentlyClosed,
            )
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTabUiState) -> BrowserTabUiState) {
        _state.update { snap ->
            var changed = false
            val nextTabs = snap.tabs.map { tab ->
                if (tab.id == tabId) {
                    val updated = transform(tab)
                    if (updated != tab) {
                        changed = true
                        updated
                    } else {
                        tab
                    }
                } else {
                    tab
                }
            }
            if (changed) snap.copy(tabs = nextTabs) else snap
        }
    }

    private fun defaultHomeUrl(isPrivate: Boolean): String =
        if (isPrivate) "https://duckduckgo.com" else "https://www.google.com"

    private fun hostOf(url: String): String =
        runCatching { URI(url).host?.removePrefix("www.") ?: url }.getOrDefault(url)

    private fun guessFilename(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val last = clean.substringAfterLast('/')
        return if (last.contains('.') && last.length in 3..80) last else "download_${System.currentTimeMillis()}"
    }
}
