package com.example.english.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.english.EnglishApp
import com.example.english.data.local.entity.SettingsEntity
import com.example.english.data.preferences.Appearance
import com.example.english.service.ReminderCoordinator
import com.example.english.util.PermissionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as EnglishApp).services.settings
    private val reminders = ReminderCoordinator(app, repository)
    private val permissions = PermissionManager(app)
    private val notice = MutableStateFlow("")
    val message = notice.asStateFlow()

    val settings: StateFlow<SettingsEntity> = repository.settings
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsEntity()
        )

    val fontSize: StateFlow<Float> = repository.fontSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 16f)

    val backgroundColor: StateFlow<Long> = repository.backgroundColor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Appearance.NIGHT)

    val primaryColor: StateFlow<Long> = repository.primaryColor
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0xFF6200EE)

    val themeMode: StateFlow<String> = repository.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Appearance.DEFAULT_MODE)

    // 学习提醒相关状态
    val studyReminderEnabled: StateFlow<Boolean> = repository.studyReminderEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val reminderTimeMillis: StateFlow<Long> = repository.reminderTimeMillis
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val reminderType: StateFlow<String> = repository.reminderType
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "NOTIFICATION")

    fun updateFontSize(size: Float) {
        viewModelScope.launch {
            repository.updateFontSize(size)
        }
    }

    fun updateBackgroundColor(color: Long) {
        viewModelScope.launch {
            repository.updateBackgroundColor(color)
        }
    }

    fun updateThemeMode(mode: String) {
        viewModelScope.launch {
            repository.updateThemeMode(mode)
        }
    }

    fun updateAutoBackup(enabled: Boolean) {
        viewModelScope.launch { repository.updateAutoBackup(enabled) }
    }

    private fun coordinate(block: suspend () -> String) {
        viewModelScope.launch {
            notice.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: "未能更新提醒设置"
            }
        }
    }

    fun updateStudyReminder(enabled: Boolean, type: String, hour: Int, minute: Int) = coordinate {
        if (enabled) reminders.configure(true, type, hour, minute) else reminders.configure(enabled = false)
    }
    fun applyReminder(type: String, hour: Int, minute: Int) = coordinate {
        reminders.configure(type = type, hour = hour, minute = minute)
    }
    fun testReminder() = coordinate { reminders.test() }
    fun checkPermissions() = permissions.getMissingPermissions()
    fun openAppSettings() = permissions.openAppSettings()

    suspend fun getReminderStatus(): String {
        val type = reminderType.value


        return when (type) {
            "NOTIFICATION", "ALARM" -> {
                val requestCode = repository.getAlarmRequestCode()
                if (requestCode != null && requestCode > 0) {
                    "✅ 已设置${if (type == "NOTIFICATION") "通知" else "闹钟"}提醒 (ID: $requestCode)"
                } else {
                    "❌ 未设置或设置失败"
                }
            }
            "CALENDAR" -> {
                val eventId = repository.getCalendarEventId()
                if (eventId != null && eventId > 0) {
                    "✅ 已创建日历事件 (ID: $eventId)"
                } else {
                    "❌ 未创建或创建失败"
                }
            }
            else -> "⚠️ 未知提醒类型"
        }
    }

}
