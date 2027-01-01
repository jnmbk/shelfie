package com.shelfie.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shelfie.app.domain.model.AppLanguage
import com.shelfie.app.domain.model.LibraryViewMode
import com.shelfie.app.domain.model.ScanMode
import com.shelfie.app.domain.model.ShelfViewStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.shelfieDataStore: DataStore<Preferences> by preferencesDataStore(name = "shelfie_preferences")

data class UserPreferences(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val scanMode: ScanMode = ScanMode.AUTO,
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val defaultShelfLabel: String = "",
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val shelvesViewStyle: ShelfViewStyle = ShelfViewStyle.SPINE_3D
) {
    val hasGeminiApiKey: Boolean get() = geminiApiKey.isNotBlank()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    }
}

class UserPreferencesRepository(private val context: Context) {
    val preferencesFlow: Flow<UserPreferences> =
        context.shelfieDataStore.data.map { prefs ->
            UserPreferences(
                language = AppLanguage.fromTag(prefs[KEY_LANGUAGE]),
                scanMode =
                runCatching {
                    ScanMode.valueOf(prefs[KEY_SCAN_MODE] ?: ScanMode.AUTO.name)
                }.getOrDefault(ScanMode.AUTO),
                geminiApiKey = prefs[KEY_GEMINI_API_KEY].orEmpty(),
                geminiModel =
                prefs[KEY_GEMINI_MODEL]
                    ?.takeIf { it.isNotBlank() }
                    ?: UserPreferences.DEFAULT_GEMINI_MODEL,
                defaultShelfLabel = prefs[KEY_DEFAULT_SHELF_LABEL].orEmpty(),
                libraryViewMode =
                runCatching {
                    LibraryViewMode.valueOf(prefs[KEY_LIBRARY_VIEW_MODE] ?: LibraryViewMode.LIST.name)
                }.getOrDefault(LibraryViewMode.LIST),
                shelvesViewStyle =
                runCatching {
                    ShelfViewStyle.valueOf(prefs[KEY_SHELVES_VIEW_STYLE] ?: ShelfViewStyle.SPINE_3D.name)
                }.getOrDefault(ShelfViewStyle.SPINE_3D)
            )
        }

    suspend fun getPreferencesOnce(): UserPreferences = preferencesFlow.first()

    suspend fun setLanguage(language: AppLanguage) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_LANGUAGE] = language.tag
        }
    }

    suspend fun setScanMode(scanMode: ScanMode) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_SCAN_MODE] = scanMode.name
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_GEMINI_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setGeminiModel(model: String) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_GEMINI_MODEL] = model.trim().ifBlank { UserPreferences.DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun setDefaultShelfLabel(shelfLabel: String) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHELF_LABEL] = shelfLabel.trim()
        }
    }

    suspend fun setLibraryViewMode(viewMode: LibraryViewMode) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_LIBRARY_VIEW_MODE] = viewMode.name
        }
    }

    suspend fun setShelvesViewStyle(style: ShelfViewStyle) {
        context.shelfieDataStore.edit { prefs ->
            prefs[KEY_SHELVES_VIEW_STYLE] = style.name
        }
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_SCAN_MODE = stringPreferencesKey("scan_mode")
        private val KEY_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        private val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model")
        private val KEY_DEFAULT_SHELF_LABEL = stringPreferencesKey("default_shelf_label")
        private val KEY_LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        private val KEY_SHELVES_VIEW_STYLE = stringPreferencesKey("shelves_view_style")
    }
}
