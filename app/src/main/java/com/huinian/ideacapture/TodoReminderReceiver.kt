package com.huinian.ideacapture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.huinian.ideacapture.data.IdeaStore

/** 待办条目到点：校验未完成且时间已到，弹通知并清除该条提醒 */
class TodoReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val memoId = intent.getStringExtra(ReminderScheduler.EXTRA_ID) ?: return
        val lineIndex = intent.getIntExtra(ReminderScheduler.EXTRA_TODO_LINE, -1)
        if (lineIndex < 0) return
        var text = intent.getStringExtra(ReminderScheduler.EXTRA_CONTENT).orEmpty()

        try {
            val store = IdeaStore(context)
            val todo = store.getTodos(memoId).firstOrNull { it.lineIndex == lineIndex }
            if (todo == null || todo.done || todo.remindAt <= 0L || todo.remindAt > System.currentTimeMillis()) {
                return
            }
            text = todo.text
            store.updateTodoRemindAt(memoId, lineIndex, 0L)
        } catch (_: Exception) {
            // 读库失败时仍用 Intent 携带文本触达
        }

        if (text.isNotBlank()) {
            ReminderScheduler.showTodoNotification(context, memoId, lineIndex, text)
        }
    }
}
