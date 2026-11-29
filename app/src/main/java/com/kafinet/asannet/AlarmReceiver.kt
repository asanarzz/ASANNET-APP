package com.kafinet.asannet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** وقتی زمان آلارم / یادآوری / «چرت» می‌رسد، زنگ را روشن می‌کند؛ بعد از ریبوت آلارم‌ها را دوباره می‌سازد. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AlarmScheduler.ACTION_ALARM -> {
                val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
                val a = AlarmStore.get(context, id) ?: return
                if (!a.enabled) return
                if (a.daysMask == 0) {
                    // آلارم یک‌بار مصرف بعد از زنگ خاموش می‌شود
                    AlarmStore.setEnabled(context, id, false)
                } else {
                    AlarmScheduler.scheduleAlarm(context, a)
                }
                AlarmService.start(context, a.label.ifEmpty { "آلارم" }, "", a.timeLabel())
            }
            AlarmScheduler.ACTION_REMINDER -> {
                val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
                val r = ReminderStore.all(context).firstOrNull { it.id == id } ?: return
                AlarmService.start(context, "یادآوری", r.text, r.timeLabel())
            }
            AlarmScheduler.ACTION_SNOOZE -> {
                AlarmService.start(
                    context,
                    intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "آلارم",
                    intent.getStringExtra(AlarmScheduler.EXTRA_TEXT) ?: "",
                    intent.getStringExtra(AlarmScheduler.EXTRA_TIME) ?: ""
                )
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                AlarmScheduler.rescheduleAll(context)
        }
    }
}
