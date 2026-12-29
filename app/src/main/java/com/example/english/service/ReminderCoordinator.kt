package com.example.english.service

import android.content.Context
import com.example.english.data.repository.SettingsRepository
import com.example.english.util.NotificationHelper
import com.example.english.util.PermissionManager
import com.example.english.util.ReminderManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Calendar test events are one-shot and separately owned. No repeating ID can be replaced by a test. */
class CalendarTrial(
    private val read: suspend () -> Long?,
    private val store: suspend (Long?) -> Unit,
    private val remove: (Long) -> Boolean,
    private val createOnce: (Long) -> Long?
) {
    suspend fun clear() {
        val id = read() ?: return
        check(remove(id)) { "无法移除日历测试事件，请核对权限" }
        store(null)
    }

    suspend fun schedule(time: Long) {
        clear()
        val id = requireNotNull(createOnce(time)) { "无法创建测试日程" }
        try {
            store(id)
        } catch (e: Exception) {
            remove(id)
            throw e
        }
    }
}

class ReminderCoordinator(private val context: Context, private val settings: SettingsRepository) {
    private val manager = ReminderManager(context)
    private val permissions = PermissionManager(context)
    private val trial = CalendarTrial(settings::getTrialId, settings::updateTrialId, manager::deleteCalendarEvent) {
        manager.createCalendarEvent(it, repeatDaily = false)
    }

    companion object {
        // The broadcast receiver and all settings screens share the same scheduler.
        private val lock = Mutex()
        suspend fun <T> serialized(block: suspend () -> T) = withContext(Dispatchers.IO) {
            lock.withLock { block() }
        }
    }

    suspend fun configure(enabled: Boolean? = null, type: String? = null, hour: Int? = null, minute: Int? = null) =
        serialized {
            val old = settings.plan.first()
            val active = enabled ?: old.enabled
            val channel = type ?: old.channel
            val clock = Calendar.getInstance().apply { if (old.time > 0) timeInMillis = old.time }
            val next = manager.calculateNextReminderTime(
                hour ?: if (old.time > 0) clock.get(Calendar.HOUR_OF_DAY) else 9,
                minute ?: if (old.time > 0) clock.get(Calendar.MINUTE) else 0
            )
            if (active) requirePermission(channel)
            val switch = ReminderSwitch(
                { manager.createCalendarEvent(it) }, manager::scheduleNotificationReminder,
                manager::deleteCalendarEvent, manager::cancelNotificationReminder, settings::commitReminder
            )
            switch.replace(old, active, channel, next)
            if (!active || channel != "CALENDAR") trial.clear()
            when {
                active -> "已设置每日提醒"
                old.enabled -> "已关闭每日提醒"
                else -> "已保存提醒方式，提醒仍为关闭状态"
            }
        }

    suspend fun test() = serialized {
        val type = settings.reminderType.first()
        requirePermission(type)
        if (type == "CALENDAR") {
            trial.schedule(System.currentTimeMillis() + 3600000L)
            "已创建单次测试日程，关闭提醒时清除"
        } else {
            NotificationHelper.showStudyNotification(context)
            "已发送一条静默测试通知"
        }
    }

    private fun requirePermission(type: String) {
        if (type == "CALENDAR") require(permissions.checkCalendarPermission()) { "请先授权日历" }
        else require(permissions.checkNotificationPermission()) { "请先允许通知" }
    }
}
