package com.kafinet.asannet

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kafinet.asannet.databinding.ActivityCalendarBinding
import com.kafinet.asannet.databinding.ItemCalendarDayBinding
import com.kafinet.asannet.databinding.ItemCalendarEventBinding
import kotlin.math.abs

/**
 * صفحه‌ی تقویم: نمایش ماه (شمسی / میلادی / قمری)، تعطیلی‌ها با رنگ قرمز،
 * جزئیات روز انتخاب‌شده و فهرست مناسبت‌های ماه.
 * از هدر صفحه‌ی اصلی (با لمس تاریخ) باز می‌شود.
 */
class CalendarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCalendarBinding
    private lateinit var adapter: CalendarDayAdapter

    private var type = CalType.SHAMSI
    private var curYear = 0
    private var curMonth = 0
    private var selectedEpoch = 0L
    private var hijriOffset = 0

    /** اطلاعات روزهای ماه‌ی در حال نمایش */
    private var monthDays: List<DayInfo> = emptyList()

    /** یادآوری‌های شخصی کاربر، دسته‌بندی‌شده بر اساس روز */
    private var remindersByDay: Map<Long, List<Reminder>> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCalendarBinding.inflate(layoutInflater)
        setContentView(binding.root)

        CalendarEngine.prepare(this)
        hijriOffset = CalendarEngine.hijriOffset(this)
        type = CalendarEngine.lastType(this)
        selectedEpoch = intent.getLongExtra(EXTRA_EPOCH, CalendarEngine.todayEpochDay())

        adapter = CalendarDayAdapter { cell -> onDayClicked(cell) }
        binding.rvCalDays.layoutManager = GridLayoutManager(this, 7)
        binding.rvCalDays.adapter = adapter
        setupSwipe()

        binding.btnCalBack.setOnClickListener { finish() }
        binding.btnCalToday.setOnClickListener { goToToday() }
        binding.btnCalConvert.setOnClickListener {
            startActivity(
                Intent(this, DateConverterActivity::class.java)
                    .putExtra(DateConverterActivity.EXTRA_EPOCH, selectedEpoch)
            )
        }
        binding.btnCalPrev.setOnClickListener { shiftMonth(-1) }
        binding.btnCalNext.setOnClickListener { shiftMonth(1) }
        binding.btnCalHijriAdjust.setOnClickListener { showHijriOffsetDialog() }
        binding.btnCalAddReminder.setOnClickListener { showAddReminderDialog() }

        binding.toggleCalType.check(buttonIdFor(type))
        binding.toggleCalType.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) onTypeChanged(typeForButton(checkedId))
        }

        showMonthContaining(selectedEpoch)
    }

    // ───────────────────────── ناوبری ─────────────────────────

    private fun buttonIdFor(t: CalType): Int = when (t) {
        CalType.SHAMSI -> R.id.btn_type_shamsi
        CalType.GREGORIAN -> R.id.btn_type_gregorian
        CalType.HIJRI -> R.id.btn_type_hijri
    }

    private fun typeForButton(id: Int): CalType = when (id) {
        R.id.btn_type_gregorian -> CalType.GREGORIAN
        R.id.btn_type_hijri -> CalType.HIJRI
        else -> CalType.SHAMSI
    }

    private fun onTypeChanged(newType: CalType) {
        if (newType == type) return
        type = newType
        CalendarEngine.setLastType(this, type)
        showMonthContaining(selectedEpoch)
    }

    private fun showMonthContaining(epoch: Long) {
        val d = CalendarEngine.fromEpochDay(type, epoch, hijriOffset)
        curYear = d.year
        curMonth = d.month
        render()
    }

    private fun goToToday() {
        selectedEpoch = CalendarEngine.todayEpochDay()
        showMonthContaining(selectedEpoch)
        binding.calScroll.smoothScrollTo(0, 0)
    }

    private fun shiftMonth(delta: Int) {
        var y = curYear
        var m = curMonth + delta
        if (m > 12) {
            m = 1; y++
        } else if (m < 1) {
            m = 12; y--
        }
        if (y < CalendarEngine.minYear(type) || y > CalendarEngine.maxYear(type)) return
        curYear = y
        curMonth = m

        // اگر امروز داخل این ماه است همان را انتخاب کن، وگرنه روز اول ماه را
        val today = CalendarEngine.todayEpochDay()
        val start = CalendarEngine.toEpochDay(type, curYear, curMonth, 1, hijriOffset)
        val len = CalendarEngine.monthLength(type, curYear, curMonth, hijriOffset)
        selectedEpoch = if (today >= start && today < start + len) today else start
        render()
    }

    /** کشیدن انگشت روی تقویم: در چیدمان راست‌به‌چپ، کشیدن به راست = ماه بعد */
    private fun setupSwipe() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (abs(velocityX) > 800f && abs(velocityX) > abs(velocityY) * 1.5f) {
                    shiftMonth(if (velocityX > 0) 1 else -1)
                    return true
                }
                return false
            }
        })
        binding.rvCalDays.setOnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }
    }

    // ───────────────────────── نمایش ─────────────────────────

    private fun render() {
        val today = CalendarEngine.todayEpochDay()
        val len = CalendarEngine.monthLength(type, curYear, curMonth, hijriOffset)
        val start = CalendarEngine.toEpochDay(type, curYear, curMonth, 1, hijriOffset)
        val lead = CalendarEngine.weekDayIndex(start)

        remindersByDay = ReminderStore.all(this).groupBy { it.epochDay }

        val days = ArrayList<DayInfo>(len)
        val cells = ArrayList<DayCell?>()
        repeat(lead) { cells.add(null) }
        for (i in 0 until len) {
            val info = CalendarEngine.dayInfo(start + i, hijriOffset)
            days.add(info)
            cells.add(DayCell(info, mainLabel(info), subLabel(info), remindersByDay.containsKey(info.epochDay)))
        }
        while (cells.size % 7 != 0) cells.add(null)
        monthDays = days

        // اگر روز انتخاب‌شده داخل این ماه نیست، روز اول را انتخاب کن
        if (selectedEpoch < start || selectedEpoch >= start + len) selectedEpoch = start

        binding.txtCalMonthTitle.text = PersianDateUtils.toPersianDigits(
            CalendarEngine.monthName(type, curMonth) + " " + curYear
        )
        adapter.submit(cells, selectedEpoch, today)
        binding.boxCalHijriAdjust.visibility = if (type == CalType.HIJRI) View.VISIBLE else View.GONE

        bindSelectedDetails()
        bindMonthEvents()
    }

    private fun mainLabel(info: DayInfo): String =
        PersianDateUtils.toPersianDigits(info.dateOf(type).day.toString())

    /** عدد کوچک زیر هر روز: تاریخ همان روز در تقویم دیگر */
    private fun subLabel(info: DayInfo): String {
        val other = if (type == CalType.SHAMSI) info.gregorian else info.shamsi
        return PersianDateUtils.toPersianDigits(other.day.toString())
    }

    private fun onDayClicked(cell: DayCell) {
        selectedEpoch = cell.info.epochDay
        adapter.setSelected(selectedEpoch)
        bindSelectedDetails()
    }

    private fun bindSelectedDetails() {
        val info = monthDays.firstOrNull { it.epochDay == selectedEpoch }
            ?: CalendarEngine.dayInfo(selectedEpoch, hijriOffset)
        val danger = ContextCompat.getColor(this, R.color.danger)
        val primary = ContextCompat.getColor(this, R.color.primary)

        binding.txtSelWeekday.text = CalendarEngine.weekDayNames[info.weekDay]
        binding.txtSelWeekday.setTextColor(if (info.isHoliday) danger else primary)
        binding.txtSelHoliday.visibility = if (info.isHoliday) View.VISIBLE else View.GONE

        bindDateColumn(
            info.shamsi, CalType.SHAMSI, info.isHoliday,
            binding.txtSelShDay, binding.txtSelShMonth, binding.txtSelShFull
        )
        bindDateColumn(
            info.gregorian, CalType.GREGORIAN, false,
            binding.txtSelGrDay, binding.txtSelGrMonth, binding.txtSelGrFull
        )
        bindDateColumn(
            info.hijri, CalType.HIJRI, false,
            binding.txtSelHjDay, binding.txtSelHjMonth, binding.txtSelHjFull
        )

        val box = binding.boxDayEvents
        box.removeAllViews()
        if (info.events.isEmpty()) {
            box.addView(mutedText(getString(R.string.cal_no_events_day)))
        } else {
            for (ev in info.events) {
                addEventRow(box, null, ev.title, null, ev.isHoliday, null)
            }
        }
        bindDayReminders(info.epochDay)
    }

    private fun bindDayReminders(epochDay: Long) {
        val box = binding.boxDayReminders
        box.removeAllViews()
        val list = remindersByDay[epochDay].orEmpty().sortedBy { it.hour * 60 + it.minute }
        val now = System.currentTimeMillis()
        for (r in list) {
            val row = ItemCalendarEventBinding.inflate(LayoutInflater.from(this), box, false)
            row.txtEvDay.text = r.timeLabel()
            row.txtEvDay.textSize = 14f
            row.txtEvDay.layoutParams.width = (56f * resources.displayMetrics.density).toInt()
            row.txtEvDay.setTextColor(ContextCompat.getColor(this, R.color.accent))
            row.txtEvTitle.text = r.text
            val past = r.triggerMillis() < now
            row.txtEvTitle.setTextColor(
                ContextCompat.getColor(this, if (past) R.color.text_muted else R.color.text_main)
            )
            row.txtEvSub.visibility = View.GONE
            row.root.setOnClickListener { confirmDeleteReminder(r) }
            box.addView(row.root)
        }
    }

    private fun confirmDeleteReminder(r: Reminder) {
        AlertDialog.Builder(this)
            .setTitle("حذف یادآوری")
            .setMessage(r.timeLabel() + "  " + r.text)
            .setPositiveButton("حذف") { _, _ ->
                ReminderStore.remove(this, r.id)
                render()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showAddReminderDialog() {
        val info = monthDays.firstOrNull { it.epochDay == selectedEpoch }
            ?: CalendarEngine.dayInfo(selectedEpoch, hijriOffset)
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_calendar_reminder, null)
        val picker = v.findViewById<TimePicker>(R.id.tp_rem_time)
        val edt = v.findViewById<EditText>(R.id.edt_rem_text)
        picker.setIs24HourView(true)
        v.findViewById<TextView>(R.id.txt_rem_date).text = PersianDateUtils.toPersianDigits(
            CalendarEngine.weekDayNames[info.weekDay] + "  " +
                CalendarEngine.formatDate(info.dateOf(type))
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.cal_add_reminder_title)
            .setView(v)
            .setPositiveButton("ثبت") { _, _ ->
                val text = edt.text.toString().trim().ifEmpty { "یادآوری" }
                val draft = Reminder(0, selectedEpoch, picker.hour, picker.minute, text)
                if (draft.triggerMillis() <= System.currentTimeMillis()) {
                    Toast.makeText(this, "این زمان گذشته است؛ زمان آینده انتخاب کنید", Toast.LENGTH_LONG).show()
                } else {
                    ReminderStore.add(this, selectedEpoch, picker.hour, picker.minute, text)
                    Toast.makeText(this, "یادآوری ثبت شد", Toast.LENGTH_SHORT).show()
                    render()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun bindDateColumn(
        d: CalDate, t: CalType, holiday: Boolean,
        dayView: TextView, monthView: TextView, fullView: TextView
    ) {
        dayView.text = PersianDateUtils.toPersianDigits(d.day.toString())
        dayView.setTextColor(
            ContextCompat.getColor(this, if (holiday) R.color.danger else R.color.text_main)
        )
        monthView.text = CalendarEngine.monthName(t, d.month)
        fullView.text = PersianDateUtils.toPersianDigits(CalendarEngine.formatDate(d))
    }

    private fun bindMonthEvents() {
        val box = binding.boxMonthEvents
        box.removeAllViews()
        var any = false
        for (info in monthDays) {
            val reminders = remindersByDay[info.epochDay].orEmpty().sortedBy { it.hour * 60 + it.minute }
            if (info.events.isEmpty() && reminders.isEmpty()) continue
            any = true
            val other = if (type == CalType.SHAMSI) info.gregorian else info.shamsi
            val otherType = if (type == CalType.SHAMSI) CalType.GREGORIAN else CalType.SHAMSI
            val subtitle = CalendarEngine.weekDayNames[info.weekDay] + " - " +
                PersianDateUtils.toPersianDigits(other.day.toString()) + " " +
                CalendarEngine.monthName(otherType, other.month)
            val dayText = PersianDateUtils.toPersianDigits(info.dateOf(type).day.toString())
            val select: () -> Unit = {
                selectedEpoch = info.epochDay
                adapter.setSelected(selectedEpoch)
                bindSelectedDetails()
                binding.calScroll.smoothScrollTo(0, 0)
            }
            var index = 0
            for (ev in info.events) {
                addEventRow(box, if (index == 0) dayText else "", ev.title, subtitle, ev.isHoliday, select)
                index++
            }
            for (r in reminders) {
                addEventRow(
                    box, if (index == 0) dayText else "",
                    "⏰ " + r.timeLabel() + "  " + r.text, subtitle, false, select
                )
                index++
            }
        }
        if (!any) box.addView(mutedText(getString(R.string.cal_no_events_month)))
    }

    private fun addEventRow(
        container: ViewGroup,
        dayText: String?,
        title: String,
        subtitle: String?,
        holiday: Boolean,
        onClick: (() -> Unit)?
    ) {
        val row = ItemCalendarEventBinding.inflate(LayoutInflater.from(this), container, false)
        if (dayText == null) {
            row.txtEvDay.visibility = View.GONE
        } else {
            row.txtEvDay.text = dayText
            row.txtEvDay.setTextColor(
                ContextCompat.getColor(this, if (holiday) R.color.danger else R.color.primary)
            )
        }
        row.txtEvTitle.text = title
        row.txtEvTitle.setTextColor(
            ContextCompat.getColor(this, if (holiday) R.color.danger else R.color.text_main)
        )
        if (subtitle.isNullOrEmpty()) row.txtEvSub.visibility = View.GONE else row.txtEvSub.text = subtitle
        row.txtEvHoliday.visibility = if (holiday) View.VISIBLE else View.GONE
        if (onClick != null) {
            row.root.setOnClickListener { onClick() }
        } else {
            row.root.isClickable = false
            row.root.background = null
        }
        container.addView(row.root)
    }

    private fun mutedText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(this@CalendarActivity, R.color.text_muted))
        textSize = 14f
        setPadding(0, 10, 0, 10)
    }

    // ───────────────────────── تنظیم تاریخ قمری ─────────────────────────

    private fun showHijriOffsetDialog() {
        val labels = arrayOf(
            "۲ روز عقب‌تر",
            "۱ روز عقب‌تر",
            "پیش‌فرض (بدون تغییر)",
            "۱ روز جلوتر",
            "۲ روز جلوتر"
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.cal_hijri_adjust)
            .setSingleChoiceItems(labels, hijriOffset - CalendarEngine.MIN_HIJRI_OFFSET) { dialog, which ->
                hijriOffset = which + CalendarEngine.MIN_HIJRI_OFFSET
                CalendarEngine.setHijriOffset(this, hijriOffset)
                dialog.dismiss()
                showMonthContaining(selectedEpoch)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    companion object {
        const val EXTRA_EPOCH = "epoch_day"
    }
}

/** یک خانه‌ی تقویم */
class DayCell(val info: DayInfo, val label: String, val sub: String, val hasReminder: Boolean = false)

class CalendarDayAdapter(
    private val onClick: (DayCell) -> Unit
) : RecyclerView.Adapter<CalendarDayAdapter.VH>() {

    private var cells: List<DayCell?> = emptyList()
    private var selected = -1L
    private var today = -1L

    fun submit(newCells: List<DayCell?>, selectedEpoch: Long, todayEpoch: Long) {
        cells = newCells
        selected = selectedEpoch
        today = todayEpoch
        notifyDataSetChanged()
    }

    fun setSelected(epoch: Long) {
        selected = epoch
        notifyDataSetChanged()
    }

    class VH(val b: ItemCalendarDayBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemCalendarDayBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = cells.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val cell = cells[position]
        val b = holder.b
        val ctx = b.root.context
        val density = ctx.resources.displayMetrics.density

        if (cell == null) {
            b.cellBox.visibility = View.INVISIBLE
            b.cellBox.setOnClickListener(null)
            return
        }
        b.cellBox.visibility = View.VISIBLE

        val danger = ContextCompat.getColor(ctx, R.color.danger)
        val primary = ContextCompat.getColor(ctx, R.color.primary)
        val isSelected = cell.info.epochDay == selected
        val isToday = cell.info.epochDay == today
        val holiday = cell.info.isHoliday

        b.txtDay.text = cell.label
        b.txtSub.text = cell.sub

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
        }
        when {
            isSelected -> {
                bg.setColor(if (holiday) danger else primary)
                b.cellBox.background = bg
                b.txtDay.setTextColor(Color.WHITE)
                b.txtSub.setTextColor(Color.parseColor("#CCFFFFFF"))
            }
            isToday -> {
                bg.setColor(Color.TRANSPARENT)
                bg.setStroke((2f * density).toInt(), if (holiday) danger else primary)
                b.cellBox.background = bg
                b.txtDay.setTextColor(if (holiday) danger else ContextCompat.getColor(ctx, R.color.text_main))
                b.txtSub.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
            }
            else -> {
                b.cellBox.background = null
                b.txtDay.setTextColor(if (holiday) danger else ContextCompat.getColor(ctx, R.color.text_main))
                b.txtSub.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
            }
        }

        if (cell.info.events.isNotEmpty() || cell.hasReminder) {
            val reminderOnly = cell.hasReminder && cell.info.events.isEmpty()
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    if (isSelected) Color.WHITE
                    else if (reminderOnly) ContextCompat.getColor(ctx, R.color.accent)
                    else if (holiday) danger else primary
                )
            }
            b.dotEvent.background = dot
            b.dotEvent.visibility = View.VISIBLE
        } else {
            b.dotEvent.visibility = View.INVISIBLE
        }

        b.cellBox.setOnClickListener { onClick(cell) }
    }
}
