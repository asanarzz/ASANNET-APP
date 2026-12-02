package com.kafinet.asannet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ===================================================================
 *  «استودیو»: بوم + لایه‌ها (عکس، متن، ایموجی) با لمس، فونت‌های فارسی و انگلیسی،
 *  برگرداندن/جلو بردن، و خروجی با کیفیت کامل. ویرایشگر قبلی (برش، چرخش، نور) دست‌نخورده است.
 * =================================================================== */
class PhotoStudioActivity : PhotoToolActivity() {

    private lateinit var studio: StudioView
    private lateinit var canvasChips: PhotoChips
    private lateinit var formatChips: PhotoChips
    private lateinit var panel: PhotoResultPanel
    private lateinit var layerPanel: LinearLayout
    private lateinit var textPanel: LinearLayout
    private lateinit var layerListBox: LinearLayout
    private lateinit var opacityBar: SeekBar
    private lateinit var lockButton: TextView
    private lateinit var hideButton: TextView
    private lateinit var textInput: EditText
    private lateinit var sizeBar: SeekBar
    private lateinit var widthBar: SeekBar
    private lateinit var outlineBar: SeekBar
    private lateinit var alignChips: PhotoChips
    private lateinit var shadowChips: PhotoChips
    private lateinit var fontSideChips: PhotoChips
    private lateinit var fontSearch: EditText
    private lateinit var fontList: LinearLayout
    private lateinit var fontNote: TextView
    private lateinit var shapePanel: LinearLayout
    private lateinit var shapeWidthBar: SeekBar
    private lateinit var shapeHeightBar: SeekBar
    private lateinit var shapeStrokeBar: SeekBar
    private lateinit var drawModeChips: PhotoChips
    private lateinit var gradientChips: PhotoChips
    private var drawCount = 0
    private var shapeCount = 0

    private val doc = StudioDoc()
    private val history = ArrayList<StudioSnapshot>()
    private var histIndex = -1
    private var updatingUi = false
    private var commitRunnable: Runnable? = null
    private var quality = 92
    private var working = false
    private var photoCount = 0
    private var textCount = 0

    private val fontIndex = HashMap<String, List<StudioFonts.Entry>>()
    private val fontIndexLoading = HashSet<String>()
    private val fontIndexFailed = HashSet<String>()
    private var fontLimit = 30
    private var downloadingAll = false

    private val canvasPresets = listOf(
        intArrayOf(0, 0),
        intArrayOf(1080, 1080),
        intArrayOf(1080, 1920),
        intArrayOf(1080, 1350),
        intArrayOf(1200, 628),
        intArrayOf(1200, 1600)
    )
    private val formats = listOf(PhotoImageUtils.Fmt.JPEG, PhotoImageUtils.Fmt.PNG, PhotoImageUtils.Fmt.WEBP)

    private val palette = intArrayOf(
        Color.WHITE, Color.BLACK, 0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(),
        0xFF22C55E.toInt(), 0xFF14B8A6.toInt(), 0xFF3B82F6.toInt(), 0xFF4F46E5.toInt(),
        0xFFA855F7.toInt(), 0xFFEC4899.toInt(), 0xFF6B7280.toInt(), 0xFFD4AF37.toInt(),
        0xFF7C2D12.toInt(), 0xFF0F172A.toInt()
    )

    private val emojis = listOf(
        "😀", "😂", "😍", "😎", "🥰", "😭", "😡", "🤔", "👍", "👏", "🙏", "💪",
        "❤️", "💔", "🔥", "⭐", "✨", "🎉", "🎁", "🎂", "🌹", "🌸", "🌙", "☀️",
        "🌈", "⚡", "💎", "👑", "🏆", "✅", "❌", "⚠️", "📌", "📍", "📞", "💬",
        "🛒", "💰", "🏷️", "🎯", "📢", "🔔", "🕌", "🇮🇷", "🚗", "✈️", "🍕", "☕"
    )

    private val pickPhotos = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris != null && uris.isNotEmpty()) addPhotos(uris)
    }

    override fun toolTitle(): String = "استودیو: متن، ایموجی و لایه"

    override fun handleBack() {
        if (doc.layers.isEmpty()) {
            finish()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("خروج از استودیو؟")
            .setMessage("کارهایی که ذخیره نکرده‌اید از بین می‌رود.")
            .setPositiveButton("خروج") { _, _ -> finish() }
            .setNegativeButton("ماندن", null)
            .show()
    }

    /* ---------------------------------------------------------------
     *  ساختن صفحه
     * --------------------------------------------------------------- */
    override fun buildContent(container: LinearLayout) {
        studio = StudioView(this)
        studio.doc = doc
        studio.onSelect = { onSelectionChanged() }
        studio.onCommit = { commit() }
        studio.strokeTarget = { mode -> strokeTargetFor(mode) }
        pinned.addView(studio, LinearLayout.LayoutParams(PhotoUi.MATCH, pinnedHeight(0.40f, 220, 460)))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val undoBtn = PhotoUi.button(this, "برگرداندن", false) { undo() }
        val redoBtn = PhotoUi.button(this, "جلو بردن", false) { redo() }
        val delBtn = PhotoUi.button(this, "حذف لایه", false) { deleteSelected() }
        val buttons = listOf(undoBtn, redoBtn, delBtn)
        for (i in buttons.indices) {
            val b = buttons[i]
            b.setPadding(dp(4), dp(9), dp(4), dp(9))
            val lp = LinearLayout.LayoutParams(0, PhotoUi.WRAP, 1f)
            if (i < buttons.size - 1) lp.marginEnd = dp(6)
            bar.addView(b, lp)
        }
        val barLp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        barLp.topMargin = dp(8)
        pinned.addView(bar, barLp)
        pinned.visibility = View.VISIBLE

        buildCanvasCard(container)
        buildTextCard(container)
        buildEmojiCard(container)
        buildShapeCard(container)
        buildDrawCard(container)
        buildLayerCard(container)
        buildLayerListCard(container)
        buildExportCard(container)

        commit()
        refreshPanels()
        refreshFontList()
    }

    private fun buildCanvasCard(container: LinearLayout) {
        val card = newCard(container, "۱) بوم و عکس")
        card.addView(
            PhotoUi.button(this, "افزودن عکس (چند عکس هم می‌شود)", true) { pickPhotos.launch("image/*") },
            LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        )
        addLabel(card, "اندازه‌ی بوم", 12)
        canvasChips = addChips(
            card,
            listOf("اندازه‌ی اولین عکس", "مربع ۱۰۸۰", "استوری ۱۰۸۰×۱۹۲۰", "پست ۱۰۸۰×۱۳۵۰", "بنر ۱۲۰۰×۶۲۸", "پوستر ۱۲۰۰×۱۶۰۰"),
            0
        ) { index -> applyCanvasPreset(index) }
        addLabel(card, "رنگ پس‌زمینه‌ی بوم", 12)
        addColorRow(card, intArrayOf(Color.TRANSPARENT) + palette) { c ->
            doc.bg = c
            studio.invalidate()
            commit()
        }
        addNote(card, "با یک انگشت لایه را بکشید و با دو انگشت بزرگ یا کوچک و بچرخانید. روی هر چیز بزنید تا انتخاب شود.", 10)
    }

    private fun buildTextCard(container: LinearLayout) {
        val card = newCard(container, "۲) متن")
        card.addView(
            PhotoUi.button(this, "افزودن متن", true) { addText("متن شما") },
            LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        )

        textPanel = LinearLayout(this)
        textPanel.orientation = LinearLayout.VERTICAL
        card.addView(textPanel, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(textPanel, "نوشته (فارسی یا انگلیسی)", 12)
        textInput = PhotoUi.input(this, "متن را اینجا بنویسید", false)
        textInput.isSingleLine = false
        textInput.maxLines = 6
        textInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        textInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val value = s?.toString() ?: ""
                editText { it.text = value }
            }
        })
        textPanel.addView(textInput, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(textPanel, "استایل‌های آماده", 12)
        val presetFlow = PhotoFlowLayout(this)
        val presetNames = listOf("ساده", "نئون", "طلایی", "نقره‌ای", "سفید با دورخط", "تبلیغاتی")
        for (i in presetNames.indices) {
            presetFlow.addView(PhotoUi.button(this, presetNames[i], false) { applyPreset(i) })
        }
        textPanel.addView(presetFlow, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(textPanel, "رنگ متن", 12)
        addColorRow(textPanel, palette) { c -> editText { it.color = c } }

        addLabel(textPanel, "حالت رنگ", 8)
        gradientChips = addChips(textPanel, listOf("رنگ ساده", "گرادیان"), 0) { i -> editText { it.useGradient = (i == 1) } }
        addNote(textPanel, "رنگ دوم گرادیان (پایینِ متن)", 4)
        addColorRow(textPanel, palette) { c -> editText { it.gradEnd = c } }

        addLabel(textPanel, "اندازه‌ی متن", 12)
        sizeBar = PhotoUi.seekBar(this, 10, 600, 90) { v -> editText { it.sizePx = v.toFloat() } }
        textPanel.addView(sizeBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(textPanel, "عرض کادر متن (برای شکستن خط‌ها)", 8)
        widthBar = PhotoUi.seekBar(this, 10, 100, 80) { v -> editText { it.boxWidth = doc.w * v / 100f } }
        textPanel.addView(widthBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(textPanel, "تراز", 8)
        alignChips = addChips(textPanel, listOf("وسط", "راست‌چین", "چپ‌چین"), 0) { i -> editText { it.alignMode = i } }

        addLabel(textPanel, "دورخط", 8)
        outlineBar = PhotoUi.seekBar(this, 0, 30, 0) { v -> editText { it.outlineWidth = v.toFloat() } }
        textPanel.addView(outlineBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addNote(textPanel, "رنگ دورخط", 4)
        addColorRow(textPanel, palette) { c -> editText { it.outlineColor = c } }

        addLabel(textPanel, "سایه", 8)
        shadowChips = addChips(textPanel, listOf("بدون سایه", "سایه", "درخشش (نئون)"), 0) { i ->
            editText {
                it.shadow = (i == 1)
                it.glow = (i == 2)
            }
        }
        addNote(textPanel, "رنگ درخشش (برای حالت درخشش)", 4)
        addColorRow(textPanel, palette) { c -> editText { it.glowColor = c } }

        addLabel(textPanel, "فونت", 14)
        fontSideChips = addChips(textPanel, listOf("فونت‌های فارسی", "فونت‌های انگلیسی"), 0) {
            fontLimit = 30
            refreshFontList()
        }
        fontSearch = PhotoUi.input(this, "جستجوی فونت", false)
        fontSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                fontLimit = 30
                refreshFontList()
            }
        })
        val slp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        slp.topMargin = dp(8)
        textPanel.addView(fontSearch, slp)
        fontNote = PhotoUi.text(this, "", 12.5f, PhotoUi.color(this, R.color.text_muted))
        val nlp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        nlp.topMargin = dp(6)
        textPanel.addView(fontNote, nlp)
        fontList = LinearLayout(this)
        fontList.orientation = LinearLayout.VERTICAL
        textPanel.addView(fontList, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        val allBtn = PhotoUi.button(this, "دانلود همه‌ی فونت‌های این بخش (برای دیدن پیش‌نمایش)", false) { downloadAllFonts() }
        val alp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        alp.topMargin = dp(10)
        textPanel.addView(allBtn, alp)

        textPanel.visibility = View.GONE
    }

    private fun buildEmojiCard(container: LinearLayout) {
        val card = newCard(container, "۳) ایموجی")
        val flow = PhotoFlowLayout(this)
        for (e in emojis) {
            val tv = TextView(this)
            tv.text = e
            tv.textSize = 28f
            tv.gravity = Gravity.CENTER
            tv.minWidth = dp(46)
            tv.minHeight = dp(46)
            tv.background = PhotoUi.rounded(PhotoUi.color(this, R.color.bg), dp(12).toFloat())
            tv.setOnClickListener { addEmoji(e) }
            flow.addView(tv)
        }
        card.addView(flow, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
    }

    private fun buildShapeCard(container: LinearLayout) {
        val card = newCard(container, "۴) اشکال")
        val names = listOf("مستطیل", "مستطیل گرد", "دایره", "خط", "فلش", "ستاره")
        val flow = PhotoFlowLayout(this)
        for (i in names.indices) {
            flow.addView(PhotoUi.button(this, names[i], false) { addShape(i) })
        }
        card.addView(flow, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        shapePanel = LinearLayout(this)
        shapePanel.orientation = LinearLayout.VERTICAL
        card.addView(shapePanel, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(shapePanel, "رنگ داخل شکل", 12)
        addColorRow(shapePanel, intArrayOf(Color.TRANSPARENT) + palette) { c -> editShape { it.fillColor = c } }
        addLabel(shapePanel, "رنگ حاشیه", 8)
        addColorRow(shapePanel, palette) { c -> editShape { it.strokeColor = c } }
        addLabel(shapePanel, "ضخامت حاشیه", 8)
        shapeStrokeBar = PhotoUi.seekBar(this, 0, 40, 0) { v -> editShape { it.strokeWidth = v.toFloat() } }
        shapePanel.addView(shapeStrokeBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(shapePanel, "عرض شکل", 8)
        shapeWidthBar = PhotoUi.seekBar(this, 2, 100, 40) { v -> editShape { it.w = doc.w * v / 100f } }
        shapePanel.addView(shapeWidthBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(shapePanel, "ارتفاع شکل", 8)
        shapeHeightBar = PhotoUi.seekBar(this, 1, 100, 40) { v -> editShape { it.h = doc.h * v / 100f } }
        shapePanel.addView(shapeHeightBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        shapePanel.visibility = View.GONE
    }

    private fun buildDrawCard(container: LinearLayout) {
        val card = newCard(container, "۵) نقاشی و پاک‌کن")
        drawModeChips = addChips(
            card,
            listOf("خاموش (جابه‌جایی)", "قلم", "ماژیک هایلایت", "پاک‌کن نقاشی", "پاک‌کن عکس", "بازیابی عکس"),
            0
        ) { i ->
            studio.drawMode = i
            studio.invalidate()
        }
        addLabel(card, "اندازه‌ی قلم و پاک‌کن", 10)
        card.addView(
            PhotoUi.seekBar(this, 2, 300, 24) { v -> studio.brushWidth = v.toFloat() },
            LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        )
        addLabel(card, "رنگ قلم", 8)
        addColorRow(card, palette) { c -> studio.brushColor = c }
        addNote(
            card,
            "وقتی حالتی غیر از «خاموش» انتخاب شود، با انگشت روی بوم نقاشی یا پاک می‌کنید و لایه‌ها جابه‌جا نمی‌شوند. برای «پاک‌کن عکس» و «بازیابی عکس» اول در حالت خاموش روی عکس بزنید تا انتخاب شود. پاک‌کردن عکس را خراب نمی‌کند و با «بازیابی عکس» برمی‌گردد.",
            8
        )
    }

    private fun editShape(block: (StudioShapeLayer) -> Unit) {
        if (updatingUi) return
        val l = studio.selected
        if (l is StudioShapeLayer) {
            block(l)
            studio.invalidate()
            scheduleCommit()
        }
    }

    private fun addShape(kind: Int) {
        val sh = StudioShapeLayer(kind)
        shapeCount++
        val names = listOf("مستطیل", "مستطیل گرد", "دایره", "خط", "فلش", "ستاره")
        sh.name = names[kind] + " " + shapeCount
        when (kind) {
            3 -> {
                sh.w = doc.w * 0.5f
                sh.h = doc.h * 0.03f
            }
            4 -> {
                sh.w = doc.w * 0.5f
                sh.h = doc.h * 0.15f
            }
            else -> {
                sh.w = Math.min(doc.w, doc.h) * 0.4f
                sh.h = sh.w
            }
        }
        sh.cx = doc.w / 2f
        sh.cy = doc.h / 2f
        doc.layers.add(sh)
        select(sh)
        commit()
    }

    /** لایه‌ی مقصدِ قلم یا پاک‌کن را برمی‌گرداند؛ اگر لازم باشد برای قلم لایه‌ی نقاشی جدید می‌سازد. */
    private fun strokeTargetFor(mode: Int): StudioLayer? {
        val sel = studio.selected
        if (mode == 1 || mode == 2) {
            if (sel is StudioDrawLayer) return sel
            val d = StudioDrawLayer(doc.w.toFloat(), doc.h.toFloat())
            drawCount++
            d.name = "نقاشی " + drawCount
            d.cx = doc.w / 2f
            d.cy = doc.h / 2f
            doc.layers.add(d)
            select(d)
            return d
        }
        if (mode == 3) {
            if (sel is StudioDrawLayer) return sel
            toast("ابتدا لایه‌ی نقاشی را از فهرست لایه‌ها انتخاب کنید")
            return null
        }
        if (sel is StudioPhotoLayer) return sel
        toast("ابتدا در حالت «خاموش» روی یک عکس بزنید تا انتخاب شود")
        return null
    }

    private fun applyPreset(i: Int) {
        val l = studio.selected as? StudioTextLayer ?: return
        l.useGradient = false
        l.shadow = false
        l.glow = false
        l.outlineWidth = 0f
        when (i) {
            0 -> l.color = if (isDark(doc.bg)) Color.WHITE else Color.BLACK
            1 -> {
                l.color = Color.WHITE
                l.glow = true
                l.glowColor = 0xFF22D3EE.toInt()
            }
            2 -> {
                l.color = 0xFFFDE68A.toInt()
                l.gradEnd = 0xFFB8860B.toInt()
                l.useGradient = true
                l.shadow = true
            }
            3 -> {
                l.color = Color.WHITE
                l.gradEnd = 0xFF9CA3AF.toInt()
                l.useGradient = true
                l.shadow = true
            }
            4 -> {
                l.color = Color.WHITE
                l.outlineColor = Color.BLACK
                l.outlineWidth = l.sizePx * 0.08f
            }
            else -> {
                l.color = 0xFFFACC15.toInt()
                l.outlineColor = 0xFF7C2D12.toInt()
                l.outlineWidth = l.sizePx * 0.06f
                l.shadow = true
            }
        }
        studio.invalidate()
        commit()
        refreshPanels()
    }

    private fun flipSelected(horizontal: Boolean) {
        val l = studio.selected ?: return
        if (horizontal) l.flipX = !l.flipX else l.flipY = !l.flipY
        studio.invalidate()
        commit()
    }

    private fun buildLayerCard(container: LinearLayout) {
        val card = newCard(container, "۶) لایه‌ی انتخاب‌شده")
        layerPanel = card
        addLabel(card, "شفافیت", 4)
        opacityBar = PhotoUi.seekBar(this, 5, 100, 100) { v ->
            editLayer { it.alpha = (v * 255 / 100).coerceIn(0, 255) }
        }
        card.addView(opacityBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        lockButton = PhotoUi.button(this, "قفل", false) { toggleLock() }
        hideButton = PhotoUi.button(this, "مخفی", false) { toggleHide() }
        addButtonRow(
            card,
            listOf(
                lockButton,
                hideButton,
                PhotoUi.button(this, "تکثیر", false) { duplicateSelected() }
            )
        )
        addButtonRow(
            card,
            listOf(
                PhotoUi.button(this, "قرینه افقی", false) { flipSelected(true) },
                PhotoUi.button(this, "قرینه عمودی", false) { flipSelected(false) }
            )
        )
        addButtonRow(
            card,
            listOf(
                PhotoUi.button(this, "یک مرحله جلو", false) { moveSelected(1) },
                PhotoUi.button(this, "یک مرحله عقب", false) { moveSelected(-1) }
            )
        )
        addButtonRow(
            card,
            listOf(
                PhotoUi.button(this, "بردن به بالا", false) { moveSelected(1000) },
                PhotoUi.button(this, "بردن به پایین", false) { moveSelected(-1000) }
            )
        )
        layerPanel.visibility = View.GONE
    }

    private fun buildLayerListCard(container: LinearLayout) {
        val card = newCard(container, "۷) همه‌ی لایه‌ها")
        layerListBox = LinearLayout(this)
        layerListBox.orientation = LinearLayout.VERTICAL
        card.addView(layerListBox, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
    }

    private fun buildExportCard(container: LinearLayout) {
        val card = newCard(container, "۸) خروجی")
        addLabel(card, "فرمت", 0)
        formatChips = addChips(card, listOf("JPG", "PNG (پس‌زمینه‌ی شفاف)", "WebP"), 0) {}
        addLabel(card, "کیفیت (برای JPG و WebP)", 10)
        card.addView(
            PhotoUi.seekBar(this, 50, 100, 92) { v -> quality = v },
            LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        )
        val lp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        lp.topMargin = dp(12)
        card.addView(PhotoUi.button(this, "ساخت تصویر با کیفیت کامل", true) { exportResult() }, lp)
        panel = PhotoResultPanel(this, container)
    }

    private fun addButtonRow(parent: LinearLayout, buttons: List<TextView>) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (i in buttons.indices) {
            val b = buttons[i]
            b.setPadding(dp(4), dp(9), dp(4), dp(9))
            val lp = LinearLayout.LayoutParams(0, PhotoUi.WRAP, 1f)
            if (i < buttons.size - 1) lp.marginEnd = dp(6)
            row.addView(b, lp)
        }
        val rlp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        rlp.topMargin = dp(10)
        parent.addView(row, rlp)
    }

    private fun addColorRow(parent: LinearLayout, colors: IntArray, onPick: (Int) -> Unit) {
        val flow = PhotoFlowLayout(this)
        for (c in colors) {
            val dot = TextView(this)
            dot.minWidth = dp(34)
            dot.minHeight = dp(34)
            dot.gravity = Gravity.CENTER
            dot.text = if (c == Color.TRANSPARENT) "∅" else " "
            val shape = GradientDrawable()
            shape.shape = GradientDrawable.OVAL
            shape.setColor(c)
            shape.setStroke(dp(1), 0x66888888)
            dot.background = shape
            dot.setOnClickListener { onPick(c) }
            flow.addView(dot)
        }
        val lp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        lp.topMargin = dp(4)
        parent.addView(flow, lp)
    }

    /* ---------------------------------------------------------------
     *  ویرایش لایه‌ها
     * --------------------------------------------------------------- */
    private fun editText(block: (StudioTextLayer) -> Unit) {
        if (updatingUi) return
        val l = studio.selected
        if (l is StudioTextLayer) {
            block(l)
            studio.invalidate()
            scheduleCommit()
        }
    }

    private fun editLayer(block: (StudioLayer) -> Unit) {
        if (updatingUi) return
        val l = studio.selected
        if (l != null) {
            block(l)
            studio.invalidate()
            scheduleCommit()
        }
    }

    private fun select(l: StudioLayer?) {
        studio.selected = l
        studio.invalidate()
        onSelectionChanged()
    }

    private fun onSelectionChanged() {
        refreshPanels()
        refreshLayerList()
    }

    private fun refreshPanels() {
        updatingUi = true
        val l = studio.selected
        layerPanel.visibility = if (l == null) View.GONE else View.VISIBLE
        textPanel.visibility = if (l is StudioTextLayer) View.VISIBLE else View.GONE
        shapePanel.visibility = if (l is StudioShapeLayer) View.VISIBLE else View.GONE
        if (l != null) {
            opacityBar.progress = (l.alpha * 100 / 255).coerceIn(5, 100) - 5
            lockButton.text = if (l.locked) "باز کردن قفل" else "قفل"
            hideButton.text = if (l.visible) "مخفی" else "نمایش"
        }
        if (l is StudioTextLayer) {
            if (textInput.text.toString() != l.text) textInput.setText(l.text)
            sizeBar.progress = l.sizePx.toInt().coerceIn(10, 600) - 10
            widthBar.progress = (l.boxWidth * 100f / doc.w).toInt().coerceIn(10, 100) - 10
            outlineBar.progress = l.outlineWidth.toInt().coerceIn(0, 30)
            alignChips.select(l.alignMode, false)
            shadowChips.select(if (l.glow) 2 else if (l.shadow) 1 else 0, false)
            gradientChips.select(if (l.useGradient) 1 else 0, false)
        }
        if (l is StudioShapeLayer) {
            shapeWidthBar.progress = (l.w * 100f / doc.w).toInt().coerceIn(2, 100) - 2
            shapeHeightBar.progress = (l.h * 100f / doc.h).toInt().coerceIn(1, 100) - 1
            shapeStrokeBar.progress = l.strokeWidth.toInt().coerceIn(0, 40)
        }
        updatingUi = false
    }

    private fun refreshLayerList() {
        layerListBox.removeAllViews()
        if (doc.layers.isEmpty()) {
            addNote(layerListBox, "هنوز لایه‌ای نیست. عکس، متن یا ایموجی اضافه کنید.", 0)
            return
        }
        val primary = PhotoUi.color(this, R.color.primary)
        val surface = PhotoUi.color(this, R.color.surface)
        for (i in doc.layers.indices.reversed()) {
            val l = doc.layers[i]
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val isSel = studio.selected?.id == l.id
            row.background = PhotoUi.rounded(
                if (isSel) ColorUtils.setAlphaComponent(primary, 40) else surface,
                dp(10).toFloat()
            )
            row.setPadding(dp(10), dp(8), dp(10), dp(8))

            val eye = PhotoUi.text(this, if (l.visible) "👁" else "🚫", 16f, Color.BLACK)
            eye.setPadding(dp(6), dp(4), dp(10), dp(4))
            eye.setOnClickListener {
                l.visible = !l.visible
                studio.invalidate()
                commit()
                refreshPanels()
            }
            row.addView(eye)

            val label = (if (l.locked) "🔒 " else "") + l.name
            val title = PhotoUi.text(this, label, 14f, PhotoUi.color(this, R.color.text_main), isSel)
            title.maxLines = 1
            row.addView(title, LinearLayout.LayoutParams(0, PhotoUi.WRAP, 1f))

            row.setOnClickListener { select(l) }
            val lp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
            lp.bottomMargin = dp(6)
            layerListBox.addView(row, lp)
        }
    }

    private fun toggleLock() {
        val l = studio.selected ?: return
        l.locked = !l.locked
        studio.invalidate()
        commit()
        refreshPanels()
    }

    private fun toggleHide() {
        val l = studio.selected ?: return
        l.visible = !l.visible
        studio.invalidate()
        commit()
        refreshPanels()
    }

    private fun duplicateSelected() {
        val l = studio.selected ?: return
        val c = l.cloneLayer()
        c.id = StudioIds.next()
        c.cx += doc.w * 0.04f
        c.cy += doc.h * 0.04f
        c.name = l.name + " (کپی)"
        c.locked = false
        val idx = doc.layers.indexOf(l)
        doc.layers.add(idx + 1, c)
        select(c)
        commit()
    }

    private fun deleteSelected() {
        val l = studio.selected
        if (l == null) {
            toast("ابتدا یک لایه را انتخاب کنید")
            return
        }
        doc.layers.remove(l)
        select(null)
        commit()
    }

    private fun moveSelected(steps: Int) {
        val l = studio.selected ?: return
        val idx = doc.layers.indexOf(l)
        if (idx < 0) return
        val target = (idx + steps).coerceIn(0, doc.layers.size - 1)
        if (target == idx) return
        doc.layers.removeAt(idx)
        doc.layers.add(target, l)
        studio.invalidate()
        commit()
    }

    /* ---------------------------------------------------------------
     *  افزودن عکس / متن / ایموجی
     * --------------------------------------------------------------- */
    private fun applyCanvasPreset(index: Int) {
        val preset = canvasPresets[index]
        var nw = preset[0]
        var nh = preset[1]
        if (index == 0) {
            val firstPhoto = doc.layers.firstOrNull { it is StudioPhotoLayer } as? StudioPhotoLayer
            if (firstPhoto == null) return
            nw = firstPhoto.bitmap.width
            nh = firstPhoto.bitmap.height
        }
        resizeCanvas(nw, nh)
        commit()
    }

    private fun resizeCanvas(nw: Int, nh: Int) {
        val fx = nw.toFloat() / doc.w
        val fy = nh.toFloat() / doc.h
        for (l in doc.layers) {
            l.cx *= fx
            l.cy *= fy
            if (l is StudioTextLayer) l.boxWidth = Math.min(l.boxWidth, nw * 0.98f)
        }
        doc.w = nw
        doc.h = nh
        studio.invalidate()
    }

    private fun loadLayerBitmap(uri: Uri): Bitmap? {
        val maxSide = 3600
        val bmp = PhotoImageUtils.decode(this, uri, 2600) ?: return null
        val longSide = Math.max(bmp.width, bmp.height)
        if (longSide <= maxSide) return bmp
        val f = maxSide.toFloat() / longSide
        val small = PhotoImageUtils.resizeSmooth(
            bmp,
            Math.max(1, (bmp.width * f).toInt()),
            Math.max(1, (bmp.height * f).toInt())
        )
        if (small !== bmp) bmp.recycle()
        return small
    }

    private fun addPhotos(uris: List<Uri>) {
        toast("در حال باز کردن عکس‌ها...")
        lifecycleScope.launch {
            for (uri in uris) {
                val bmp = withContext(Dispatchers.IO) {
                    try {
                        loadLayerBitmap(uri)
                    } catch (e: Throwable) {
                        null
                    }
                }
                if (bmp == null) {
                    toast("یکی از عکس‌ها باز نشد")
                    continue
                }
                addPhotoLayer(bmp)
            }
        }
    }

    private fun addPhotoLayer(bmp: Bitmap) {
        val firstPhoto = doc.layers.none { it is StudioPhotoLayer }
        val fromPhoto = firstPhoto && canvasChips.selected == 0
        if (fromPhoto) {
            resizeCanvas(bmp.width, bmp.height)
        }
        val layer = StudioPhotoLayer(bmp)
        photoCount++
        layer.name = "عکس " + photoCount
        layer.cx = doc.w / 2f
        layer.cy = doc.h / 2f
        layer.scale = if (fromPhoto) 1f else Math.min(doc.w * 0.9f / bmp.width, doc.h * 0.9f / bmp.height)
        doc.layers.add(layer)
        select(layer)
        commit()
    }

    private fun isDark(c: Int): Boolean {
        if (Color.alpha(c) < 40) return false
        return ColorUtils.calculateLuminance(c) < 0.45
    }

    private fun addText(initial: String) {
        val t = StudioTextLayer(initial)
        textCount++
        t.name = "متن " + textCount
        val side = if (fontSideChips.selected == 0) "fa" else "en"
        t.fontKey = if (side == "fa") StudioFonts.KEY_FA_DEFAULT else StudioFonts.KEY_EN_DEFAULT
        t.face = StudioFonts.resolve(this, t.fontKey)
        t.sizePx = doc.w / 11f
        t.boxWidth = doc.w * 0.8f
        t.color = if (isDark(doc.bg)) Color.WHITE else Color.BLACK
        t.cx = doc.w / 2f
        t.cy = doc.h / 2f
        doc.layers.add(t)
        select(t)
        commit()
    }

    private fun addEmoji(e: String) {
        val t = StudioTextLayer(e)
        t.name = "ایموجی " + e
        t.fontKey = StudioFonts.KEY_EN_DEFAULT
        t.face = Typeface.DEFAULT
        t.sizePx = doc.w / 6f
        t.boxWidth = t.sizePx * 1.7f
        t.cx = doc.w / 2f
        t.cy = doc.h / 2f
        doc.layers.add(t)
        select(t)
        commit()
    }

    /* ---------------------------------------------------------------
     *  برگرداندن و جلو بردن
     * --------------------------------------------------------------- */
    private fun commit() {
        val pending = commitRunnable
        if (pending != null) {
            studio.removeCallbacks(pending)
            commitRunnable = null
        }
        while (history.size > histIndex + 1) history.removeAt(history.size - 1)
        history.add(doc.snapshot(studio.selected?.id ?: -1L))
        if (history.size > 60) history.removeAt(0)
        histIndex = history.size - 1
        refreshLayerList()
    }

    private fun scheduleCommit() {
        val pending = commitRunnable
        if (pending != null) studio.removeCallbacks(pending)
        val r = Runnable {
            commitRunnable = null
            commit()
        }
        commitRunnable = r
        studio.postDelayed(r, 500)
    }

    private fun flushPendingCommit() {
        if (commitRunnable != null) commit()
    }

    private fun undo() {
        flushPendingCommit()
        if (histIndex <= 0) {
            toast("چیزی برای برگرداندن نیست")
            return
        }
        histIndex--
        applySnapshot(history[histIndex])
    }

    private fun redo() {
        flushPendingCommit()
        if (histIndex >= history.size - 1) {
            toast("چیزی برای جلو بردن نیست")
            return
        }
        histIndex++
        applySnapshot(history[histIndex])
    }

    private fun applySnapshot(s: StudioSnapshot) {
        doc.restore(s)
        studio.selected = doc.layers.firstOrNull { it.id == s.selectedId }
        studio.invalidate()
        refreshPanels()
        refreshLayerList()
    }

    /* ---------------------------------------------------------------
     *  فونت‌ها
     * --------------------------------------------------------------- */
    private fun currentSide(): String = if (fontSideChips.selected == 0) "fa" else "en"

    private fun ensureIndex(side: String) {
        if (fontIndex.containsKey(side) || fontIndexLoading.contains(side)) return
        fontIndexLoading.add(side)
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    StudioFonts.loadIndex(this@PhotoStudioActivity, side)
                } catch (e: Throwable) {
                    null
                }
            }
            fontIndexLoading.remove(side)
            if (list == null) {
                fontIndexFailed.add(side)
            } else {
                fontIndexFailed.remove(side)
                fontIndex[side] = list
            }
            refreshFontList()
        }
    }

    private fun refreshFontList() {
        if (!::fontList.isInitialized) return
        val side = currentSide()
        ensureIndex(side)
        fontList.removeAllViews()
        val all = ArrayList<StudioFonts.Entry>()
        all.addAll(StudioFonts.builtin(side))
        val online = fontIndex[side]
        if (online != null) all.addAll(online)
        val q = fontSearch.text.toString().trim().lowercase()
        val filtered = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) }
        val shown = filtered.take(fontLimit)
        for (e in shown) fontList.addView(fontRow(e))
        if (filtered.size > shown.size) {
            val more = PhotoUi.button(this, "نمایش بیشتر (" + (filtered.size - shown.size) + " فونت دیگر)", false) {
                fontLimit += 30
                refreshFontList()
            }
            val lp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
            lp.topMargin = dp(6)
            fontList.addView(more, lp)
        }
        fontNote.text = when {
            fontIndexLoading.contains(side) -> "در حال دریافت فهرست فونت‌ها..."
            online == null && fontIndexFailed.contains(side) -> "برای دیدن فونت‌های بیشتر اینترنت لازم است."
            online != null -> online.size.toString() + " فونت آنلاین در این بخش هست."
            else -> ""
        }
    }

    private fun fontRow(e: StudioFonts.Entry): View {
        val ready = StudioFonts.isReady(this, e)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(dp(12), dp(8), dp(12), dp(8))
        row.background = PhotoUi.rounded(PhotoUi.color(this, R.color.bg), dp(12).toFloat())
        val name = PhotoUi.text(this, e.label + if (ready) "" else "  (دانلود نشده)", 12.5f, PhotoUi.color(this, R.color.text_muted))
        row.addView(name)
        val sample = TextView(this)
        sample.text = if (e.side == "fa") "نمونه متن فارسی ۱۲۳۴" else "Sample Text 1234"
        sample.textSize = 20f
        sample.setTextColor(PhotoUi.color(this, R.color.text_main))
        sample.typeface = if (ready) StudioFonts.resolve(this, e.key) else Typeface.DEFAULT
        row.addView(sample)
        row.setOnClickListener { applyFont(e) }
        val lp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        lp.topMargin = dp(6)
        row.layoutParams = lp
        return row
    }

    private fun applyFont(e: StudioFonts.Entry) {
        val l = studio.selected
        if (l !is StudioTextLayer) {
            toast("ابتدا یک متن را انتخاب کنید")
            return
        }
        if (StudioFonts.isReady(this, e)) {
            setFont(l, e)
            return
        }
        toast("در حال دانلود فونت...")
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    StudioFonts.download(this@PhotoStudioActivity, e)
                } catch (ex: Throwable) {
                    false
                }
            }
            if (ok) {
                setFont(l, e)
                refreshFontList()
            } else {
                toast("دانلود نشد؛ اینترنت را بررسی کنید")
            }
        }
    }

    private fun setFont(l: StudioTextLayer, e: StudioFonts.Entry) {
        l.fontKey = e.key
        l.face = StudioFonts.resolve(this, e.key)
        studio.invalidate()
        commit()
    }

    private fun downloadAllFonts() {
        if (downloadingAll) return
        val side = currentSide()
        val list = fontIndex[side]
        if (list == null) {
            toast("فهرست فونت‌ها هنوز نیامده؛ اینترنت را بررسی کنید")
            return
        }
        val todo = list.filter { !StudioFonts.isReady(this, it) }
        if (todo.isEmpty()) {
            toast("همه‌ی فونت‌های این بخش دانلود شده‌اند")
            return
        }
        downloadingAll = true
        lifecycleScope.launch {
            var done = 0
            var failed = 0
            for (e in todo) {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        StudioFonts.download(this@PhotoStudioActivity, e)
                    } catch (ex: Throwable) {
                        false
                    }
                }
                done++
                if (!ok) failed++
                fontNote.text = "دانلود فونت‌ها: " + done + " از " + todo.size
                if (failed >= 5 && failed == done) break
            }
            downloadingAll = false
            refreshFontList()
            if (failed > 0) toast("بعضی فونت‌ها دانلود نشد؛ اینترنت را بررسی کنید")
        }
    }

    /* ---------------------------------------------------------------
     *  خروجی
     * --------------------------------------------------------------- */
    private fun exportResult() {
        if (working) return
        flushPendingCommit()
        if (doc.layers.isEmpty()) {
            toast("ابتدا چیزی به بوم اضافه کنید")
            return
        }
        val snap = doc.snapshot(-1L)
        val format = formats[formatChips.selected]
        val q = quality
        working = true
        toast("در حال ساخت تصویر با کیفیت کامل...")
        lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    renderExport(snap, format, q)
                } catch (e: Throwable) {
                    null
                }
            }
            working = false
            if (result == null) {
                toast("ساخت تصویر ممکن نشد")
                return@launch
            }
            val info = "ابعاد: " + result.width + " در " + result.height + " پیکسل • حجم: " +
                PhotoImageUtils.formatSize(result.file.length())
            panel.show(result, info)
        }
    }

    private fun renderExport(snap: StudioSnapshot, format: PhotoImageUtils.Fmt, q: Int): PhotoResult? {
        val maxPixels = 16000000.0
        var s = 1.0
        val area = snap.w.toDouble() * snap.h.toDouble()
        if (area > maxPixels) s = Math.sqrt(maxPixels / area)
        val ow = Math.max(1, Math.round(snap.w * s).toInt())
        val oh = Math.max(1, Math.round(snap.h * s).toInt())
        val bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(ow.toFloat() / snap.w, oh.toFloat() / snap.h)
        StudioRender.draw(canvas, snap.w, snap.h, snap.bg, snap.layers)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = PhotoFiles.newFile(this, "asannet_studio_" + stamp + "." + format.ext)
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            PhotoImageUtils.encodeTo(bmp, format, q, out)
        }
        bmp.recycle()
        return PhotoResult(file, file.name, format.mime, "", 0L, ow, oh)
    }
}
