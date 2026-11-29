package com.kafinet.asannet

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kafinet.asannet.databinding.ActivityDateConverterBinding
import kotlin.math.ceil

/**
 * صفحه‌ی تبدیل تاریخ: کاربر با سه چرخ (روز / ماه / سال) تاریخ را در یکی از تقویم‌های
 * شمسی، میلادی یا قمری انتخاب می‌کند و معادلش در دو تقویم دیگر نمایش داده می‌شود.
 */
class DateConverterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDateConverterBinding

    private var type = CalType.SHAMSI
    private var hijriOffset = 0
    private var currentEpoch = 0L
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDateConverterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        CalendarEngine.prepare(this)
        hijriOffset = CalendarEngine.hijriOffset(this)
        currentEpoch = intent.getLongExtra(EXTRA_EPOCH, CalendarEngine.todayEpochDay())

        binding.btnConvBack.setOnClickListener { finish() }

        for (p in listOf(binding.pickerConvDay, binding.pickerConvMonth, binding.pickerConvYear)) {
            p.wrapSelectorWheel = false
            // جلوگیری از باز شدن کیبورد با لمس عدد وسط چرخ
            p.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        binding.pickerConvYear.setOnValueChangedListener { _, _, _ -> onYearOrMonthChanged() }
        binding.pickerConvMonth.setOnValueChangedListener { _, _, _ -> onYearOrMonthChanged() }
        binding.pickerConvDay.setOnValueChangedListener { _, _, _ -> commitSelection() }

        binding.toggleConvType.check(R.id.btn_conv_shamsi)
        binding.toggleConvType.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val newType = when (checkedId) {
                R.id.btn_conv_gregorian -> CalType.GREGORIAN
                R.id.btn_conv_hijri -> CalType.HIJRI
                else -> CalType.SHAMSI
            }
            if (newType != type) {
                type = newType
                bindPickers()
                updateResult()
            }
        }

        bindPickers()
        updateResult()
    }

    // ───────────────────────── چرخ‌ها ─────────────────────────

    /** چرخ‌ها را برای نوع تقویم فعلی می‌سازد و روی تاریخ currentEpoch می‌گذارد. */
    private fun bindPickers() {
        updating = true
        val d = CalendarEngine.fromEpochDay(type, currentEpoch, hijriOffset)
        val minY = CalendarEngine.minYear(type)
        val maxY = CalendarEngine.maxYear(type)
        val year = d.year.coerceIn(minY, maxY)

        val py = binding.pickerConvYear
        py.displayedValues = null
        py.minValue = minY
        py.maxValue = maxY
        py.displayedValues = Array(maxY - minY + 1) { PersianDateUtils.toPersianDigits((minY + it).toString()) }
        py.value = year

        val pm = binding.pickerConvMonth
        pm.displayedValues = null
        pm.minValue = 1
        pm.maxValue = 12
        pm.displayedValues = CalendarEngine.monthNames(type)
        pm.value = d.month

        rebuildDayPicker(year, d.month, d.day)
        updating = false
    }

    /** چرخ روز را به تعداد روزهای همان ماه می‌سازد؛ کنار هر عدد، نام روز هفته هم نوشته می‌شود. */
    private fun rebuildDayPicker(year: Int, month: Int, wantedDay: Int) {
        val len = CalendarEngine.monthLength(type, year, month, hijriOffset)
        val start = CalendarEngine.toEpochDay(type, year, month, 1, hijriOffset)
        val labels = Array(len) { i ->
            PersianDateUtils.toPersianDigits(
                (i + 1).toString() + " / " + CalendarEngine.weekDayNames[CalendarEngine.weekDayIndex(start + i)]
            )
        }
        val pd = binding.pickerConvDay
        pd.displayedValues = null
        pd.minValue = 1
        pd.maxValue = len
        pd.displayedValues = labels
        pd.value = wantedDay.coerceIn(1, len)
    }

    private fun onYearOrMonthChanged() {
        if (updating) return
        updating = true
        rebuildDayPicker(binding.pickerConvYear.value, binding.pickerConvMonth.value, binding.pickerConvDay.value)
        updating = false
        commitSelection()
    }

    private fun commitSelection() {
        if (updating) return
        currentEpoch = CalendarEngine.toEpochDay(
            type,
            binding.pickerConvYear.value,
            binding.pickerConvMonth.value,
            binding.pickerConvDay.value,
            hijriOffset
        )
        updateResult()
    }

    // ───────────────────────── نتیجه ─────────────────────────

    private fun updateResult() {
        val info = CalendarEngine.dayInfo(currentEpoch, hijriOffset)
        val danger = ContextCompat.getColor(this, R.color.danger)
        val primary = ContextCompat.getColor(this, R.color.primary)

        binding.viewConvMoon.phase = CalendarEngine.moonPhase(currentEpoch)
        binding.txtConvWeekday.text = CalendarEngine.weekDayNames[info.weekDay]
        binding.txtConvWeekday.setTextColor(if (info.isHoliday) danger else primary)
        binding.txtConvHoliday.visibility = if (info.isHoliday) View.VISIBLE else View.GONE

        // دو تقویمِ غیر از تقویم ورودی (ترتیب: شمسی، میلادی، قمری)
        val others = CalType.values().filter { it != type }
        bindColumn(info.dateOf(others[0]), others[0], binding.txtConvADay, binding.txtConvAMonth, binding.txtConvAFull)
        bindColumn(info.dateOf(others[1]), others[1], binding.txtConvBDay, binding.txtConvBMonth, binding.txtConvBFull)

        if (info.events.isEmpty()) {
            binding.txtConvEvents.visibility = View.GONE
        } else {
            binding.txtConvEvents.visibility = View.VISIBLE
            binding.txtConvEvents.text = info.events.joinToString("\n") { "• " + it.title }
        }

        val p = CalendarEngine.shamsiProgress(currentEpoch)
        binding.ringWeek.progress = p.weekFraction
        binding.ringMonth.progress = p.monthFraction
        binding.ringSeason.progress = p.seasonFraction
        binding.ringYear.progress = p.yearFraction

        val remaining = p.daysInYear - p.dayOfYear
        val weeksElapsed = ceil(p.dayOfYear / 7.0).toInt()
        val weeksRemaining = ceil(remaining / 7.0).toInt()
        binding.txtConvFromStart.text = PersianDateUtils.toPersianDigits(
            "${p.dayOfYear} روز (~$weeksElapsed هفته یا ${p.monthNumber} ماه) از آغاز سال"
        )
        binding.txtConvToEnd.text = PersianDateUtils.toPersianDigits(
            "$remaining روز (~$weeksRemaining هفته یا ${12 - p.monthNumber} ماه) تا پایان سال"
        )
    }

    private fun bindColumn(
        d: CalDate, t: CalType,
        dayView: TextView, monthView: TextView, fullView: TextView
    ) {
        dayView.text = PersianDateUtils.toPersianDigits(d.day.toString())
        monthView.text = CalendarEngine.monthName(t, d.month)
        fullView.text = PersianDateUtils.toPersianDigits(CalendarEngine.formatDate(d))
    }

    companion object {
        const val EXTRA_EPOCH = "epoch_day"
    }
}
