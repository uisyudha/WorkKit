package com.workkit.workbench.feature.browser

import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.core.database.BrowserHistoryDao
import com.workkit.workbench.core.database.BrowserHistoryEntity
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.DownloadEntity
import com.workkit.workbench.core.datastore.UserPreferencesDataStore
import com.workkit.workbench.domain.model.DownloadStatus
import com.workkit.workbench.domain.model.LogLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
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

data class BrowserTabsSnapshot(
    val tabs: List<BrowserTabUiState> = emptyList(),
    val activeTabId: String? = null,
    val filterRuleCount: Int = AdBlockEngine.BUNDLED_DOMAINS.size,
    val updatingFilters: Boolean = false,
    val statusNotice: String? = null,
) {
    val activeTab: BrowserTabUiState?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
}

/**
 * Owns live GeckoSession instances across the entire app lifetime so switching
 * between Browser, Tools, Queue, and Logs preserves open tabs and page state.
 */
@Singleton
class BrowserTabManager @Inject constructor(
    private val runtimeHolder: GeckoRuntimeHolder,
    private val adBlockEngine: AdBlockEngine,
    private val preferencesDataStore: UserPreferencesDataStore,
    private val browserHistoryDao: BrowserHistoryDao,
    private val downloadDao: DownloadDao,
    private val appLogger: AppLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sessions = LinkedHashMap<String, GeckoSession>()

    @Volatile
    private var adShieldEnabled: Boolean = true

    private val _state = MutableStateFlow(BrowserTabsSnapshot())
    val state: StateFlow<BrowserTabsSnapshot> = _state.asStateFlow()

    init {
        scope.launch {
            adBlockEngine.ensureInitialized()
            _state.update { it.copy(filterRuleCount = adBlockEngine.getRuleCount()) }
        }
        scope.launch {
            preferencesDataStore.preferences.collect { prefs ->
                adShieldEnabled = prefs.adShieldEnabled
            }
        }
    }

    fun getSession(tabId: String?): GeckoSession? {
        if (tabId == null) return sessions.values.firstOrNull()
        return sessions[tabId]
    }

    fun ensureTabForUrl(url: String, isPrivate: Boolean): String {
        val current = _state.value.activeTab
        if (current != null && current.isPrivate == isPrivate) {
            if (url.isNotBlank() && url != current.url) {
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
        session.loadUri(url)
        return tabId
    }

    private fun createPopupSessionUnopened(url: String, isPrivate: Boolean): GeckoSession {
        val tabId = "tab_${UUID.randomUUID().toString().take(8)}"
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(adShieldEnabled)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .build()
        val session = GeckoSession(settings)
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
        return session
    }

    fun switchTab(tabId: String) {
        if (sessions.containsKey(tabId)) {
            _state.update { it.copy(activeTabId = tabId) }
        }
    }

    fun closeTab(tabId: String) {
        val session = sessions.remove(tabId)
        session?.close()
        _state.update { snap ->
            val remaining = snap.tabs.filterNot { it.id == tabId }
            val nextActive = when {
                snap.activeTabId != tabId -> snap.activeTabId
                else -> remaining.lastOrNull()?.id
            }
            snap.copy(tabs = remaining, activeTabId = nextActive)
        }
    }

    fun closeAllPrivateTabs() {
        val privateIds = _state.value.tabs.filter { it.isPrivate }.map { it.id }
        privateIds.forEach { id ->
            sessions.remove(id)?.close()
        }
        _state.update { snap ->
            val remaining = snap.tabs.filterNot { it.isPrivate }
            val nextActive = if (snap.activeTabId in privateIds) remaining.lastOrNull()?.id else snap.activeTabId
            snap.copy(
                tabs = remaining,
                activeTabId = nextActive,
                statusNotice = if (privateIds.isNotEmpty()) "${privateIds.size} tab privasi ditutup" else null,
            )
        }
    }

    fun navigateTab(tabId: String, url: String) {
        val session = sessions[tabId] ?: return
        updateTab(tabId) { it.copy(url = url, isLoading = true, progress = 5) }
        session.loadUri(url)
    }

    fun goBack(tabId: String) {
        sessions[tabId]?.goBack()
    }

    fun goForward(tabId: String) {
        sessions[tabId]?.goForward()
    }

    fun reload(tabId: String) {
        sessions[tabId]?.reload()
    }

    fun stop(tabId: String) {
        sessions[tabId]?.stop()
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
    }

    fun clearNotice() {
        _state.update { it.copy(statusNotice = null) }
    }

    fun refreshAdBlockFilters() {
        if (_state.value.updatingFilters) return
        scope.launch {
            _state.update { it.copy(updatingFilters = true, statusNotice = "Memperbarui daftar filter...") }
            val result = adBlockEngine.refreshFromRemoteLists()
            result.onSuccess { count ->
                _state.update {
                    it.copy(
                        updatingFilters = false,
                        filterRuleCount = count,
                        statusNotice = "Filter AdBlock diperbarui ($count domain)",
                    )
                }
                appLogger.log("Smart Browser", "ADBLOCK_UPDATE", "Filter diperbarui: $count domain", LogLevel.SUCCESS)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        updatingFilters = false,
                        statusNotice = err.message ?: "Gagal memperbarui filter",
                    )
                }
                appLogger.log("Smart Browser", "ADBLOCK_UPDATE", "Gagal memperbarui filter", LogLevel.WARNING, err.message)
            }
        }
    }

    fun queueDownloadFromBrowser(url: String, filenameHint: String? = null, source: String = "browser") {
        val filename = filenameHint?.takeIf { it.isNotBlank() } ?: guessFilename(url)
        scope.launch {
            downloadDao.upsert(
                DownloadEntity(
                    id = "dl_${UUID.randomUUID().toString().take(8)}",
                    title = filename,
                    filename = filename,
                    url = url,
                    source = source,
                    status = DownloadStatus.QUEUED.name,
                    progress = 0,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    supportsRange = true,
                    targetDir = "/Download/WorkKit",
                    errorMessage = null,
                    createdAt = System.currentTimeMillis(),
                )
            )
            appLogger.log("Download Manager", "QUEUED", "Ditambahkan dari browser: $filename", LogLevel.INFO)
            _state.update { it.copy(statusNotice = "Ditambahkan ke antrean: $filename") }
        }
    }

    private fun attachDelegates(tabId: String, session: GeckoSession, isPrivate: Boolean) {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                updateTab(tabId) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                updateTab(tabId) { it.copy(canGoForward = canGoForward) }
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url.isNullOrBlank()) return
                updateTab(tabId) { it.copy(url = url) }
                sniffMediaUrl(tabId, url, url)
                if (!isPrivate && (url.startsWith("http://") || url.startsWith("https://"))) {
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
                sniffMediaUrl(tabId, uri, pageUrl ?: uri)

                val decision = adBlockEngine.evaluateNavigation(
                    targetUrl = uri,
                    currentPageUrl = pageUrl,
                    adShieldEnabled = adShieldEnabled,
                    isRedirect = request.isRedirect,
                    hasUserGesture = request.hasUserGesture,
                )
                return when (decision) {
                    NavigationDecision.ALLOW -> GeckoResult.fromValue(AllowOrDeny.ALLOW)
                    NavigationDecision.BLOCK_AD -> {
                        updateTab(tabId) { it.copy(blockedAds = it.blockedAds + 1) }
                        scope.launch { preferencesDataStore.incrementBlockedAds() }
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    NavigationDecision.BLOCK_REDIRECT,
                    NavigationDecision.BLOCK_EXTERNAL_INTENT -> {
                        updateTab(tabId) { it.copy(blockedRedirects = it.blockedRedirects + 1) }
                        scope.launch {
                            preferencesDataStore.incrementBlockedRedirects()
                            appLogger.log("Smart Browser", "REDIRECT_BLOCKED", "Diblokir: ${hostOf(uri)}")
                        }
                        _state.update { it.copy(statusNotice = "Redirect/intent eksternal diblokir") }
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    NavigationDecision.BLOCK_POPUP -> {
                        updateTab(tabId) { it.copy(blockedPopups = it.blockedPopups + 1) }
                        scope.launch { preferencesDataStore.incrementBlockedPopups() }
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val openerUrl = _state.value.tabs.firstOrNull { it.id == tabId }?.url
                if (adBlockEngine.shouldBlockPopup(uri, openerUrl, adShieldEnabled)) {
                    updateTab(tabId) { it.copy(blockedPopups = it.blockedPopups + 1) }
                    scope.launch {
                        preferencesDataStore.incrementBlockedPopups()
                        appLogger.log("Smart Browser", "POPUP_BLOCKED", "Popup diblokir: ${hostOf(uri)}")
                    }
                    _state.update { it.copy(statusNotice = "Popup mencurigakan diblokir") }
                    return null
                }
                val newSession = createPopupSessionUnopened(uri, isPrivate)
                return GeckoResult.fromValue(newSession)
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    updateTab(tabId) { it.copy(title = title) }
                }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val uri = response.uri
                if (uri.startsWith("http://") || uri.startsWith("https://")) {
                    queueDownloadFromBrowser(uri, source = "browser")
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                updateTab(tabId) { it.copy(isLoading = true, progress = 10, url = url) }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                updateTab(tabId) { it.copy(progress = progress, isLoading = progress in 1..99) }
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

    private fun updateTab(tabId: String, transform: (BrowserTabUiState) -> BrowserTabUiState) {
        _state.update { snap ->
            snap.copy(tabs = snap.tabs.map { if (it.id == tabId) transform(it) else it })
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
