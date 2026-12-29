package com.example.english.service

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

data class ReminderPlan(
    val enabled: Boolean,
    val channel: String,
    val time: Long,
    val event: Long? = null,
    val alarm: Int? = null
)

/** Allocate a distinct handle, commit the full plan, then retire the old handle.
 * A failed allocation must not change any existing schedule or preference. */
class ReminderSwitch(
    private val calendar: (Long) -> Long?,
    private val alarm: (Long, Int) -> Int,
    private val removeEvent: (Long) -> Boolean,
    private val cancelAlarm: (Int) -> Boolean,
    private val commit: suspend (ReminderPlan) -> Unit
) {
    private fun release(plan: ReminderPlan) {
        plan.event?.let { check(removeEvent(it)) { "无法取消日历事件" } }
        plan.alarm?.let { check(cancelAlarm(it)) { "无法取消定时通知" } }
    }

    suspend fun replace(old: ReminderPlan, enabled: Boolean, channel: String, time: Long) =
        withContext(NonCancellable) {
            val requested = ReminderPlan(enabled, channel, time)
            val next = when {
                !enabled -> requested
                channel == "CALENDAR" -> {
                    val id = calendar(time)
                    require(id != null && id > 0 && id != old.event) { "日历不可用，原设置未更改" }
                    requested.copy(event = id)
                }
                else -> {
                    val slot = if (old.alarm == 1228) 1229 else 1228
                    val code = alarm(time, slot)
                    check(code == slot) { "通知设置失败，原设置未更改" }
                    requested.copy(alarm = code)
                }
            }
            try {
                commit(next)
            } catch (failure: Exception) {
                release(next)
                throw failure
            }
            try {
                release(old)
            } catch (failure: Exception) {
                commit(old)
                release(next)
                throw failure
            }
            next
        }
}
