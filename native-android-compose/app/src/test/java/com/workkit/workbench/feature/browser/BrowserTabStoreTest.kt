package com.workkit.workbench.feature.browser

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTabStoreTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun buildPersistedState_excludesPrivateAndNonHttpTabs() {
        val tabs = listOf(
            BrowserTabUiState(
                id = "tab_1",
                title = "Example",
                url = "https://example.com",
                isPrivate = false,
                desktopMode = false,
            ),
            BrowserTabUiState(
                id = "tab_priv",
                title = "Secret",
                url = "https://duckduckgo.com/?q=secret",
                isPrivate = true,
                desktopMode = false,
            ),
            BrowserTabUiState(
                id = "tab_blank",
                title = "Blank",
                url = "about:blank",
                isPrivate = false,
                desktopMode = false,
            ),
            BrowserTabUiState(
                id = "tab_2",
                title = "Kotlin",
                url = "https://kotlinlang.org",
                isPrivate = false,
                desktopMode = true,
            ),
        )

        val persisted = BrowserTabStore.buildPersistedState(
            tabs = tabs,
            activeTabId = "tab_priv",
            recentlyClosed = listOf(
                PersistedTabRecord("closed_1", "Wiki", "https://en.wikipedia.org", desktopMode = false),
                PersistedTabRecord("closed_bad", "Bad", "javascript:alert(1)", desktopMode = false),
            ),
        )

        assertEquals(listOf("tab_1", "tab_2"), persisted.tabs.map { it.id })
        assertEquals("tab_2", persisted.activeTabId)
        assertTrue(persisted.tabs.last().desktopMode)
        assertEquals(listOf("closed_1"), persisted.recentlyClosed.map { it.id })
    }

    @Test
    fun encodeAndDecodeState_roundTripsPersistedTabsAndClosedHistory() {
        val original = PersistedBrowserState(
            tabs = listOf(
                PersistedTabRecord("t1", "Home", "https://example.org", desktopMode = false),
                PersistedTabRecord("t2", "Docs", "https://developer.android.com", desktopMode = true),
            ),
            activeTabId = "t1",
            recentlyClosed = listOf(
                PersistedTabRecord("c1", "Closed", "https://news.ycombinator.com", desktopMode = false),
            ),
        )

        val encoded = BrowserTabStore.encodeState(json, original)
        val decoded = BrowserTabStore.decodeState(json, encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun buildPersistedState_capsTabsAndRecentlyClosed() {
        val manyTabs = (1..40).map { i ->
            BrowserTabUiState(
                id = "tab_$i",
                title = "Page $i",
                url = "https://example.com/$i",
                isPrivate = false,
                desktopMode = false,
            )
        }
        val manyClosed = (1..20).map { i ->
            PersistedTabRecord("c_$i", "Closed $i", "https://example.org/$i", desktopMode = false)
        }

        val persisted = BrowserTabStore.buildPersistedState(manyTabs, "tab_40", manyClosed)

        assertEquals(BrowserTabStore.MAX_PERSISTED_TABS, persisted.tabs.size)
        assertEquals("tab_40", persisted.tabs.last().id)
        assertEquals(BrowserTabStore.MAX_RECENTLY_CLOSED, persisted.recentlyClosed.size)
    }
}
