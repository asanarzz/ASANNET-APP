package com.kafinet.asannet

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** نوع تقویم */
enum class CalType { SHAMSI, GREGORIAN, HIJRI }

data class CalDate(val year: Int, val month: Int, val day: Int)

data class CalEvent(val title: String, val isHoliday: Boolean)

/** همه‌ی اطلاعات یک روز: تاریخ در سه تقویم + تعطیلی + مناسبت‌ها */
data class DayInfo(
    val epochDay: Long,
    /** 0 = شنبه ... 6 = جمعه */
    val weekDay: Int,
    val shamsi: CalDate,
    val gregorian: CalDate,
    val hijri: CalDate,
    val isHoliday: Boolean,
    val events: List<CalEvent>
) {
    fun dateOf(type: CalType): CalDate = when (type) {
        CalType.SHAMSI -> shamsi
        CalType.GREGORIAN -> gregorian
        CalType.HIJRI -> hijri
    }
}

/** درصد پیشرفت هفته/ماه/فصل/سال شمسی برای یک روز */
data class ShamsiProgress(
    val dayOfYear: Int,
    val daysInYear: Int,
    val weekFraction: Float,
    val monthFraction: Float,
    val seasonFraction: Float,
    val yearFraction: Float,
    val monthNumber: Int
)

/**
 * موتور تقویم: تبدیل بین شمسی / میلادی / قمری، تشخیص تعطیلی و مناسبت‌ها.
 *
 * - همه‌ی تبدیل‌ها از «شماره‌ی روز» (epochDay) رد می‌شوند.
 * - تبدیل شمسی از همان PersianDateUtils.gregorianToJalali موجود در پروژه استفاده می‌کند.
 * - تاریخ قمری با تقویم ام‌القری جاوا (HijrahDate) حساب می‌شود و یک «تنظیم روز» (‎-2 تا +2‎) دارد
 *   چون تاریخ قمری رسمی ایران ممکن است یک روز با آن فرق کند.
 * - مناسبت‌ها از فایل assets/calendar_events.json خوانده می‌شوند.
 */
object CalendarEngine {

    private const val PREFS = "kafinet_calendar"
    private const val KEY_HIJRI_OFFSET = "hijri_offset"
    private const val KEY_LAST_TYPE = "last_type"

    const val MIN_HIJRI_OFFSET = -2
    const val MAX_HIJRI_OFFSET = 2

    val shamsiMonths: Array<String> = PersianDateUtils.monthNames

    val gregorianMonths = arrayOf(
        "ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
        "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر"
    )

    val hijriMonths = arrayOf(
        "محرم", "صفر", "ربیع‌الاول", "ربیع‌الثانی", "جمادی‌الاول", "جمادی‌الثانی",
        "رجب", "شعبان", "رمضان", "شوال", "ذیقعده", "ذیحجه"
    )

    /** ترتیب هفته‌ی ایرانی: شنبه اول، جمعه آخر */
    val weekDayNames = arrayOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")
    val weekDayShort = arrayOf("ش", "ی", "د", "س", "چ", "پ", "ج")

    /** بازه‌ی سال‌های مجاز برای هر تقویم (برای جلوگیری از خروج از محدوده‌ی تقویم قمری) */
    fun minYear(type: CalType): Int = when (type) {
        CalType.SHAMSI -> 1280
        CalType.GREGORIAN -> 1900
        CalType.HIJRI -> 1320
    }

    fun maxYear(type: CalType): Int = when (type) {
        CalType.SHAMSI -> 1478
        CalType.GREGORIAN -> 2099
        CalType.HIJRI -> 1518
    }

    fun monthNames(type: CalType): Array<String> = when (type) {
        CalType.SHAMSI -> shamsiMonths
        CalType.GREGORIAN -> gregorianMonths
        CalType.HIJRI -> hijriMonths
    }

    // ───────────────────────── تنظیمات ذخیره‌شده ─────────────────────────

    fun hijriOffset(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_HIJRI_OFFSET, 0)
            .coerceIn(MIN_HIJRI_OFFSET, MAX_HIJRI_OFFSET)

    fun setHijriOffset(context: Context, offset: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_HIJRI_OFFSET, offset.coerceIn(MIN_HIJRI_OFFSET, MAX_HIJRI_OFFSET)).apply()
    }

    fun lastType(context: Context): CalType {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_TYPE, CalType.SHAMSI.name)
        return try { CalType.valueOf(name ?: CalType.SHAMSI.name) } catch (e: Exception) { CalType.SHAMSI }
    }

    fun setLastType(context: Context, type: CalType) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_TYPE, type.name).apply()
    }

    // ───────────────────────── تبدیل تاریخ ─────────────────────────

    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

    /** 0 = شنبه ... 6 = جمعه */
    fun weekDayIndex(epochDay: Long): Int {
        val v = LocalDate.ofEpochDay(epochDay).dayOfWeek.value // دوشنبه=1 ... یکشنبه=7
        return (v + 1) % 7
    }

    fun fromEpochDay(type: CalType, epochDay: Long, hijriOffset: Int): CalDate {
        val g = LocalDate.ofEpochDay(epochDay)
        return when (type) {
            CalType.GREGORIAN -> CalDate(g.year, g.monthValue, g.dayOfMonth)
            CalType.SHAMSI -> {
                val j = PersianDateUtils.gregorianToJalali(g.year, g.monthValue, g.dayOfMonth)
                CalDate(j[0], j[1], j[2])
            }
            CalType.HIJRI -> {
                val h = HijrahDate.from(LocalDate.ofEpochDay(epochDay + hijriOffset))
                CalDate(
                    h.get(ChronoField.YEAR),
                    h.get(ChronoField.MONTH_OF_YEAR),
                    h.get(ChronoField.DAY_OF_MONTH)
                )
            }
        }
    }

    fun toEpochDay(type: CalType, year: Int, month: Int, day: Int, hijriOffset: Int): Long = when (type) {
        CalType.GREGORIAN -> LocalDate.of(year, month, day).toEpochDay()
        CalType.SHAMSI -> shamsiToEpochDay(year, month, day)
        CalType.HIJRI -> HijrahDate.of(year, month, day).toEpochDay() - hijriOffset
    }

    /** تبدیل شمسی به شماره‌ی روز: یک حدس نزدیک می‌زند و با الگوریتم موجود (میلادی→شمسی) دقیقش می‌کند. */
    private fun shamsiToEpochDay(jy: Int, jm: Int, jd: Int): Long {
        val daysBeforeMonth = if (jm <= 6) (jm - 1) * 31 else 186 + (jm - 7) * 30
        var e = LocalDate.of(jy + 621, 3, 21).toEpochDay() + daysBeforeMonth + (jd - 1)
        val target = jy * 10000 + jm * 100 + jd
        var guard = 0
        while (guard < 12) {
            val j = fromEpochDay(CalType.SHAMSI, e, 0)
            val key = j.year * 10000 + j.month * 100 + j.day
            if (key == target) return e
            e += if (key < target) 1 else -1
            guard++
        }
        return e
    }

    /** تعداد روزهای یک ماه (برای همه‌ی تقویم‌ها، از فاصله‌ی دو ماه پشت‌سرهم حساب می‌شود). */
    fun monthLength(type: CalType, year: Int, month: Int, hijriOffset: Int): Int {
        val start = toEpochDay(type, year, month, 1, hijriOffset)
        val next = if (month == 12) {
            toEpochDay(type, year + 1, 1, 1, hijriOffset)
        } else {
            toEpochDay(type, year, month + 1, 1, hijriOffset)
        }
        return (next - start).toInt()
    }

    // ───────────────────────── مناسبت‌ها ─────────────────────────

    private class RawEvent(
        val month: Int,
        val day: Int,
        val title: String,
        val holiday: Boolean,
        val alt29: Boolean
    )

    @Volatile private var loaded = false
    private var shamsiEvents: Map<Int, List<RawEvent>> = emptyMap()
    private var gregorianEvents: Map<Int, List<RawEvent>> = emptyMap()
    private var hijriEvents: Map<Int, List<RawEvent>> = emptyMap()

    /** فایل مناسبت‌ها را یک‌بار می‌خواند. هر جا از dayInfo استفاده می‌کنید قبلش یک‌بار صدا بزنید. */
    fun prepare(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            try {
                val text = context.applicationContext.assets.open("calendar_events.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(text)
                shamsiEvents = parseEvents(root.optJSONArray("shamsi"))
                gregorianEvents = parseEvents(root.optJSONArray("gregorian"))
                hijriEvents = parseEvents(root.optJSONArray("hijri"))
            } catch (e: Exception) {
                // اگر فایل خراب بود، فقط جمعه‌ها تعطیل نشان داده می‌شوند و برنامه کرش نمی‌کند
            }
            loaded = true
        }
    }

    private fun parseEvents(arr: JSONArray?): Map<Int, List<RawEvent>> {
        if (arr == null) return emptyMap()
        val map = HashMap<Int, MutableList<RawEvent>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ev = RawEvent(
                month = o.optInt("m"),
                day = o.optInt("d"),
                title = o.optString("t"),
                holiday = o.optBoolean("h", false),
                alt29 = o.optBoolean("alt29", false)
            )
            if (ev.month !in 1..12 || ev.day !in 1..31 || ev.title.isEmpty()) continue
            map.getOrPut(ev.month * 100 + ev.day) { mutableListOf() }.add(ev)
        }
        return map
    }

    fun dayInfo(epochDay: Long, hijriOffset: Int): DayInfo {
        val weekDay = weekDayIndex(epochDay)
        val sh = fromEpochDay(CalType.SHAMSI, epochDay, hijriOffset)
        val gr = fromEpochDay(CalType.GREGORIAN, epochDay, hijriOffset)
        val hj = fromEpochDay(CalType.HIJRI, epochDay, hijriOffset)

        val events = ArrayList<CalEvent>()
        shamsiEvents[sh.month * 100 + sh.day]?.forEach { events.add(CalEvent(it.title, it.holiday)) }
        hijriEvents[hj.month * 100 + hj.day]?.forEach { events.add(CalEvent(it.title, it.holiday)) }
        // مناسبت‌های «آخر ماه قمری» (مثلاً ۳۰ صفر) اگر ماه ۲۹ روزه بود، روز ۲۹ نشان داده می‌شوند
        if (hj.day == 29 && monthLength(CalType.HIJRI, hj.year, hj.month, hijriOffset) == 29) {
            hijriEvents[hj.month * 100 + 30]?.filter { it.alt29 }
                ?.forEach { events.add(CalEvent(it.title, it.holiday)) }
        }
        gregorianEvents[gr.month * 100 + gr.day]?.forEach { events.add(CalEvent(it.title, it.holiday)) }

        // تعطیل‌ها اول لیست بیایند
        events.sortByDescending { it.isHoliday }

        val isHoliday = weekDay == 6 || events.any { it.isHoliday }
        return DayInfo(epochDay, weekDay, sh, gr, hj, isHoliday, events)
    }

    fun todayInfo(context: Context): DayInfo {
        prepare(context)
        return dayInfo(todayEpochDay(), hijriOffset(context))
    }

    // ───────────────────────── نمایش ─────────────────────────

    fun formatDate(d: CalDate): String = PersianDateUtils.formatDate(d.year, d.month, d.day)

    fun monthName(type: CalType, month: Int): String = monthNames(type)[(month - 1).coerceIn(0, 11)]

    // ───────────────────────── پیشرفت سال شمسی (برای حلقه‌ها) ─────────────────────────

    fun shamsiProgress(epochDay: Long): ShamsiProgress {
        val sh = fromEpochDay(CalType.SHAMSI, epochDay, 0)
        val yearStart = toEpochDay(CalType.SHAMSI, sh.year, 1, 1, 0)
        val nextYearStart = toEpochDay(CalType.SHAMSI, sh.year + 1, 1, 1, 0)
        val daysInYear = (nextYearStart - yearStart).toInt()
        val dayOfYear = (epochDay - yearStart).toInt() + 1

        val monthLen = monthLength(CalType.SHAMSI, sh.year, sh.month, 0)

        val seasonFirstMonth = ((sh.month - 1) / 3) * 3 + 1
        val seasonStart = toEpochDay(CalType.SHAMSI, sh.year, seasonFirstMonth, 1, 0)
        val seasonEnd = if (seasonFirstMonth + 3 > 12) {
            nextYearStart
        } else {
            toEpochDay(CalType.SHAMSI, sh.year, seasonFirstMonth + 3, 1, 0)
        }
        val seasonLen = (seasonEnd - seasonStart).toInt()
        val dayOfSeason = (epochDay - seasonStart).toInt() + 1

        return ShamsiProgress(
            dayOfYear = dayOfYear,
            daysInYear = daysInYear,
            weekFraction = (weekDayIndex(epochDay) + 1) / 7f,
            monthFraction = sh.day / monthLen.toFloat(),
            seasonFraction = dayOfSeason / seasonLen.toFloat(),
            yearFraction = dayOfYear / daysInYear.toFloat(),
            monthNumber = sh.month
        )
    }

    /** مرحله‌ی ماه: عددی بین 0 تا 1 (0 = ماه نو، 0.5 = ماه کامل) */
    fun moonPhase(epochDay: Long): Double {
        // ماه نو مبنا: 2000-01-06 حدود ساعت 18:14 UTC  (روز 10962 + 0.76)
        val synodic = 29.530588853
        val days = (epochDay + 0.5) - (10962 + 0.76)
        val p = (days / synodic) % 1.0
        return if (p < 0) p + 1.0 else p
    }
}
