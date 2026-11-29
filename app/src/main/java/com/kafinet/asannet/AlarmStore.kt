package com.kafinet.asannet

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * یک آلارم ساعت.
 * daysMask: بیت 0 = شنبه ... بیت 6 = جمعه. مقدار 0 یعنی فقط یک‌بار (نزدیک‌ترین زمان).
 */
data class AlarmItem(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val label: String,
    val daysMask: Int,
    val enabled: Boolean
) {
    fun timeLabel(): String = String.format(java.util.Locale.ENGLISH, "%02d:%02d", hour, minute)

    fun repeatsOn(dayIndex: Int): Boolean = ((daysMask shr dayIndex) and 1) == 1

    fun daysSummary(): String = when {
        daysMask == 0 -> "یک‌بار"
        daysMask == 127 -> "هر روز"
        else -> (0..6).filter { repeatsOn(it) }.joinToString("، ") { CalendarEngine.weekDayNames[it] }
    }
}

/** ذخیره‌ی آلارم‌ها روی گوشی. */
object AlarmStore {
    private const val PREFS = "kafinet_alarms"
    private const val KEY_LIST = "list"
    private const val KEY_NEXT_ID = "next_id"

    fun all(context: Context): List<AlarmItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<AlarmItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    AlarmItem(
                        o.getInt("id"), o.getInt("h"), o.getInt("m"),
                        o.optString("l"), o.optInt("d"), o.optBoolean("e", true)
                    )
                )
            }
            out.sortedBy { it.hour * 60 + it.minute }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun get(context: Context, id: Int): AlarmItem? = all(context).firstOrNull { it.id == id }

    private fun write(context: Context, list: List<AlarmItem>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject().put("id", a.id).put("h", a.hour).put("m", a.minute)
                    .put("l", a.label).put("d", a.daysMask).put("e", a.enabled)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LIST, arr.toString()).commit()
    }

    /** آلارم جدید (id = 0) یا ویرایش آلارم موجود؛ بعد از ذخیره زمان‌بندی هم می‌شود. */
    fun save(context: Context, item: AlarmItem): AlarmItem {
        var saved = item
        if (item.id == 0) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val id = prefs.getInt(KEY_NEXT_ID, 1)
            prefs.edit().putInt(KEY_NEXT_ID, id + 1).commit()
            saved = item.copy(id = id)
        }
        val list = all(context).filter { it.id != saved.id } + saved
        write(context, list)
        if (saved.enabled) AlarmScheduler.scheduleAlarm(context, saved) else AlarmScheduler.cancelAlarm(context, saved.id)
        return saved
    }

    fun setEnabled(context: Context, id: Int, enabled: Boolean) {
        val a = get(context, id) ?: return
        save(context, a.copy(enabled = enabled))
    }

    fun delete(context: Context, id: Int) {
        AlarmScheduler.cancelAlarm(context, id)
        write(context, all(context).filter { it.id != id })
    }
}

/** زمان‌بندی آلارم‌ها با AlarmManager.setAlarmClock (دقیق، حتی در حالت Doze، بدون نیاز به مجوز ویژه). */
object AlarmScheduler {
    const val ACTION_ALARM = "com.kafinet.asannet.ALARM_FIRE"
    const val ACTION_REMINDER = "com.kafinet.asannet.REMINDER_FIRE"
    const val ACTION_SNOOZE = "com.kafinet.asannet.ALARM_SNOOZE_FIRE"

    const val EXTRA_ID = "alarm_id"
    const val EXTRA_TITLE = "alarm_title"
    const val EXTRA_TEXT = "alarm_text"
    const val EXTRA_TIME = "alarm_time"

    private const val CODE_ALARM_BASE = 100000
    private const val CODE_SNOOZE = 800000

    fun pending(
        context: Context, requestCode: Int, action: String, id: Int,
        title: String? = null, text: String? = null, time: String? = null
    ): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id)
        if (title != null) i.putExtra(EXTRA_TITLE, title)
        if (text != null) i.putExtra(EXTRA_TEXT, text)
        if (time != null) i.putExtra(EXTRA_TIME, time)
        return PendingIntent.getBroadcast(
            context, requestCode, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** آیا اجازه‌ی «آلارم‌های دقیق» داده شده؟ (اندروید ۱۲ به بعد ممکنه خاموش باشه) */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    /**
     * آلارم را می‌گذارد. هیچ‌وقت کرش نمی‌کند: اگر اجازه‌ی آلارم دقیق نباشد، آلارم تقریبی می‌گذارد
     * (ممکنه چند دقیقه دیر برسد) تا بعد از دادن اجازه‌ی «آلارم و یادآوری» دقیق شود.
     */
    fun setClock(context: Context, pi: PendingIntent, triggerAt: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (canScheduleExact(context)) {
                val show = PendingIntent.getActivity(
                    context, 0, Intent(context, AlarmsActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (e: SecurityException) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } catch (e2: Exception) {
            }
        } catch (e: Exception) {
        }
    }

    fun cancel(context: Context, pi: PendingIntent) {
        try {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
        } catch (e: Exception) {
        }
    }

    /** نزدیک‌ترین زمان بعدی این آلارم (میلی‌ثانیه)؛ -1 اگر پیدا نشد. */
    fun nextTriggerMillis(a: AlarmItem, now: Long = System.currentTimeMillis()): Long {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        for (offset in 0..7) {
            val d = today.plusDays(offset.toLong())
            val idx = CalendarEngine.weekDayIndex(d.toEpochDay())
            if (a.daysMask != 0 && !a.repeatsOn(idx)) continue
            val t = d.atTime(a.hour, a.minute).atZone(zone).toInstant().toEpochMilli()
            if (t > now) return t
        }
        return -1L
    }

    fun scheduleAlarm(context: Context, a: AlarmItem) {
        val at = nextTriggerMillis(a)
        if (at < 0) return
        setClock(context, pending(context, CODE_ALARM_BASE + a.id, ACTION_ALARM, a.id), at)
    }

    fun cancelAlarm(context: Context, id: Int) {
        cancel(context, pending(context, CODE_ALARM_BASE + id, ACTION_ALARM, id))
    }

    fun scheduleSnooze(context: Context, title: String, text: String, minutes: Int) {
        val at = System.currentTimeMillis() + minutes * 60_000L
        val time = java.time.LocalTime.now().plusMinutes(minutes.toLong())
        val label = String.format(java.util.Locale.ENGLISH, "%02d:%02d", time.hour, time.minute)
        setClock(context, pending(context, CODE_SNOOZE, ACTION_SNOOZE, 0, title, text, label), at)
    }

    /** بعد از ریبوت: همه‌ی آلارم‌های روشن و یادآوری‌های آینده دوباره زمان‌بندی می‌شوند. */
    fun rescheduleAll(context: Context) {
        for (a in AlarmStore.all(context)) if (a.enabled) scheduleAlarm(context, a)
        ReminderStore.rescheduleAll(context)
    }
}

/**
 * اجازه‌های لازم برای زنگ:
 * ۱) «آلارم‌ها و یادآوری‌ها» برای زنگ دقیق  ۲) «نمایش روی سایر برنامه‌ها» برای اینکه صفحه‌ی مشکی زنگ
 * مستقیم روی هر برنامه‌ای باز شود. هرکدام خاموش باشد، یک‌بار از کاربر خواسته می‌شود.
 */
object ExactAlarmPrompt {
    private var askedExact = false
    private var askedOverlay = false

    fun maybeAsk(activity: androidx.appcompat.app.AppCompatActivity) {
        if (AlarmScheduler.canScheduleExact(activity)) {
            // اجازه فعال است؛ آلارم‌هایی که قبلاً تقریبی گذاشته شده‌اند دقیق می‌شوند
            AlarmScheduler.rescheduleAll(activity)
        } else if (!askedExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            askedExact = true
            show(
                activity, "اجازهٔ آلارم دقیق",
                "برای اینکه آلارم و یادآوری‌ها سر ساعت دقیق زنگ بزنند، در صفحه‌ای که باز می‌شود " +
                    "اجازهٔ «آلارم‌ها و یادآوری‌ها» را برای این برنامه روشن کنید.",
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + activity.packageName))
            )
            return
        }

        if (!Settings.canDrawOverlays(activity) && !askedOverlay) {
            askedOverlay = true
            show(
                activity, "نمایش صفحهٔ زنگ روی همه‌جا",
                "برای اینکه وقت زنگ، صفحهٔ توقف آلارم مستقیم روی هر برنامه‌ای که باز است بیاید " +
                    "(بدون اینکه نوتیفیکیشن را بزنید)، در صفحهٔ بعد اجازهٔ «نمایش روی سایر برنامه‌ها» " +
                    "را برای این برنامه روشن کنید.",
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName))
            )
        }
    }

    private fun show(activity: androidx.appcompat.app.AppCompatActivity, title: String, message: String, intent: Intent) {
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("باز کردن تنظیمات") { _, _ ->
                try {
                    activity.startActivity(intent)
                } catch (e: Exception) {
                }
            }
            .setNegativeButton("بعداً", null)
            .show()
    }
}
