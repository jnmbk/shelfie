package com.shelfie.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shelfie.app.data.local.UserPreferences
import com.shelfie.app.data.local.UserPreferencesRepository
import com.shelfie.app.domain.model.AppLanguage
import com.shelfie.app.domain.model.ScanMode
import com.shelfie.app.util.LocaleHelper
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val preferencesRepository: UserPreferencesRepository) : ViewModel() {
    val preferences: StateFlow<UserPreferences> =
        preferencesRepository.preferencesFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences()
        )

    fun selectLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferencesRepository.setLanguage(language)
            LocaleHelper.applyLanguage(language)
        }
    }

    fun selectScanMode(mode: ScanMode) {
        viewModelScope.launch {
            preferencesRepository.setScanMode(mode)
        }
    }

    fun saveGeminiConfig(apiKey: String, model: String) {
        viewModelScope.launch {
            preferencesRepository.setGeminiApiKey(apiKey)
            preferencesRepository.setGeminiModel(model)
        }
    }

    fun saveDefaultShelfLabel(label: String) {
        viewModelScope.launch {
            preferencesRepository.setDefaultShelfLabel(label)
        }
    }

    class Factory(private val preferencesRepository: UserPreferencesRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(preferencesRepository) as T
    }
}
