package com.example.english.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.english.MainActivity

/**
 * 通知帮助类
 * 负责创建和显示学习提醒通知
 */
object NotificationHelper {

    const val CHANNEL_ID = "lab_quiet_reminder"
    const val CHANNEL_NAME = "学习提醒"
    const val NOTIFICATION_ID = 1001

    /**
     * 创建通知渠道（Android 8.0+）
     */
    fun createNotificationChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
            description = "每日学习提醒通知"
            enableVibration(false)
            setSound(null, null)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /**
     * 显示学习提醒通知
     */
    fun showStudyNotification(context: Context) {
        // 确保通知渠道已创建
        createNotificationChannel(context)

        // 创建点击通知的意图
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // 构建通知
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info) // 使用系统默认图标
            .setContentTitle("📚 学习时间到了！")
            .setContentText("坚持每日学习，提升英语水平")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("现在是学习英语的好时机！\n坚持每日学习，进步看得见 💪")
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setSilent(true)
            .build()

        // 显示通知
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager
        notificationManager?.notify(NOTIFICATION_ID, notification)
    }

    /**
     * 取消通知
     */
    fun cancelNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager
        notificationManager?.cancel(NOTIFICATION_ID)
    }
}

