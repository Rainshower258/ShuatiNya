package com.example.english.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.english.EnglishApp
import com.example.english.util.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.Calendar

class StudyReminderReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STUDY_REMINDER = "com.example.english.STUDY_REMINDER"

        suspend fun refresh(app: EnglishApp, fired: Boolean, slot: Int = 1228) {
            val settings = app.services.settings
            val plan = settings.plan.first()
            if (!plan.enabled || plan.channel == "CALENDAR" || plan.time <= 0) return
            val activeSlot = plan.alarm ?: 1228
            if (fired && slot != activeSlot) return
            val saved = plan.time
            val manager = ReminderManager(app)
            val clock = Calendar.getInstance().apply { timeInMillis = saved }
            val next = manager.calculateNextReminderTime(clock.get(Calendar.HOUR_OF_DAY), clock.get(Calendar.MINUTE))
            val code = manager.scheduleNotificationReminder(next, activeSlot)
            if (code > 0) settings.commitReminder(plan.copy(alarm = code, time = next))
            if (fired && PermissionManager(app).checkNotificationPermission()) NotificationHelper.showStudyNotification(app)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STUDY_REMINDER && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderCoordinator.serialized {
                    refresh(context.applicationContext as EnglishApp, intent.action == ACTION_STUDY_REMINDER, intent.getIntExtra("slot", 1228))
                }
            }
            catch (e: Exception) { AppLogger.e("学习提醒调度失败", e) }
            finally { pending.finish() }
        }
    }
}
