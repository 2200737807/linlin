package com.huinian.ideacapture

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.huinian.ideacapture.data.Idea

/** 提醒调度：AlarmManager 闹钟 + 通知栏，闹钟随重启恢复 */
object ReminderScheduler {

    const val CHANNEL_ID = "idea_reminder"
    const val EXTRA_ID = "reminder_id"
    const val EXTRA_CONTENT = "reminder_content"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "灵感提醒",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "到点提醒你回看记下的灵感"
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    /** 设定或更新一条提醒；remindAt<=now 时取消 */
    fun schedule(context: Context, idea: Idea) {
        ensureChannel(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, idea)
        if (idea.remindAt <= System.currentTimeMillis()) {
            am.cancel(pi)
            return
        }
        try {
            // 精确闹钟：备忘录场景需要尽量准时
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, idea.remindAt, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, idea.remindAt, pi)
            }
        } catch (e: SecurityException) {
            // 个别厂商 ROM 限制精确闹钟时降级为普通闹钟，功能不失效
            Log.w("ReminderScheduler", "exact alarm denied, fallback", e)
            am.set(AlarmManager.RTC_WAKEUP, idea.remindAt, pi)
        }
    }

    fun cancel(context: Context, id: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(context, id))
    }

    private fun pendingIntent(context: Context, idea: Idea): PendingIntent =
        pendingIntent(context, idea.id, idea.content)

    private fun pendingIntent(context: Context, id: String, content: String = ""): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_CONTENT, content)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, flags)
    }

    fun showNotification(context: Context, id: String, content: String) {
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pi = PendingIntent.getActivity(context, id.hashCode(), open, openFlags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("林吱吱 · 灵感提醒")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w("ReminderScheduler", "post notification denied", e)
        }
    }
}
