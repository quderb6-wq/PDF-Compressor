package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AutoSaveSettings
import com.example.domain.model.CompressionPreset
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "pdf_compressor_settings")

class PreferencesDataStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_PRESET = stringPreferencesKey("default_preset")
        val AUTO_SAVE_ENABLED = booleanPreferencesKey("auto_save_enabled")
        val AUTO_SAVE_URI = stringPreferencesKey("auto_save_uri")
        val AUTO_SAVE_LABEL = stringPreferencesKey("auto_save_label")
    }

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE]
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    val defaultPreset: Flow<CompressionPreset> = context.settingsDataStore.data.map { prefs ->
        val raw = prefs[Keys.DEFAULT_PRESET]
        CompressionPreset.entries.firstOrNull { it.name == raw } ?: CompressionPreset.RECOMMENDED
    }

    val autoSaveSettings: Flow<AutoSaveSettings> = context.settingsDataStore.data.map { prefs ->
        val uri = prefs[Keys.AUTO_SAVE_URI]
        val enabled = (prefs[Keys.AUTO_SAVE_ENABLED] ?: false) && !uri.isNullOrBlank()
        AutoSaveSettings(
            enabled = enabled,
            treeUriString = uri,
            folderDisplayName = prefs[Keys.AUTO_SAVE_LABEL]
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setDefaultPreset(preset: CompressionPreset) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PRESET] = preset.name
        }
    }

    suspend fun setAutoSaveFolder(treeUriString: String?, folderName: String?, enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            if (treeUriString.isNullOrBlank()) {
                prefs.remove(Keys.AUTO_SAVE_URI)
                prefs.remove(Keys.AUTO_SAVE_LABEL)
                prefs[Keys.AUTO_SAVE_ENABLED] = false
            } else {
                prefs[Keys.AUTO_SAVE_URI] = treeUriString
                prefs[Keys.AUTO_SAVE_LABEL] = folderName ?: "Selected Folder"
                prefs[Keys.AUTO_SAVE_ENABLED] = enabled
            }
        }
    }

    suspend fun setAutoSaveEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            val hasUri = !prefs[Keys.AUTO_SAVE_URI].isNullOrBlank()
            prefs[Keys.AUTO_SAVE_ENABLED] = enabled && hasUri
        }
    }
}
