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
import com.huinian.ideacapture.data.TodoItem

/** 提醒调度：AlarmManager 闹钟 + 通知栏，条目级提醒与开机恢复 */
object ReminderScheduler {

    const val CHANNEL_ID = "idea_reminder"
    const val EXTRA_ID = "reminder_id"
    const val EXTRA_CONTENT = "reminder_content"
    const val EXTRA_TODO_LINE = "todo_line"
    const val EXTRA_OPEN_ID = "open_id"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "灵感提醒",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "到点提醒你回看记下的灵感与待办"
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    /** 设定或更新一条灵感提醒；remindAt<=now 时取消 */
    fun schedule(context: Context, idea: Idea) {
        ensureChannel(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, idea)
        if (idea.remindAt <= System.currentTimeMillis()) {
            am.cancel(pi)
            return
        }
        setAlarm(am, idea.remindAt, pi)
    }

    fun cancel(context: Context, id: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(context, id))
    }

    /** 设定或更新一条正文待办的条目级提醒 */
    fun scheduleTodo(context: Context, todo: TodoItem) {
        ensureChannel(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = todoPendingIntent(context, todo)
        if (todo.remindAt <= System.currentTimeMillis()) {
            am.cancel(pi)
            return
        }
        setAlarm(am, todo.remindAt, pi)
    }

    fun cancelTodo(context: Context, memoId: String, lineIndex: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(todoPendingIntent(context, memoId, lineIndex, ""))
    }

    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            Log.w("ReminderScheduler", "exact alarm denied, fallback", e)
            am.set(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun flags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)

    private fun pendingIntent(context: Context, idea: Idea): PendingIntent =
        pendingIntent(context, idea.id, idea.content)

    private fun pendingIntent(context: Context, id: String, content: String = ""): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_CONTENT, content)
        }
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, flags())
    }

    private fun todoPendingIntent(context: Context, todo: TodoItem): PendingIntent =
        todoPendingIntent(context, todo.memoId, todo.lineIndex, todo.text)

    private fun todoPendingIntent(context: Context, memoId: String, lineIndex: Int, text: String): PendingIntent {
        val key = "$memoId#$lineIndex"
        val intent = Intent(context, TodoReminderReceiver::class.java).apply {
            putExtra(EXTRA_ID, memoId)
            putExtra(EXTRA_TODO_LINE, lineIndex)
            putExtra(EXTRA_CONTENT, text)
        }
        return PendingIntent.getBroadcast(context, key.hashCode(), intent, flags())
    }

    fun showNotification(context: Context, id: String, content: String) {
        post(context, id, "林吱吱 · 灵感提醒", content, id, -1)
    }

    fun showTodoNotification(context: Context, memoId: String, lineIndex: Int, text: String) {
        post(context, "$memoId#$lineIndex", "林吱吱 · 待办提醒", text, memoId, lineIndex)
    }

    private fun post(
        context: Context,
        tag: String,
        title: String,
        content: String,
        openId: String,
        todoLine: Int,
    ) {
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ID, openId)
            if (todoLine >= 0) putExtra(EXTRA_TODO_LINE, todoLine)
        }
        val pi = PendingIntent.getActivity(context, tag.hashCode(), open, flags())

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(tag.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w("ReminderScheduler", "post notification denied", e)
        }
    }
}
