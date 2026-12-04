package com.kafinet.asannet

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * پنجره‌ی «اتصال با کانفیگ V2Ray»: لیست کانفیگ‌ها، دریافت لیست رایگان، و «اتصال خودکار» که
 * یکی‌یکی امتحان می‌کند تا کانفیگی پیدا شود که اینستاگرام و بقیه‌ی سایت‌های فیلترشده را باز کند.
 */
class XraySheet(
    private val activity: AppCompatActivity,
    private val onChanged: () -> Unit
) {
    private val cText = Color.parseColor("#1F2937")
    private val cMuted = Color.parseColor("#6B7280")
    private val cBorder = Color.parseColor("#E5E7EB")
    private val cPrimary = Color.parseColor("#4F46E5")
    private val cGreen = Color.parseColor("#16A34A")
    private val cRed = Color.parseColor("#DC2626")

    private lateinit var dialog: BottomSheetDialog
    private lateinit var statusText: TextView
    private lateinit var progressText: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var autoBtn: TextView
    private lateinit var testBtn: TextView
    private lateinit var summaryText: TextView
    private lateinit var scroll: ScrollView

    private var links: List<XrayLink> = emptyList()
    private var autoJob: Job? = null
    private var testJob: Job? = null
    private var busy = false

    companion object {
        private const val MAX_ROWS = 80
        private const val AUTO_TRIES = 40
        private const val TEST_MAX = 1200     // در هر بار «تست همه» حداکثر چند کانفیگ
        private const val TEST_ENOUGH = 6   // با پیدا شدن این تعداد سالم تازه، تست متوقف می‌شود
    }

    fun show() {
        dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(18), dp(16), dp(12))
        }
        root.addView(text("اتصال با کانفیگ V2Ray (رایگان)", 17f, cText, bold = true))
        statusText = text("", 13f, cMuted).apply { setPadding(0, dp(6), 0, 0) }
        root.addView(statusText)
        root.addView(text(
            "روش بقیه‌ی فیلترشکن‌ها. لیست رایگان را بگیر و «تست همه» را بزن؛ کانفیگ‌هایی که اینستاگرام را واقعاً باز می‌کنند با نشان سبز می‌آیند بالای لیست. بعد فقط روی یکی از سبزها بزن. «اتصال خودکار» هم خودش یکی را پیدا و وصل می‌کند.",
            12f, cMuted
        ).apply { setPadding(0, dp(6), 0, dp(6)); setLineSpacing(0f, 1.2f) })
        summaryText = text("", 12f, cGreen, bold = true).apply { setPadding(0, 0, 0, dp(8)) }
        root.addView(summaryText)

        val row1 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        autoBtn = pill("اتصال خودکار", true, cPrimary) { toggleAuto() }
        row1.addView(autoBtn, pillLp())
        row1.addView(pill("دریافت لیست آماده", false, cPrimary) { importDefaults() }, pillLp())
        root.addView(row1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val row2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        testBtn = pill("تست همه", false, cGreen) { toggleTest() }
        row2.addView(testBtn, pillLp())
        row2.addView(pill("افزودن دستی", false, cPrimary) { addDialog() }, pillLp())
        row2.addView(pill("قطع اتصال", false, cRed) {
            autoJob?.cancel()
            testJob?.cancel()
            XrayManager.disconnect(activity)
            toast("قطع شد.")
            refresh(); onChanged()
        }, pillLp())
        root.addView(row2, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        progressText = text("", 12f, cPrimary, bold = true).apply { setPadding(0, 0, 0, dp(6)) }
        root.addView(progressText)

        listBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(activity).apply { addView(listBox) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(360)))

        root.addView(text("حذف همه‌ی کانفیگ‌ها", 12f, cRed, bold = true).apply {
            setPadding(0, dp(10), 0, dp(6))
            setOnClickListener { confirmClear() }
        })

        dialog.setContentView(root)
        dialog.setOnDismissListener { autoJob?.cancel(); testJob?.cancel() }
        refresh()
        dialog.show()
        // خودکار: لیست تازه‌ی سالم‌ها را از سرور می‌گیریم (بدون اینکه کاربر چیزی بزند)
        activity.lifecycleScope.launch {
            XrayRepository.fetchRanked(activity)
            if (dialog.isShowing) refresh()
        }
    }

    // ------------------------------------------------------------------ نمایش

    private fun refresh() {
        links = XrayLinks.loadAll(activity).mapNotNull { XrayLinks.describe(it) }
        val active = XrayManager.activeLink(activity)
        val connected = ProxyManager.active?.let { XrayManager.isXrayEntry(it) } == true
        statusText.text = when {
            connected -> "وصل به: ${ProxyManager.active?.name?.removePrefix(XrayManager.NAME_PREFIX)}"
            else -> "وصل نیست"
        }
        statusText.setTextColor(if (connected) cGreen else cMuted)

        listBox.removeAllViews()
        summaryText.text = ""
        if (links.isEmpty()) {
            listBox.addView(text(
                "هنوز کانفیگی نیست.\n«دریافت لیست آماده» را بزن، یا لینک‌هایی که با vless:// ، vmess:// ، trojan:// یا ss:// شروع می‌شوند را با «افزودن دستی» بچسبان.",
                13f, cMuted
            ).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(24), dp(8), dp(24)) })
            return
        }

        val hs = links.associate { it.raw to XrayManager.health(activity, it.raw) }
        val goodN = hs.values.count { it?.ok == true }
        val testedN = hs.values.count { it != null }
        summaryText.text = if (testedN == 0) "" else "● سالم: $goodN   •   تست‌شده: $testedN از ${links.size}"

        // اول وصل‌شده، بعد سالم‌ها (سریع‌ترها اول)، بعد تست‌نشده‌ها، آخر خراب‌ها
        fun rank(l: XrayLink): Long {
            val h = hs[l.raw]
            return when {
                connected && active == l.raw -> -1L
                h?.ok == true -> h!!.ms
                h == null -> 1_000_000L
                else -> 2_000_000L
            }
        }
        val sorted = links.sortedBy { rank(it) }
        sorted.take(MAX_ROWS).forEach { l ->
            val isActive = connected && active == l.raw
            val h = hs[l.raw]
            val good = h?.ok == true
            val bad = h?.ok == false || XrayManager.isBad(l.raw)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                alpha = if (bad && !good) 0.5f else 1f
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (isActive || good) Color.parseColor("#ECFDF5") else Color.WHITE)
                    setStroke(dp(1), if (isActive || good) cGreen else cBorder)
                }
            }
            if (good) {
                // نقطه‌ی سبز: این کانفیگ اینستاگرام را باز کرد
                row.addView(View(activity).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cGreen) }
                }, LinearLayout.LayoutParams(dp(12), dp(12)).apply { marginEnd = dp(10) })
            }
            val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(l.name, 13f, cText, bold = true).apply { maxLines = 1 })
            col.addView(text(
                if (l.protocol == "fragment") "بدون سرور  •  مستقیم با شکستن بسته" else "${l.protocol.uppercase()}  •  ${l.host}:${l.port}",
                11f, cMuted
            ).apply { maxLines = 1 })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text(
                when {
                    isActive -> "✓ وصل است"
                    good -> "سالم • ${h!!.ms}ms"
                    bad -> "کار نکرد"
                    else -> ""
                }, 12f,
                if (isActive || good) cGreen else cRed, bold = true
            ))
            row.setOnClickListener { connectOne(l) }
            row.setOnLongClickListener { confirmRemove(l); true }
            listBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        if (sorted.size > MAX_ROWS) {
            listBox.addView(text("و ${sorted.size - MAX_ROWS} کانفیگ دیگر (اتصال خودکار از همه‌ی آن‌ها استفاده می‌کند)", 12f, cMuted)
                .apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8)) })
        }
    }

    // ------------------------------------------------------------------ کارها

    private fun connectOne(l: XrayLink) {
        if (busy) return
        busy = true
        progressText.text = "در حال اتصال و تست «${l.name}»…"
        activity.lifecycleScope.launch {
            val ms = XrayManager.connect(activity, l.raw)
            busy = false
            progressText.text = ""
            if (ms != null) {
                val we = XrayManager.lastWebError
                if (we == null) {
                    toast("وصل شد ✓  همه‌ی برنامه حالا از این کانفیگ رد می‌شود.")
                } else {
                    AlertDialog.Builder(activity)
                        .setTitle("وصل شد، اما…")
                        .setMessage("اینستاگرام داخل مرورگر برنامه باز نشد.\n\nخطا: $we\n\nاین کانفیگ را رد کن و یک کانفیگ سبز دیگر امتحان کن (یا «اتصال خودکار» را بزن).")
                        .setPositiveButton("باشه", null)
                        .show()
                }
            } else {
                toast("وصل نشد: ${XrayManager.lastError ?: "نامشخص"}")
            }
            if (dialog.isShowing) refresh()
            onChanged()
        }
    }

    private fun toggleTest() {
        // (تست همه حداکثر حدود یک دقیقه طول می‌کشد؛ اگر کانفیگ تست‌نشده مانده بود، دوباره بزن)
        if (testJob?.isActive == true) {
            testJob?.cancel()
            return
        }
        if (busy) return
        val raws = XrayLinks.loadAll(activity)
        if (raws.isEmpty()) {
            toast("اول «دریافت لیست آماده» را بزن.")
            return
        }
        busy = true
        testBtn.text = "توقف"
        testJob = activity.lifecycleScope.launch {
            var good = 0
            var cancelled = false
            try {
                good = XrayManager.testAll(activity, raws, TEST_MAX, TEST_ENOUGH) { i, n, name, g, found ->
                    if (dialog.isShowing) {
                        progressText.text = "در حال تست $i از $n  •  سالم تا الان: $g  •  $name"
                        if (found) {
                            val y = scroll.scrollY
                            refresh()
                            scroll.post { scroll.scrollTo(0, y) }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled = true
            } finally {
                busy = false
                if (dialog.isShowing) {
                    testBtn.text = "تست همه"
                    progressText.text = ""
                }
            }
            if (!cancelled) {
                XrayManager.lastReport?.let { rep ->
                    if (dialog.isShowing) AlertDialog.Builder(activity)
                        .setTitle("گزارش تست")
                        .setMessage(rep)
                        .setPositiveButton("باشه", null)
                        .show()
                }
                toast(if (good > 0) "$good کانفیگ سالم پیدا شد (نشان سبز). روی یکی از سبزها بزن."
                      else (XrayManager.lastError ?: "کانفیگ سالمی پیدا نشد. چند دقیقه بعد دوباره امتحان کن یا لیست جدید بگیر."))
            }
            if (dialog.isShowing) refresh()
            onChanged()
        }
    }

    private fun toggleAuto() {
        if (autoJob?.isActive == true) {
            autoJob?.cancel()
            return
        }
        if (busy) return
        busy = true
        autoBtn.text = "توقف"
        autoJob = activity.lifecycleScope.launch {
            var found: String? = null
            try {
                // اول لیست تازه و رتبه‌بندی‌شده را از سرور بگیر (اگر نشد، همان لیست قبلی)
                if (dialog.isShowing) progressText.text = "در حال دریافت لیست تازه…"
                XrayManager.importDefaults(activity)
                val raws = XrayLinks.loadAll(activity)
                if (raws.isEmpty()) {
                    toast("کانفیگی پیدا نشد؛ اینترنت را چک کن.")
                    return@launch
                }
                found = XrayManager.autoConnect(activity, raws, AUTO_TRIES) { i, n, name ->
                    if (dialog.isShowing) progressText.text = "در حال امتحان $i از $n  •  $name"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // کاربر متوقف کرد
            } finally {
                busy = false
                if (dialog.isShowing) {
                    autoBtn.text = "اتصال خودکار"
                    progressText.text = ""
                }
            }
            if (found != null) {
                toast("وصل شد ✓  همه‌ی برنامه حالا از این کانفیگ رد می‌شود.")
            } else if (autoJob?.isCancelled != true) {
                toast("هیچ‌کدام از $AUTO_TRIES کانفیگ امتحان‌شده کار نکرد. چند دقیقه بعد دوباره امتحان کن یا لیست جدید بگیر.")
            }
            if (dialog.isShowing) refresh()
            onChanged()
        }
    }

    private fun importDefaults() {
        if (busy) return
        busy = true
        progressText.text = "در حال دریافت لیست…"
        activity.lifecycleScope.launch {
            val (found, added) = XrayManager.importDefaults(activity)
            busy = false
            progressText.text = ""
            toast(if (found == 0) "لیستی دریافت نشد؛ اینترنت را چک کن و دوباره امتحان کن."
                  else "$found کانفیگ پیدا شد، $added تای آن تازه بود.")
            if (dialog.isShowing) refresh()
        }
    }

    private fun addDialog() {
        val input = EditText(activity).apply {
            hint = "لینک‌های vless:// vmess:// trojan:// ss:// (هر کدام در یک خط)\nیا آدرس https یک فایل لیست"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            gravity = Gravity.TOP or Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textSize = 12f
        }
        val box = LinearLayout(activity).apply { setPadding(dp(18), dp(8), dp(18), 0); addView(input, -1, -2) }
        AlertDialog.Builder(activity)
            .setTitle("افزودن کانفیگ")
            .setView(box)
            .setPositiveButton("افزودن") { _, _ ->
                val s = input.text.toString()
                if (s.isBlank() || busy) return@setPositiveButton
                busy = true
                progressText.text = "در حال خواندن…"
                activity.lifecycleScope.launch {
                    val (found, added) = XrayManager.importFrom(activity, s)
                    busy = false
                    progressText.text = ""
                    toast(if (found == 0) "کانفیگ قابل‌استفاده‌ای پیدا نشد." else "$found کانفیگ پیدا شد، $added تای آن تازه بود.")
                    if (dialog.isShowing) refresh()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun confirmRemove(l: XrayLink) {
        AlertDialog.Builder(activity)
            .setMessage("«${l.name}» از لیست حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                XrayLinks.remove(activity, l.raw)
                refresh()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(activity)
            .setMessage("همه‌ی کانفیگ‌ها پاک شوند؟")
            .setPositiveButton("پاک کن") { _, _ ->
                autoJob?.cancel()
                testJob?.cancel()
                if (ProxyManager.active?.let { XrayManager.isXrayEntry(it) } == true) XrayManager.disconnect(activity)
                XrayLinks.clear(activity)
                refresh(); onChanged()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // ------------------------------------------------------------------ ابزارهای ظاهر

    private fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()

    private fun text(s: String, sp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(activity).apply {
            text = s
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun pillLp() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
        marginEnd = dp(6)
    }

    private fun pill(label: String, filled: Boolean, color: Int, onClick: () -> Unit): TextView =
        TextView(activity).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (filled) Color.WHITE else color)
            setPadding(dp(6), dp(10), dp(6), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                if (filled) setColor(color) else { setColor(Color.WHITE); setStroke(dp(1), color) }
            }
            setOnClickListener { onClick() }
        }
}
