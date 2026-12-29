package com.example.english.data.repository

import com.example.english.data.local.dao.SettingsDao
import com.example.english.data.local.entity.SettingsEntity
import com.example.english.data.preferences.SettingsPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

class SettingsRepository(
    private val settingsDao: SettingsDao,
    private val preferences: SettingsPreferences
) {
    val settings: Flow<SettingsEntity> = settingsDao.getSettings()
        .map { it ?: SettingsEntity() }

    val fontSize: Flow<Float> = preferences.fontSizeFlow
    val backgroundColor: Flow<Long> = preferences.backgroundColorFlow
    val primaryColor: Flow<Long> = preferences.primaryColorFlow
    val themeMode: Flow<String> = preferences.themeModeFlow

    // 学习提醒相关 Flow
    val plan = preferences.plan
    suspend fun commitReminder(value: com.example.english.service.ReminderPlan) = preferences.commitReminder(value)
    val studyReminderEnabled: Flow<Boolean> = preferences.studyReminderEnabledFlow
    val reminderTimeMillis: Flow<Long> = preferences.reminderTimeMillisFlow
    val reminderType: Flow<String> = preferences.reminderTypeFlow

    // Device settings live in DataStore. Room retains only the auto-backup preference.
    suspend fun updateFontSize(value: Float) = preferences.updateFontSize(value)
    suspend fun updateBackgroundColor(value: Long) = preferences.updateBackgroundColor(value)
    suspend fun updateThemeMode(value: String) = preferences.updateThemeMode(value)
    suspend fun updateStudyReminder(value: Boolean) = preferences.updateStudyReminderEnabled(value)
    suspend fun updateReminderTimeMillis(value: Long) = preferences.updateReminderTimeMillis(value)
    suspend fun updateReminderType(value: String) = preferences.updateReminderType(value)
    suspend fun updateCalendarEventId(value: Long?) = preferences.updateCalendarEventId(value)
    suspend fun updateAlarmRequestCode(value: Int?) = preferences.updateAlarmRequestCode(value)
    suspend fun getCalendarEventId() = preferences.calendarEventId.first()
    suspend fun getAlarmRequestCode() = preferences.alarmRequestCode.first()
    suspend fun getTrialId() = preferences.trialId.first()
    suspend fun updateTrialId(value: Long?) = preferences.updateTrialId(value)

    suspend fun updateAutoBackup(enabled: Boolean) {
        ensureSettingsExists()
        settingsDao.updateAutoBackup(enabled)
    }

    suspend fun ensureSettingsExists() = settingsDao.insertIfAbsent(SettingsEntity())
}
