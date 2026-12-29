package com.example.english.data.preferences

import android.content.Context
import com.example.english.service.ReminderPlan
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsPreferences(private val context: Context) {

    companion object {
        val FONT_SIZE = floatPreferencesKey("font_size")
        private val night = longPreferencesKey("night_background")
        private val day = longPreferencesKey("day_background")
        private fun colorKey(mode: String) = if (mode == "LIGHT") day else night
        val BG_COLOR = longPreferencesKey("background_color")
        val PRIMARY_COLOR = longPreferencesKey("primary_color")
        val THEME_MODE = stringPreferencesKey("theme_mode")

        // 学习提醒相关
        val STUDY_REMINDER_ENABLED = booleanPreferencesKey("study_reminder_enabled")
        val REMINDER_TIME_MILLIS = longPreferencesKey("reminder_time_millis")
        val REMINDER_TYPE = stringPreferencesKey("reminder_type")
        val TRIAL_ID = longPreferencesKey("trial_calendar_id")
        val CALENDAR_EVENT_ID = longPreferencesKey("calendar_event_id")
        val ALARM_REQUEST_CODE = intPreferencesKey("alarm_request_code")
    }

    val fontSizeFlow: Flow<Float> = context.dataStore.data
        .map { preferences ->
            preferences[FONT_SIZE] ?: 16f
        }

    val backgroundColorFlow: Flow<Long> = context.dataStore.data
        .map { preferences ->
            val mode = preferences[THEME_MODE] ?: Appearance.DEFAULT_MODE
            Appearance.background(mode, preferences[colorKey(mode)], preferences[BG_COLOR])
        }

    val primaryColorFlow: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[PRIMARY_COLOR] ?: 0xFF6200EE
        }

    val themeModeFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[THEME_MODE] ?: Appearance.DEFAULT_MODE
        }

    // 学习提醒相关 Flow
    val studyReminderEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[STUDY_REMINDER_ENABLED] ?: false
        }

    val reminderTimeMillisFlow: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[REMINDER_TIME_MILLIS] ?: 0L
        }

    val reminderTypeFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[REMINDER_TYPE] ?: "NOTIFICATION"
        }

    suspend fun updateFontSize(size: Float) {
        context.dataStore.edit { preferences ->
            preferences[FONT_SIZE] = size
        }
    }

    suspend fun updateBackgroundColor(color: Long) {
        context.dataStore.edit { preferences ->
            preferences[colorKey(preferences[THEME_MODE] ?: Appearance.DEFAULT_MODE)] = color
        }
    }

    suspend fun updatePrimaryColor(color: Long) {
        context.dataStore.edit { preferences ->
            preferences[PRIMARY_COLOR] = color
        }
    }

    suspend fun updateThemeMode(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[THEME_MODE] = mode
        }
    }

    val plan = context.dataStore.data.map { prefs ->
        ReminderPlan(
            prefs[STUDY_REMINDER_ENABLED] ?: false, prefs[REMINDER_TYPE] ?: "NOTIFICATION",
            prefs[REMINDER_TIME_MILLIS] ?: 0L, prefs[CALENDAR_EVENT_ID], prefs[ALARM_REQUEST_CODE]
        )
    }

    suspend fun commitReminder(plan: ReminderPlan) {
        context.dataStore.edit { prefs ->
            prefs[STUDY_REMINDER_ENABLED] = plan.enabled
            prefs[REMINDER_TYPE] = plan.channel
            prefs[REMINDER_TIME_MILLIS] = plan.time
            if (plan.event == null) prefs.remove(CALENDAR_EVENT_ID) else prefs[CALENDAR_EVENT_ID] = plan.event
            if (plan.alarm == null) prefs.remove(ALARM_REQUEST_CODE) else prefs[ALARM_REQUEST_CODE] = plan.alarm
        }
    }

    // 学习提醒相关更新方法
    suspend fun updateStudyReminderEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[STUDY_REMINDER_ENABLED] = enabled
        }
    }

    suspend fun updateReminderTimeMillis(timeMillis: Long) {
        context.dataStore.edit { preferences ->
            preferences[REMINDER_TIME_MILLIS] = timeMillis
        }
    }

    suspend fun updateReminderType(type: String) {
        context.dataStore.edit { preferences ->
            preferences[REMINDER_TYPE] = type
        }
    }

    val calendarEventId = context.dataStore.data.map { it[CALENDAR_EVENT_ID] }
    val alarmRequestCode = context.dataStore.data.map { it[ALARM_REQUEST_CODE] }
    val trialId = context.dataStore.data.map { it[TRIAL_ID] }

    suspend fun updateTrialId(id: Long?) {
        context.dataStore.edit { if (id == null) it.remove(TRIAL_ID) else it[TRIAL_ID] = id }
    }

    suspend fun updateCalendarEventId(eventId: Long?) {
        context.dataStore.edit { preferences ->
            if (eventId != null) {
                preferences[CALENDAR_EVENT_ID] = eventId
            } else {
                preferences.remove(CALENDAR_EVENT_ID)
            }
        }
    }

    suspend fun updateAlarmRequestCode(requestCode: Int?) {
        context.dataStore.edit { preferences ->
            if (requestCode != null) {
                preferences[ALARM_REQUEST_CODE] = requestCode
            } else {
                preferences.remove(ALARM_REQUEST_CODE)
            }
        }
    }
}
