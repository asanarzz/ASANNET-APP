package com.kafinet.asannet

import android.view.LayoutInflater
import android.widget.EditText
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** پنجره‌ی ساخت / ویرایش / حذف یادآوری؛ هم در تقویم و هم در صفحه‌ی «یادآوری‌ها» استفاده می‌شود. */
object ReminderDialog {

    /**
     * existing = null یعنی یادآوری جدید در روز defaultEpoch؛ وگرنه ویرایش همان یادآوری.
     * onDone بعد از ثبت / ویرایش / حذف صدا زده می‌شود تا صفحه تازه شود.
     */
    fun show(activity: AppCompatActivity, existing: Reminder?, defaultEpoch: Long, onDone: () -> Unit) {
        val v = LayoutInflater.from(activity).inflate(R.layout.dialog_calendar_reminder, null)
        val picker = v.findViewById<TimePicker>(R.id.tp_rem_time)
        val edt = v.findViewById<EditText>(R.id.edt_rem_text)
        val txtDate = v.findViewById<TextView>(R.id.txt_rem_date)
        picker.setIs24HourView(true)

        var epoch = existing?.epochDay ?: defaultEpoch
        if (existing != null) {
            picker.hour = existing.hour
            picker.minute = existing.minute
            edt.setText(existing.text)
        }

        fun updateDate() {
            val weekDay = CalendarEngine.weekDayNames[CalendarEngine.weekDayIndex(epoch)]
            val sh = CalendarEngine.fromEpochDay(CalType.SHAMSI, epoch, 0)
            txtDate.text = PersianDateUtils.toPersianDigits(weekDay + "  " + CalendarEngine.formatDate(sh))
        }
        updateDate()
        v.findViewById<TextView>(R.id.btn_rem_prev_day).setOnClickListener { epoch--; updateDate() }
        v.findViewById<TextView>(R.id.btn_rem_next_day).setOnClickListener { epoch++; updateDate() }

        val builder = AlertDialog.Builder(activity)
            .setTitle(if (existing == null) activity.getString(R.string.cal_add_reminder_title) else "ویرایش یادآوری")
            .setView(v)
            .setPositiveButton(if (existing == null) "ثبت" else "ذخیره") { _, _ ->
                picker.clearFocus()   // اگر ساعت را با کیبورد نوشته‌اند، مقدارش ثبت شود
                val hour = picker.hour
                val minute = picker.minute
                val text = edt.text.toString().trim().ifEmpty { "یادآوری" }
                val draft = Reminder(existing?.id ?: 0, epoch, hour, minute, text)
                if (existing == null) {
                    if (draft.triggerMillis() <= System.currentTimeMillis()) {
                        Toast.makeText(activity, "این زمان گذشته است؛ زمان آینده انتخاب کنید", Toast.LENGTH_LONG).show()
                        return@setPositiveButton
                    }
                    ReminderStore.add(activity, epoch, hour, minute, text)
                    Toast.makeText(activity, "یادآوری ثبت شد", Toast.LENGTH_SHORT).show()
                } else {
                    ReminderStore.update(activity, existing.id, epoch, hour, minute, text)
                    Toast.makeText(activity, "یادآوری ویرایش شد", Toast.LENGTH_SHORT).show()
                }
                onDone()
            }
            .setNegativeButton("انصراف", null)

        if (existing != null) {
            builder.setNeutralButton("حذف") { _, _ ->
                AlertDialog.Builder(activity)
                    .setTitle("حذف یادآوری")
                    .setMessage(existing.timeLabel() + "  " + existing.text)
                    .setPositiveButton("حذف") { _, _ ->
                        ReminderStore.remove(activity, existing.id)
                        onDone()
                    }
                    .setNegativeButton("انصراف", null)
                    .show()
            }
        }
        builder.show()
    }
}
