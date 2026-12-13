package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kotha_caption_settings"
)

data class UserSettings(
    val captionLanguage: CaptionLanguage = CaptionLanguage.BILINGUAL,
    val defaultSourceApp: CallAppSource = CallAppSource.WHATSAPP,
    val captureMode: CaptureMode = CaptureMode.MIC_SPEAKER,
    val liveChunkCaptionsEnabled: Boolean = true,
    val autoRecordCallsEnabled: Boolean = true,
    val autoSyncWebsiteEnabled: Boolean = true,
    val alwaysActiveGuardEnabled: Boolean = true,
    val websiteWebhookUrl: String = ""
)

class UserSettingsRepository(private val context: Context) {
    private object Keys {
        val CAPTION_LANGUAGE = stringPreferencesKey("caption_language")
        val DEFAULT_SOURCE_APP = stringPreferencesKey("default_source_app")
        val CAPTURE_MODE = stringPreferencesKey("capture_mode")
        val LIVE_CHUNK_CAPTIONS = booleanPreferencesKey("live_chunk_captions")
        val AUTO_RECORD_CALLS = booleanPreferencesKey("auto_record_calls")
        val AUTO_SYNC_WEBSITE = booleanPreferencesKey("auto_sync_website")
        val ALWAYS_ACTIVE_GUARD = booleanPreferencesKey("always_active_guard")
        val WEBSITE_WEBHOOK_URL = stringPreferencesKey("website_webhook_url")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            captionLanguage = prefs[Keys.CAPTION_LANGUAGE]?.let {
                runCatching { CaptionLanguage.valueOf(it) }.getOrNull()
            } ?: CaptionLanguage.BILINGUAL,
            defaultSourceApp = prefs[Keys.DEFAULT_SOURCE_APP]?.let {
                runCatching { CallAppSource.valueOf(it) }.getOrNull()
            } ?: CallAppSource.WHATSAPP,
            captureMode = prefs[Keys.CAPTURE_MODE]?.let {
                runCatching { CaptureMode.valueOf(it) }.getOrNull()
            } ?: CaptureMode.MIC_SPEAKER,
            liveChunkCaptionsEnabled = prefs[Keys.LIVE_CHUNK_CAPTIONS] ?: true,
            autoRecordCallsEnabled = prefs[Keys.AUTO_RECORD_CALLS] ?: true,
            autoSyncWebsiteEnabled = prefs[Keys.AUTO_SYNC_WEBSITE] ?: true,
            alwaysActiveGuardEnabled = prefs[Keys.ALWAYS_ACTIVE_GUARD] ?: true,
            websiteWebhookUrl = prefs[Keys.WEBSITE_WEBHOOK_URL] ?: ""
        )
    }

    suspend fun setCaptionLanguage(language: CaptionLanguage) {
        context.settingsDataStore.edit { it[Keys.CAPTION_LANGUAGE] = language.name }
    }

    suspend fun setDefaultSourceApp(source: CallAppSource) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_SOURCE_APP] = source.name }
    }

    suspend fun setCaptureMode(mode: CaptureMode) {
        context.settingsDataStore.edit { it[Keys.CAPTURE_MODE] = mode.name }
    }

    suspend fun setLiveChunkCaptionsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LIVE_CHUNK_CAPTIONS] = enabled }
    }

    suspend fun setAutoRecordCallsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_RECORD_CALLS] = enabled }
    }

    suspend fun setAutoSyncWebsiteEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_SYNC_WEBSITE] = enabled }
    }

    suspend fun setAlwaysActiveGuardEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.ALWAYS_ACTIVE_GUARD] = enabled }
    }

    suspend fun setWebsiteWebhookUrl(url: String) {
        context.settingsDataStore.edit { it[Keys.WEBSITE_WEBHOOK_URL] = url.trim() }
    }
}
