package com.kafinet.asannet

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/** یک یادآوری شخصی. روز بر اساس شماره‌ی روز (epochDay) ذخیره می‌شود تا به نوع تقویم وابسته نباشد. */
data class Reminder(
    val id: Int,
    val epochDay: Long,
    val hour: Int,
    val minute: Int,
    val text: String
) {
    fun triggerMillis(): Long =
        LocalDate.ofEpochDay(epochDay).atTime(hour, minute)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun timeLabel(): String = String.format(java.util.Locale.ENGLISH, "%02d:%02d", hour, minute)
}

/** ذخیره‌ی یادآوری‌ها روی گوشی (SharedPreferences) و زمان‌بندی آلارم آن‌ها. */
object ReminderStore {
    private const val PREFS = "kafinet_reminders"
    private const val KEY_LIST = "list"
    private const val KEY_NEXT_ID = "next_id"

    fun all(context: Context): List<Reminder> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Reminder>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Reminder(
                        o.getInt("id"), o.getLong("day"),
                        o.getInt("h"), o.getInt("m"), o.optString("t")
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(context: Context, list: List<Reminder>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(
                JSONObject()
                    .put("id", r.id).put("day", r.epochDay)
                    .put("h", r.hour).put("m", r.minute).put("t", r.text)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LIST, arr.toString()).commit()
    }

    fun forDay(context: Context, epochDay: Long): List<Reminder> =
        all(context).filter { it.epochDay == epochDay }.sortedBy { it.hour * 60 + it.minute }

    fun add(context: Context, epochDay: Long, hour: Int, minute: Int, text: String): Reminder {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getInt(KEY_NEXT_ID, 1)
        prefs.edit().putInt(KEY_NEXT_ID, id + 1).commit()
        val r = Reminder(id, epochDay, hour, minute, text)
        save(context, all(context) + r)
        ReminderScheduler.schedule(context, r)
        return r
    }

    /** ویرایش یک یادآوری (روز، ساعت و متن)؛ آلارمش دوباره زمان‌بندی می‌شود. */
    fun update(context: Context, id: Int, epochDay: Long, hour: Int, minute: Int, text: String) {
        ReminderScheduler.cancel(context, id)
        val r = Reminder(id, epochDay, hour, minute, text)
        save(context, all(context).filter { it.id != id } + r)
        ReminderScheduler.schedule(context, r)
    }

    fun remove(context: Context, id: Int) {
        ReminderScheduler.cancel(context, id)
        save(context, all(context).filter { it.id != id })
    }

    /** بعد از ریبوت گوشی یا به‌روزرسانی برنامه، آلارم یادآوری‌های آینده را دوباره می‌سازد. */
    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        for (r in all(context)) {
            if (r.triggerMillis() > now) ReminderScheduler.schedule(context, r)
        }
    }
}

/** زمان‌بندی یادآوری‌ها: مثل آلارم، سر ساعت زنگ می‌خورد (AlarmService). */
object ReminderScheduler {
    fun schedule(context: Context, r: Reminder) {
        val at = r.triggerMillis()
        if (at <= System.currentTimeMillis()) return
        AlarmScheduler.setClock(
            context,
            AlarmScheduler.pending(context, r.id, AlarmScheduler.ACTION_REMINDER, r.id),
            at
        )
    }

    fun cancel(context: Context, id: Int) {
        AlarmScheduler.cancel(
            context,
            AlarmScheduler.pending(context, id, AlarmScheduler.ACTION_REMINDER, id)
        )
    }
}
