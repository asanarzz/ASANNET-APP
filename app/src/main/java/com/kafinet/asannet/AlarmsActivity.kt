package com.kafinet.asannet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TimePicker
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import com.kafinet.asannet.databinding.ActivityAlarmsBinding
import com.kafinet.asannet.databinding.ItemAlarmBinding

/** صفحه‌ی آلارم: لیست آلارم‌ها، ساخت / ویرایش / حذف و روشن‌وخاموش کردن. */
class AlarmsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmsBinding
    private lateinit var adapter: AlarmAdapter

    private val dayButtonIds = intArrayOf(
        R.id.btn_day_0, R.id.btn_day_1, R.id.btn_day_2, R.id.btn_day_3,
        R.id.btn_day_4, R.id.btn_day_5, R.id.btn_day_6
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAlarmsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = AlarmAdapter(
            onToggle = { alarm, enabled ->
                AlarmStore.setEnabled(this, alarm.id, enabled)
                if (enabled) {
                    val saved = AlarmStore.get(this, alarm.id)
                    if (saved != null) toastNext(saved)
                }
                refresh()
            },
            onClick = { alarm -> showEditDialog(alarm) }
        )
        binding.rvAlarms.layoutManager = LinearLayoutManager(this)
        binding.rvAlarms.adapter = adapter

        binding.btnAlarmsBack.setOnClickListener { finish() }
        binding.btnAlarmAdd.setOnClickListener { showEditDialog(null) }
    }

    override fun onResume() {
        super.onResume()
        ExactAlarmPrompt.maybeAsk(this)
        refresh()
    }

    private fun refresh() {
        val list = AlarmStore.all(this)
        adapter.submit(list)
        binding.txtAlarmsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun toastNext(a: AlarmItem) {
        val text = AlarmAdapter.untilText(AlarmScheduler.nextTriggerMillis(a))
        if (text.isNotEmpty()) Toast.makeText(this, "آلارم تنظیم شد؛ $text", Toast.LENGTH_SHORT).show()
    }

    private fun showEditDialog(existing: AlarmItem?) {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_alarm_edit, null)
        val tp = v.findViewById<TimePicker>(R.id.tp_alarm_time)
        val edt = v.findViewById<EditText>(R.id.edt_alarm_label)
        val group = v.findViewById<MaterialButtonToggleGroup>(R.id.group_alarm_days)
        tp.setIs24HourView(true)

        if (existing != null) {
            tp.hour = existing.hour
            tp.minute = existing.minute
            edt.setText(existing.label)
            for (i in 0..6) if (existing.repeatsOn(i)) group.check(dayButtonIds[i])
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "آلارم جدید" else "ویرایش آلارم")
            .setView(v)
            .setPositiveButton("ذخیره") { _, _ ->
                tp.clearFocus()   // اگر ساعت را با کیبورد نوشته‌اند، مقدارش ثبت شود
                var mask = 0
                val checked = group.checkedButtonIds
                for (i in 0..6) if (checked.contains(dayButtonIds[i])) mask = mask or (1 shl i)
                val item = AlarmItem(
                    existing?.id ?: 0, tp.hour, tp.minute,
                    edt.text.toString().trim(), mask, true
                )
                val saved = AlarmStore.save(this, item)
                toastNext(saved)
                refresh()
            }
            .setNegativeButton("انصراف", null)
        if (existing != null) {
            builder.setNeutralButton("حذف") { _, _ ->
                AlarmStore.delete(this, existing.id)
                refresh()
            }
        }
        builder.show()
    }
}

class AlarmAdapter(
    private val onToggle: (AlarmItem, Boolean) -> Unit,
    private val onClick: (AlarmItem) -> Unit
) : RecyclerView.Adapter<AlarmAdapter.VH>() {

    private var items: List<AlarmItem> = emptyList()

    fun submit(list: List<AlarmItem>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(val b: ItemAlarmBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val a = items[position]
        val b = holder.b
        b.txtAlarmTime.text = a.timeLabel()
        b.txtAlarmLabel.text = a.label
        b.txtAlarmLabel.visibility = if (a.label.isEmpty()) View.GONE else View.VISIBLE
        b.txtAlarmDays.text = a.daysSummary()
        val next = if (a.enabled) untilText(AlarmScheduler.nextTriggerMillis(a)) else ""
        b.txtAlarmNext.text = next
        b.txtAlarmNext.visibility = if (next.isEmpty()) View.GONE else View.VISIBLE
        b.root.alpha = if (a.enabled) 1f else 0.55f

        b.swAlarm.setOnCheckedChangeListener(null)
        b.swAlarm.isChecked = a.enabled
        b.swAlarm.setOnCheckedChangeListener { _, checked -> onToggle(a, checked) }
        b.root.setOnClickListener { onClick(a) }
    }

    companion object {
        /** مثلاً «بعد از ۲ ساعت و ۱۵ دقیقه» */
        fun untilText(triggerAt: Long): String {
            if (triggerAt < 0) return ""
            val minutes = ((triggerAt - System.currentTimeMillis()) / 60000L).coerceAtLeast(0L)
            val days = minutes / (24 * 60)
            val hours = (minutes / 60) % 24
            val mins = minutes % 60
            return when {
                days > 0 -> "بعد از $days روز و $hours ساعت"
                hours > 0 -> "بعد از $hours ساعت و $mins دقیقه"
                else -> "بعد از $mins دقیقه"
            }
        }
    }
}
