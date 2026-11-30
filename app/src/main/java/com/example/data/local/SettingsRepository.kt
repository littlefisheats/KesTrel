package com.example.data.local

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
import com.example.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "streamvault_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val BLOCK_TRACKERS = booleanPreferencesKey("block_trackers")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val BLOCK_THIRD_PARTY_SCRIPTS = booleanPreferencesKey("block_third_party_scripts")
        val AUTO_SHOW_DOWNLOAD_SHEET = booleanPreferencesKey("auto_show_download_sheet")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
        val THEME_MODE = stringPreferencesKey("theme_mode") // "system", "dark", "light"
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val CUSTOM_BLOCKED_DOMAINS = stringSetPreferencesKey("custom_blocked_domains")
        val WHITELISTED_DOMAINS = stringSetPreferencesKey("whitelisted_domains")
        val SHOW_HOW_TO = booleanPreferencesKey("show_how_to")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val themeOverride = when (prefs[Keys.THEME_MODE]) {
            "dark" -> true
            "system" -> null
            else -> false
        }
        AppSettings(
            adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
            blockTrackers = prefs[Keys.BLOCK_TRACKERS] ?: true,
            blockPopups = prefs[Keys.BLOCK_POPUPS] ?: true,
            blockThirdPartyScripts = prefs[Keys.BLOCK_THIRD_PARTY_SCRIPTS] ?: true,
            autoShowDownloadSheet = prefs[Keys.AUTO_SHOW_DOWNLOAD_SHEET] ?: true,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 5),
            darkThemeOverride = themeOverride,
            totalAdsBlocked = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
            customBlockedDomains = prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet(),
            whitelistedDomains = prefs[Keys.WHITELISTED_DOMAINS] ?: emptySet(),
            showHowToGuide = prefs[Keys.SHOW_HOW_TO] ?: true
        )
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setBlockTrackers(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BLOCK_TRACKERS] = enabled }
    }

    suspend fun setBlockPopups(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BLOCK_POPUPS] = enabled }
    }

    suspend fun setBlockThirdPartyScripts(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BLOCK_THIRD_PARTY_SCRIPTS] = enabled }
    }

    suspend fun setAutoShowDownloadSheet(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_SHOW_DOWNLOAD_SHEET] = enabled }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_CONCURRENT] = count.coerceIn(1, 5) }
    }

    suspend fun setThemeMode(darkOverride: Boolean?) {
        context.settingsDataStore.edit {
            it[Keys.THEME_MODE] = when (darkOverride) {
                true -> "dark"
                false -> "light"
                null -> "system"
            }
        }
    }

    suspend fun incrementAdsBlocked(delta: Long = 1L) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = current + delta
        }
    }

    suspend fun resetAdsBlockedCounter() {
        context.settingsDataStore.edit { it[Keys.TOTAL_ADS_BLOCKED] = 0L }
    }

    suspend fun addCustomBlockedDomain(rawDomain: String) {
        val clean = sanitizeHost(rawDomain) ?: return
        context.settingsDataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet()) + clean
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = updated
        }
    }

    suspend fun removeCustomBlockedDomain(domain: String) {
        context.settingsDataStore.edit { prefs ->
            val updated = (prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet()) - domain
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = updated
        }
    }

    suspend fun addWhitelistedDomain(rawDomain: String) {
        val clean = sanitizeHost(rawDomain) ?: return
        context.settingsDataStore.edit { prefs ->
            val updated = (prefs[Keys.WHITELISTED_DOMAINS] ?: emptySet()) + clean
            prefs[Keys.WHITELISTED_DOMAINS] = updated
        }
    }

    suspend fun removeWhitelistedDomain(domain: String) {
        context.settingsDataStore.edit { prefs ->
            val updated = (prefs[Keys.WHITELISTED_DOMAINS] ?: emptySet()) - domain
            prefs[Keys.WHITELISTED_DOMAINS] = updated
        }
    }

    suspend fun dismissHowToGuide() {
        context.settingsDataStore.edit { it[Keys.SHOW_HOW_TO] = false }
    }

    private fun sanitizeHost(input: String): String? {
        val cleaned = input.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore("/")
            .substringBefore(":")
        return cleaned.takeIf { it.isNotBlank() && it.contains('.') }
    }
}
