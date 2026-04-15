package com.neuronotify.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuronotify.data.model.UserMode
import com.neuronotify.data.repository.NotificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ModesViewModel @Inject constructor(
    private val repository: NotificationRepository
) : ViewModel() {

    val currentMode: StateFlow<UserMode> = repository.observeUserPreferences()
        .map { it?.currentMode ?: UserMode.NORMAL }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserMode.NORMAL
        )

    fun setMode(mode: UserMode) {
        viewModelScope.launch {
            repository.updateUserMode(mode)
        }
    }
}
