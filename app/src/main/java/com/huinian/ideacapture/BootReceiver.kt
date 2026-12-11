package com.huinian.ideacapture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 开机 / 应用更新后恢复所有未触发的提醒 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        try {
            val store = com.huinian.ideacapture.data.IdeaStore(context)
            store.getPendingReminders(System.currentTimeMillis()).forEach {
                ReminderScheduler.schedule(context, it)
            }
        } catch (_: Exception) {
            // 开机阶段DB偶发未就绪，忽略即可，下次开机仍会恢复
        }
    }
}
