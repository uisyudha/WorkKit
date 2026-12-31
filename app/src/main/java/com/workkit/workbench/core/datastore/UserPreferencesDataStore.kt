package com.workkit.workbench.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.workkit.workbench.domain.model.AdBlockStats
import com.workkit.workbench.domain.model.DohConfig
import com.workkit.workbench.domain.model.DohProviderId
import com.workkit.workbench.domain.model.FilterListId
import com.workkit.workbench.domain.model.SearchEngineId
import com.workkit.workbench.domain.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.workBenchDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "workbench_preferences"
)

@Singleton
class UserPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AD_SHIELD_ENABLED = booleanPreferencesKey("ad_shield_enabled")
        val ENABLED_FILTER_LISTS = stringSetPreferencesKey("enabled_filter_lists")
        val ADBLOCK_EXCEPTIONS = stringSetPreferencesKey("adblock_exceptions")
        val PRIVACY_MODE = booleanPreferencesKey("privacy_mode")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val DOH_ENABLED = booleanPreferencesKey("doh_enabled")
        val DOH_PROVIDER = stringPreferencesKey("doh_provider")
        val DOH_CUSTOM_URL = stringPreferencesKey("doh_custom_url")
        val DOH_STRICT_MODE = booleanPreferencesKey("doh_strict_mode")
        val BLOCKED_ADS = longPreferencesKey("blocked_ads")
        val BLOCKED_POPUPS = longPreferencesKey("blocked_popups")
        val BLOCKED_REDIRECTS = longPreferencesKey("blocked_redirects")
        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val DOWNLOAD_DIR = stringPreferencesKey("download_dir")
        val VIDEO_OUTPUT_DIR = stringPreferencesKey("video_output_dir")
        val AUDIO_OUTPUT_DIR = stringPreferencesKey("audio_output_dir")
        val AUTO_REGISTER_GALLERY = booleanPreferencesKey("auto_register_gallery")
        val DISABLED_MODULES = stringSetPreferencesKey("disabled_modules")
        val PLUGIN_MANIFEST_URL = stringPreferencesKey("plugin_manifest_url")
        val LEGACY_MIGRATED = booleanPreferencesKey("legacy_storage_migrated_v1")
    }

    val preferences: Flow<UserPreferences> = context.workBenchDataStore.data.map { prefs ->
        val searchEngine = SearchEngineId.entries.firstOrNull {
            it.name.equals(prefs[Keys.SEARCH_ENGINE], ignoreCase = true)
        } ?: SearchEngineId.GOOGLE

        val dohProvider = DohProviderId.entries.firstOrNull {
            it.name.equals(prefs[Keys.DOH_PROVIDER], ignoreCase = true)
        } ?: DohProviderId.CLOUDFLARE

        UserPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: false,
            adShieldEnabled = prefs[Keys.AD_SHIELD_ENABLED] ?: true,
            enabledFilterLists = prefs[Keys.ENABLED_FILTER_LISTS] ?: FilterListId.DEFAULT_ENABLED_KEYS,
            adBlockExceptions = prefs[Keys.ADBLOCK_EXCEPTIONS] ?: emptySet(),
            privacyMode = prefs[Keys.PRIVACY_MODE] ?: false,
            searchEngine = searchEngine,
            dohConfig = DohConfig(
                enabled = prefs[Keys.DOH_ENABLED] ?: true,
                provider = dohProvider,
                customUrl = prefs[Keys.DOH_CUSTOM_URL] ?: "",
                strictMode = prefs[Keys.DOH_STRICT_MODE] ?: false,
            ),
            adBlockStats = AdBlockStats(
                blockedAds = prefs[Keys.BLOCKED_ADS] ?: 0L,
                blockedPopups = prefs[Keys.BLOCKED_POPUPS] ?: 0L,
                blockedRedirects = prefs[Keys.BLOCKED_REDIRECTS] ?: 0L,
            ),
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT_DOWNLOADS] ?: 3).coerceIn(1, 6),
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
            downloadDir = prefs[Keys.DOWNLOAD_DIR] ?: "/Download/WorkKit",
            videoOutputDir = prefs[Keys.VIDEO_OUTPUT_DIR] ?: "/Movies/WorkKit",
            audioOutputDir = prefs[Keys.AUDIO_OUTPUT_DIR] ?: "/Music/WorkKit",
            autoRegisterGallery = prefs[Keys.AUTO_REGISTER_GALLERY] ?: true,
            disabledModules = prefs[Keys.DISABLED_MODULES] ?: emptySet(),
            pluginManifestUrl = prefs[Keys.PLUGIN_MANIFEST_URL] ?: "",
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.workBenchDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setAdShieldEnabled(enabled: Boolean) {
        context.workBenchDataStore.edit { it[Keys.AD_SHIELD_ENABLED] = enabled }
    }

    suspend fun setPrivacyMode(enabled: Boolean) {
        context.workBenchDataStore.edit { it[Keys.PRIVACY_MODE] = enabled }
    }

    suspend fun setSearchEngine(engine: SearchEngineId) {
        context.workBenchDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setDohConfig(config: DohConfig) {
        context.workBenchDataStore.edit {
            it[Keys.DOH_ENABLED] = config.enabled
            it[Keys.DOH_PROVIDER] = config.provider.name
            it[Keys.DOH_CUSTOM_URL] = config.customUrl.trim()
            it[Keys.DOH_STRICT_MODE] = config.strictMode
        }
    }

    suspend fun setWifiOnlyDownloads(wifiOnly: Boolean) {
        context.workBenchDataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = wifiOnly }
    }

    suspend fun setFilterListEnabled(listKey: String, enabled: Boolean) {
        context.workBenchDataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_FILTER_LISTS] ?: FilterListId.DEFAULT_ENABLED_KEYS
            prefs[Keys.ENABLED_FILTER_LISTS] = if (enabled) current + listKey else current - listKey
        }
    }

    suspend fun addAdBlockException(domain: String) {
        val clean = domain.trim().lowercase()
        if (clean.isEmpty()) return
        context.workBenchDataStore.edit { prefs ->
            val current = prefs[Keys.ADBLOCK_EXCEPTIONS] ?: emptySet()
            prefs[Keys.ADBLOCK_EXCEPTIONS] = current + clean
        }
    }

    suspend fun removeAdBlockException(domain: String) {
        val clean = domain.trim().lowercase()
        context.workBenchDataStore.edit { prefs ->
            val current = prefs[Keys.ADBLOCK_EXCEPTIONS] ?: emptySet()
            prefs[Keys.ADBLOCK_EXCEPTIONS] = current - clean
        }
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.workBenchDataStore.edit { it[Keys.MAX_CONCURRENT_DOWNLOADS] = count.coerceIn(1, 6) }
    }

    suspend fun setOutputDirs(downloadDir: String, videoDir: String, audioDir: String) {
        context.workBenchDataStore.edit {
            it[Keys.DOWNLOAD_DIR] = downloadDir.trim().ifBlank { "/Download/WorkKit" }
            it[Keys.VIDEO_OUTPUT_DIR] = videoDir.trim().ifBlank { "/Movies/WorkKit" }
            it[Keys.AUDIO_OUTPUT_DIR] = audioDir.trim().ifBlank { "/Music/WorkKit" }
        }
    }

    suspend fun setAutoRegisterGallery(enabled: Boolean) {
        context.workBenchDataStore.edit { it[Keys.AUTO_REGISTER_GALLERY] = enabled }
    }

    suspend fun incrementBlockedAds() {
        context.workBenchDataStore.edit { it[Keys.BLOCKED_ADS] = (it[Keys.BLOCKED_ADS] ?: 0L) + 1L }
    }

    suspend fun incrementBlockedPopups() {
        context.workBenchDataStore.edit { it[Keys.BLOCKED_POPUPS] = (it[Keys.BLOCKED_POPUPS] ?: 0L) + 1L }
    }

    suspend fun incrementBlockedRedirects() {
        context.workBenchDataStore.edit {
            it[Keys.BLOCKED_REDIRECTS] = (it[Keys.BLOCKED_REDIRECTS] ?: 0L) + 1L
        }
    }

    suspend fun setModuleEnabled(moduleKey: String, enabled: Boolean) {
        val clean = moduleKey.trim()
        if (clean.isEmpty()) return
        context.workBenchDataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_MODULES] ?: emptySet()
            prefs[Keys.DISABLED_MODULES] = if (enabled) current - clean else current + clean
        }
    }

    suspend fun setPluginManifestUrl(url: String) {
        context.workBenchDataStore.edit { it[Keys.PLUGIN_MANIFEST_URL] = url.trim() }
    }

    suspend fun markLegacyMigrated() {
        context.workBenchDataStore.edit { it[Keys.LEGACY_MIGRATED] = true }
    }
}
