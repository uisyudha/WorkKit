package com.workkit.workbench.core.datastore

import android.content.Context
import com.workkit.workbench.core.database.QuickAccessDao
import com.workkit.workbench.core.database.QuickAccessEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Explicit startup seeder & migration bridge from legacy Capacitor SharedPreferences
 * (`workkit_doh_prefs` and future WebView localStorage import) into Room + DataStore.
 */
@Singleton
class LegacyStorageMigrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataStore: UserPreferencesDataStore,
    private val quickAccessDao: QuickAccessDao,
) {
    suspend fun ensureDefaultsAndMigrateLegacy() = withContext(Dispatchers.IO) {
        val current = quickAccessDao.observeAll().first()
        if (current.isEmpty()) {
            quickAccessDao.upsertAll(DEFAULT_SHORTCUTS)
        } else if (current.map { it.id }.toSet() == LEGACY_DEFAULT_IDS) {
            // Upgrade untouched previous defaults to Google, YouTube, YT Music, and Spotify.
            current.forEach { quickAccessDao.deleteById(it.id) }
            quickAccessDao.upsertAll(DEFAULT_SHORTCUTS)
        }

        // Migrate native DoH SharedPreferences written by the Capacitor APK (WorkKitDohResolver)
        val legacyDohPrefs = context.getSharedPreferences("workkit_doh_prefs", Context.MODE_PRIVATE)
        if (legacyDohPrefs.contains("doh_enabled")) {
            val enabled = legacyDohPrefs.getBoolean("doh_enabled", true)
            val providerName = legacyDohPrefs.getString("doh_provider", "cloudflare") ?: "cloudflare"
            val customUrl = legacyDohPrefs.getString("doh_custom_url", "") ?: ""
            val provider = com.workkit.workbench.domain.model.DohProviderId.entries.firstOrNull {
                it.name.equals(providerName, ignoreCase = true)
            } ?: com.workkit.workbench.domain.model.DohProviderId.CLOUDFLARE
            preferencesDataStore.setDohConfig(
                com.workkit.workbench.domain.model.DohConfig(
                    enabled = enabled,
                    provider = provider,
                    customUrl = customUrl,
                )
            )
            preferencesDataStore.markLegacyMigrated()
        }
    }

    companion object {
        private val LEGACY_DEFAULT_IDS = setOf(
            "qa_google",
            "qa_youtube",
            "qa_wikipedia",
            "qa_jkn",
        )

        val DEFAULT_SHORTCUTS = listOf(
            QuickAccessEntity("qa_google", "Google", "https://www.google.com", "google", 0),
            QuickAccessEntity("qa_youtube", "YouTube", "https://m.youtube.com", "youtube", 1),
            QuickAccessEntity("qa_yt_music", "YT Music", "https://music.youtube.com", "youtube_music", 2),
            QuickAccessEntity("qa_spotify", "Spotify", "https://open.spotify.com", "spotify", 3),
        )
    }
}
