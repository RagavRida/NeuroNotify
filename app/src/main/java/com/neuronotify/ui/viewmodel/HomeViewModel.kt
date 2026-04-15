package com.neuronotify.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuronotify.data.model.NotificationEntity
import com.neuronotify.data.model.NotificationStatus
import com.neuronotify.data.model.UserMode
import com.neuronotify.data.repository.NotificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: NotificationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun loadData() {
        viewModelScope.launch {
            // Observe recent notifications
            repository.getRecentNotifications(20).collect { notifications ->
                val todayStart = getTodayStartMillis()
                val todayNotifications = notifications.filter { it.timestamp >= todayStart }
                
                _uiState.update { state ->
                    state.copy(
                        recentNotifications = notifications,
                        todayCount = todayNotifications.size,
                        deliveredCount = todayNotifications.count { it.status == NotificationStatus.DELIVERED },
                        silencedCount = todayNotifications.count { it.status == NotificationStatus.SILENCED },
                        delayedCount = todayNotifications.count { it.status == NotificationStatus.DELAYED }
                    )
                }
            }
        }

        viewModelScope.launch {
            // Observe user preferences
            repository.observeUserPreferences().collect { prefs ->
                _uiState.update { state ->
                    state.copy(currentMode = prefs?.currentMode ?: UserMode.NORMAL)
                }
            }
        }
    }

    private fun getTodayStartMillis(): Long {
        val calendar = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }
}

data class HomeUiState(
    val recentNotifications: List<NotificationEntity> = emptyList(),
    val currentMode: UserMode = UserMode.NORMAL,
    val todayCount: Int = 0,
    val deliveredCount: Int = 0,
    val silencedCount: Int = 0,
    val delayedCount: Int = 0
)
