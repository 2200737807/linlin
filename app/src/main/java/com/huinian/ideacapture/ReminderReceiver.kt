package com.huinian.ideacapture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 闹钟到点：弹通知栏提醒，并从库中重新读取最新内容 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReminderScheduler.EXTRA_ID) ?: return
        var content = intent.getStringExtra(ReminderScheduler.EXTRA_CONTENT).orEmpty()

        // 内容可能在设定后被编辑过，读库取最新文本
        try {
            val store = com.huinian.ideacapture.data.IdeaStore(context)
            val latest = store.getAllActive().firstOrNull { it.id == id }
            if (latest != null && latest.remindAt in 1..System.currentTimeMillis()) {
                content = latest.content
                // 提醒已触发，清掉时间戳避免开机重复恢复
                store.update(latest.copy(remindAt = 0L, dirty = true))
            }
        } catch (_: Exception) {
            // 读库失败就用 Intent 里带的原文，不影响提醒触达
        }

        if (content.isNotBlank()) {
            ReminderScheduler.showNotification(context, id, content)
        }
    }
}
