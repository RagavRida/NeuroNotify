package com.neuronotify.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuronotify.data.local.NeuroNotifyDatabase
import com.neuronotify.data.model.UserPreferencesEntity
import com.neuronotify.data.repository.NotificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: NotificationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeUserPreferences().collect { prefs ->
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs?.naturalLanguagePreferences ?: "",
                        cloudEnabled = prefs?.cloudLlmEnabled ?: true,
                        onDeviceFallback = prefs?.onDeviceFallback ?: true,
                        dataRetentionHours = prefs?.dataRetentionHours ?: 24
                    )
                }
            }
        }
    }

    fun setPreferences(preferences: String) {
        viewModelScope.launch {
            repository.updateNaturalLanguagePreferences(preferences)
        }
    }

    fun setCloudEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = repository.getUserPreferences() ?: UserPreferencesEntity()
            repository.updateUserPreferences(current.copy(cloudLlmEnabled = enabled))
        }
    }

    fun setOnDeviceFallback(enabled: Boolean) {
        viewModelScope.launch {
            val current = repository.getUserPreferences() ?: UserPreferencesEntity()
            repository.updateUserPreferences(current.copy(onDeviceFallback = enabled))
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.cleanupOldNotifications(0) // Delete all
        }
    }
}

data class SettingsUiState(
    val preferences: String = "",
    val cloudEnabled: Boolean = true,
    val onDeviceFallback: Boolean = true,
    val dataRetentionHours: Int = 24
)
