package com.workkit.workbench.feature.browser

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class PersistedTabRecord(
    val id: String,
    val title: String,
    val url: String,
    val desktopMode: Boolean = false,
)

@Serializable
data class PersistedBrowserState(
    val tabs: List<PersistedTabRecord> = emptyList(),
    val activeTabId: String? = null,
    val recentlyClosed: List<PersistedTabRecord> = emptyList(),
)

/**
 * Atomic JSON persistence for Smart Browser tabs and recently-closed tab history.
 *
 * Guarantees:
 * - Private/incognito tabs are NEVER persisted to disk.
 * - Uses `.tmp` staging + `fsync` + atomic rename on `Dispatchers.IO`.
 * - Corrupt or truncated files safely recover to an empty state instead of crashing.
 */
@Singleton
class BrowserTabStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val writeMutex = Mutex()
    private val stateFile: File get() = File(context.filesDir, STATE_FILE_NAME)
    private val tempFile: File get() = File(context.filesDir, "$STATE_FILE_NAME.tmp")

    suspend fun load(): PersistedBrowserState = withContext(Dispatchers.IO) {
        if (tempFile.exists()) {
            runCatching { tempFile.delete() }
        }
        val file = stateFile
        if (!file.exists()) return@withContext PersistedBrowserState()
        runCatching {
            decodeState(json, file.readText(Charsets.UTF_8))
        }.getOrElse {
            runCatching { file.delete() }
            PersistedBrowserState()
        }
    }

    suspend fun save(
        tabs: List<BrowserTabUiState>,
        activeTabId: String?,
        recentlyClosed: List<PersistedTabRecord>,
    ) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val payload = encodeState(json, buildPersistedState(tabs, activeTabId, recentlyClosed))
            runCatching {
                context.filesDir.mkdirs()
                FileOutputStream(tempFile).use { fos ->
                    fos.write(payload.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    fos.fd.sync()
                }
                if (!tempFile.renameTo(stateFile)) {
                    stateFile.writeText(payload, Charsets.UTF_8)
                    tempFile.delete()
                }
            }.onFailure {
                runCatching { if (tempFile.exists()) tempFile.delete() }
            }
        }
    }

    companion object {
        const val STATE_FILE_NAME = "browser_tabs.json"
        const val MAX_PERSISTED_TABS = 25
        const val MAX_RECENTLY_CLOSED = 10

        fun buildPersistedState(
            tabs: List<BrowserTabUiState>,
            activeTabId: String?,
            recentlyClosed: List<PersistedTabRecord>,
        ): PersistedBrowserState {
            val normalTabs = tabs
                .filterNot { it.isPrivate }
                .filter { it.url.isNotBlank() && isPersistableUrl(it.url) }
                .takeLast(MAX_PERSISTED_TABS)
                .map { tab ->
                    PersistedTabRecord(
                        id = tab.id,
                        title = tab.title.ifBlank { tab.url },
                        url = tab.url,
                        desktopMode = tab.desktopMode,
                    )
                }

            val resolvedActiveId = when {
                normalTabs.any { it.id == activeTabId } -> activeTabId
                else -> normalTabs.lastOrNull()?.id
            }

            val closedSafe = recentlyClosed
                .filter { it.url.isNotBlank() && isPersistableUrl(it.url) }
                .take(MAX_RECENTLY_CLOSED)

            return PersistedBrowserState(
                tabs = normalTabs,
                activeTabId = resolvedActiveId,
                recentlyClosed = closedSafe,
            )
        }

        fun encodeState(json: Json, state: PersistedBrowserState): String =
            json.encodeToString(PersistedBrowserState.serializer(), state)

        fun decodeState(json: Json, raw: String): PersistedBrowserState {
            val decoded = json.decodeFromString(PersistedBrowserState.serializer(), raw)
            return decoded.copy(
                tabs = decoded.tabs.filter { it.id.isNotBlank() && isPersistableUrl(it.url) }.takeLast(MAX_PERSISTED_TABS),
                recentlyClosed = decoded.recentlyClosed.filter { it.id.isNotBlank() && isPersistableUrl(it.url) }.take(MAX_RECENTLY_CLOSED),
            )
        }

        private fun isPersistableUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            return lower.startsWith("http://") || lower.startsWith("https://")
        }
    }
}
