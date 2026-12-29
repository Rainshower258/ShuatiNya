package com.example.english

import android.app.*
import android.content.*
import androidx.test.core.app.ApplicationProvider
import com.example.english.data.preferences.SettingsPreferences
import com.example.english.data.repository.SettingsRepository
import com.example.english.service.StudyReminderReceiver
import com.example.english.util.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class LabReminderTest {
    @Test fun quietNotificationAndSchedule()=runBlocking<Unit> {
        val app=ApplicationProvider.getApplicationContext<EnglishApp>()
        require(app.packageName.endsWith(".lab"))
        val manager=ReminderManager(app)
        val nm=app.getSystemService(NotificationManager::class.java)
        val s=SettingsRepository(app.database.settingsDao(),SettingsPreferences(app))
        require(!s.studyReminderEnabled.first())
        val initialTime=s.reminderTimeMillis.first()
        val initialType=s.reminderType.first()
        val orig=s.getAlarmRequestCode()
        var token=-1
        fun pending()=PendingIntent.getBroadcast(app,token,
            Intent(app,StudyReminderReceiver::class.java).setAction(StudyReminderReceiver.ACTION_STUDY_REMINDER),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        try {
            NotificationHelper.createNotificationChannel(app)
            val channel=nm.getNotificationChannel(NotificationHelper.CHANNEL_ID)
            assertNull(channel.sound)
            assertFalse(channel.shouldVibrate())
            assertTrue(nm.areNotificationsEnabled())
            s.updateReminderType("NOTIFICATION")
            s.updateStudyReminder(true)
            val before=System.currentTimeMillis()
            s.updateReminderTimeMillis(before)
            token=manager.scheduleNotificationReminder(before+3500)
            assertTrue(token>0)
            assertNotNull(pending())
            withTimeout(18000L) {
                while(nm.activeNotifications.none {it.id==NotificationHelper.NOTIFICATION_ID}) delay(200)
            }
            assertTrue(s.reminderTimeMillis.first()>System.currentTimeMillis())
            assertEquals(token,s.getAlarmRequestCode())
            assertNotNull(pending())
            manager.cancelNotificationReminder(token)
            assertNull(pending())
            NotificationHelper.cancelNotification(app)
        } finally {
            s.updateStudyReminder(false)
            if(token>0) manager.cancelNotificationReminder(token)
            NotificationHelper.cancelNotification(app)
            s.updateReminderType(initialType)
            s.updateReminderTimeMillis(initialTime)
            s.updateAlarmRequestCode(orig)
        }
    }
}
