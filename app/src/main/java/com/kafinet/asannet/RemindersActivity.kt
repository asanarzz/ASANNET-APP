package com.kafinet.asannet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kafinet.asannet.databinding.ActivityRemindersBinding
import com.kafinet.asannet.databinding.ItemReminderBinding

/** همه‌ی یادآوری‌های ذخیره‌شده یک‌جا: مشاهده، ویرایش (لمس)، حذف و افزودن. */
class RemindersActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRemindersBinding
    private lateinit var adapter: ReminderAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRemindersBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ReminderAdapter { r ->
            ReminderDialog.show(this, r, r.epochDay) { refresh() }
        }
        binding.rvReminders.layoutManager = LinearLayoutManager(this)
        binding.rvReminders.adapter = adapter

        binding.btnRemindersBack.setOnClickListener { finish() }
        binding.btnReminderAdd.setOnClickListener {
            ReminderDialog.show(this, null, CalendarEngine.todayEpochDay()) { refresh() }
        }
    }

    override fun onResume() {
        super.onResume()
        ExactAlarmPrompt.maybeAsk(this)
        refresh()
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        val all = ReminderStore.all(this)
        // اول یادآوری‌های پیش‌رو (نزدیک‌ترین اول)، بعد گذشته‌ها (تازه‌ترین اول)
        val upcoming = all.filter { it.triggerMillis() >= now }.sortedBy { it.triggerMillis() }
        val past = all.filter { it.triggerMillis() < now }.sortedByDescending { it.triggerMillis() }
        adapter.submit(upcoming + past, now)
        binding.txtRemindersEmpty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
    }
}

class ReminderAdapter(
    private val onClick: (Reminder) -> Unit
) : RecyclerView.Adapter<ReminderAdapter.VH>() {

    private var items: List<Reminder> = emptyList()
    private var now = 0L

    fun submit(list: List<Reminder>, nowMillis: Long) {
        items = list
        now = nowMillis
        notifyDataSetChanged()
    }

    class VH(val b: ItemReminderBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemReminderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = items[position]
        val b = holder.b
        val sh = CalendarEngine.fromEpochDay(CalType.SHAMSI, r.epochDay, 0)
        val past = r.triggerMillis() < now
        b.txtRemiTime.text = r.timeLabel()
        b.txtRemiText.text = r.text
        b.txtRemiDate.text = PersianDateUtils.toPersianDigits(
            CalendarEngine.weekDayNames[CalendarEngine.weekDayIndex(r.epochDay)] + "  " +
                CalendarEngine.formatDate(sh) + (if (past) "  ·  گذشته" else "")
        )
        b.root.alpha = if (past) 0.55f else 1f
        b.root.setOnClickListener { onClick(r) }
    }
}
