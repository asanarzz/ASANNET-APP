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
import android.app.AlertDialog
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
open class PhotoStudioActivity : PhotoToolActivity() {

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
    private lateinit var photoPanel: LinearLayout
    private lateinit var brightBar: SeekBar
    private lateinit var contrastBar: SeekBar
    private lateinit var satBar: SeekBar
    private lateinit var warmBar: SeekBar
    private lateinit var exposureBar: SeekBar
    private lateinit var filterChips: PhotoChips
    private lateinit var filterStrengthBar: SeekBar
    private lateinit var shapeGradientChips: PhotoChips
    private var saveRunnable: Runnable? = null
    private var saving = false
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

    private val pickFont = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importFont(uri)
    }

    private val pickPhotos = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris != null && uris.isNotEmpty()) addPhotos(uris)
    }

    /** در حالت استوری، بوم از اول ۱۰۸۰×۱۹۲۰ است و قالب‌های آماده نشان داده می‌شود. */
    protected open fun storyMode(): Boolean = false

    override fun toolTitle(): String = if (storyMode()) "ساخت استوری اینستاگرام" else "استودیو: متن، ایموجی و لایه"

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

        if (storyMode()) {
            doc.w = 1080
            doc.h = 1920
            buildTemplateCard(container)
        }
        buildCanvasCard(container)
        buildPhotoCard(container)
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
            if (storyMode()) 2 else 0
        ) { index -> applyCanvasPreset(index) }
        addLabel(card, "رنگ پس‌زمینه‌ی بوم", 12)
        addColorRow(card, intArrayOf(Color.TRANSPARENT) + palette) { c ->
            doc.bg = c
            studio.invalidate()
            commit()
        }
        addNote(card, "با یک انگشت لایه را بکشید و با دو انگشت بزرگ یا کوچک و بچرخانید. روی هر چیز بزنید تا انتخاب شود.", 10)
        if (StudioProject.exists(this)) {
            val resume = PhotoUi.button(this, "ادامه‌ی آخرین پروژه‌ی ذخیره‌شده", false) { resumeProject() }
            val rlp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
            rlp.topMargin = dp(12)
            card.addView(resume, rlp)
            addNote(card, "کارتان خودکار ذخیره می‌شود و فقط آخرین پروژه نگه داشته می‌شود.", 6)
        }
    }

    /* ---------------------------------------------------------------
     *  عکس: تنظیمات و فیلتر
     * --------------------------------------------------------------- */
    private fun editPhoto(block: (StudioPhotoLayer) -> Unit) {
        if (updatingUi) return
        val l = studio.selected
        if (l is StudioPhotoLayer) {
            block(l)
            studio.invalidate()
            scheduleCommit()
        }
    }

    private fun buildPhotoCard(container: LinearLayout) {
        val card = newCard(container, "عکس: تنظیمات و فیلتر")
        photoPanel = card
        addLabel(card, "روشنایی", 4)
        brightBar = PhotoUi.seekBar(this, -100, 100, 0) { v -> editPhoto { it.brightness = v } }
        card.addView(brightBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(card, "کنتراست", 4)
        contrastBar = PhotoUi.seekBar(this, -100, 100, 0) { v -> editPhoto { it.contrast = v } }
        card.addView(contrastBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(card, "اشباع رنگ", 4)
        satBar = PhotoUi.seekBar(this, -100, 100, 0) { v -> editPhoto { it.saturation = v } }
        card.addView(satBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(card, "دمای رنگ (سرد ← گرم)", 4)
        warmBar = PhotoUi.seekBar(this, -100, 100, 0) { v -> editPhoto { it.warmth = v } }
        card.addView(warmBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(card, "نوردهی", 4)
        exposureBar = PhotoUi.seekBar(this, -100, 100, 0) { v -> editPhoto { it.exposure = v } }
        card.addView(exposureBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addLabel(card, "فیلتر", 10)
        filterChips = addChips(card, StudioFilters.names, 0) { i -> editPhoto { it.filterIndex = i } }
        addLabel(card, "شدت فیلتر", 8)
        filterStrengthBar = PhotoUi.seekBar(this, 0, 100, 100) { v -> editPhoto { it.filterStrength = v } }
        card.addView(filterStrengthBar, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addButtonRow(
            card,
            listOf(
                PhotoUi.button(this, "پر کردن بوم", false) { fitSelectedPhoto(true) },
                PhotoUi.button(this, "جا دادن در بوم", false) { fitSelectedPhoto(false) },
                PhotoUi.button(this, "ریست رنگ", false) { resetPhotoAdjust() }
            )
        )
        addNote(card, "همه‌ی این تغییرها غیرمخرب‌اند و عکس اصلی دست نمی‌خورد.", 6)
        photoPanel.visibility = View.GONE
    }

    private fun fitSelectedPhoto(fill: Boolean) {
        val l = studio.selected as? StudioPhotoLayer ?: return
        val sx = doc.w / l.contentWidth()
        val sy = doc.h / l.contentHeight()
        l.scale = if (fill) Math.max(sx, sy) else Math.min(sx, sy)
        l.cx = doc.w / 2f
        l.cy = doc.h / 2f
        l.rotation = 0f
        studio.invalidate()
        commit()
    }

    private fun resetPhotoAdjust() {
        val l = studio.selected as? StudioPhotoLayer ?: return
        l.brightness = 0
        l.contrast = 0
        l.saturation = 0
        l.warmth = 0
        l.exposure = 0
        l.filterIndex = 0
        l.filterStrength = 100
        studio.invalidate()
        commit()
        refreshPanels()
    }

    /* ---------------------------------------------------------------
     *  ذخیره‌ی خودکار و ادامه‌ی پروژه
     * --------------------------------------------------------------- */
    private fun scheduleAutosave() {
        val pending = saveRunnable
        if (pending != null) studio.removeCallbacks(pending)
        val r = Runnable {
            saveRunnable = null
            saveProjectNow()
        }
        saveRunnable = r
        studio.postDelayed(r, 2500)
    }

    private fun saveProjectNow() {
        if (doc.layers.isEmpty() || saving) return
        saving = true
        val snap = doc.snapshot(-1L)
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                StudioProject.save(this@PhotoStudioActivity, snap)
            }
            saving = false
        }
    }

    override fun onPause() {
        super.onPause()
        flushPendingCommit()
        saveProjectNow()
    }

    private fun resumeProject() {
        toast("در حال باز کردن پروژه...")
        lifecycleScope.launch {
            val snap = withContext(Dispatchers.IO) {
                try {
                    StudioProject.load(this@PhotoStudioActivity)
                } catch (e: Throwable) {
                    null
                }
            }
            if (snap == null) {
                toast("پروژه باز نشد")
                return@launch
            }
            doc.restore(snap)
            studio.selected = null
            history.clear()
            histIndex = -1
            commit()
            studio.invalidate()
            refreshPanels()
            refreshLayerList()
            toast("پروژه باز شد")
        }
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
        fontSideChips = addChips(textPanel, listOf("فونت‌های فارسی", "فونت‌های انگلیسی", "فونت‌های من"), 0) {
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
        val impBtn = PhotoUi.button(this, "افزودن فونت از حافظه‌ی گوشی (TTF یا OTF)", false) { pickFont.launch("*/*") }
        val ilp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        ilp.topMargin = dp(8)
        textPanel.addView(impBtn, ilp)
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

    /* ---------------------------------------------------------------
     *  قالب‌های آماده‌ی استوری (همه‌ی بخش‌ها لایه‌ی مستقل و قابل ویرایش‌اند)
     * --------------------------------------------------------------- */
    private val templateNames = listOf(
        "مینیمال", "مدرن", "لوکس", "تبلیغاتی", "فروشگاهی", "خبری", "اطلاعیه",
        "تخفیف", "معرفی خدمات", "مناسبتی", "تولد و تبریک", "نقل‌قول", "آموزشی"
    )

    private fun buildTemplateCard(container: LinearLayout) {
        val card = newCard(container, "قالب‌های آماده‌ی استوری")
        val flow = PhotoFlowLayout(this)
        for (i in templateNames.indices) {
            flow.addView(PhotoUi.button(this, templateNames[i], false) { applyTemplate(i) })
        }
        card.addView(flow, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        addNote(
            card,
            "یک قالب را بزنید، بعد روی هر نوشته بزنید و متنش را عوض کنید. عکس خودتان را با «افزودن عکس» بیاورید؛ زیر متن‌ها قرار می‌گیرد.",
            8
        )
    }

    private fun applyTemplate(i: Int) {
        if (doc.layers.isEmpty()) {
            buildTemplate(i)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("استفاده از قالب")
            .setMessage("قالب جدید جای کارهای فعلی را می‌گیرد. ادامه می‌دهید؟")
            .setPositiveButton("ادامه") { _, _ -> buildTemplate(i) }
            .setNegativeButton("نه", null)
            .show()
    }

    private fun tplShape(kind: Int, cxF: Float, cyF: Float, wF: Float, hF: Float, fill: Int, name: String): StudioShapeLayer {
        val sh = StudioShapeLayer(kind)
        sh.name = name
        sh.w = doc.w * wF
        sh.h = doc.h * hF
        sh.cx = doc.w * cxF
        sh.cy = doc.h * cyF
        sh.fillColor = fill
        doc.layers.add(sh)
        return sh
    }

    private fun tplBg(c1: Int, c2: Int) {
        val sh = tplShape(0, 0.5f, 0.5f, 1f, 1f, c1, "پس‌زمینه")
        sh.gradEnd = c2
        sh.useGradient = c1 != c2
    }

    private fun tplText(text: String, cyF: Float, sizeF: Float, color: Int, name: String, align: Int = 0, widthF: Float = 0.84f, cxF: Float = 0.5f): StudioTextLayer {
        val t = StudioTextLayer(text)
        t.name = name
        t.fontKey = StudioFonts.KEY_FA_DEFAULT
        t.face = StudioFonts.resolve(this, t.fontKey)
        t.sizePx = doc.w * sizeF
        t.boxWidth = doc.w * widthF
        t.color = color
        t.alignMode = align
        t.cx = doc.w * cxF
        t.cy = doc.h * cyF
        doc.layers.add(t)
        return t
    }

    private fun tplEmoji(e: String, cxF: Float, cyF: Float, sizeF: Float) {
        val t = StudioTextLayer(e)
        t.name = "ایموجی " + e
        t.fontKey = StudioFonts.KEY_EN_DEFAULT
        t.face = Typeface.DEFAULT
        t.sizePx = doc.w * sizeF
        t.boxWidth = t.sizePx * 1.7f
        t.cx = doc.w * cxF
        t.cy = doc.h * cyF
        doc.layers.add(t)
    }

    private fun buildTemplate(i: Int) {
        doc.layers.clear()
        studio.selected = null
        doc.w = 1080
        doc.h = 1920
        doc.bg = Color.WHITE
        canvasChips.select(2, false)
        val white = Color.WHITE
        when (i) {
            0 -> {
                doc.bg = 0xFFF8FAFC.toInt()
                tplShape(0, 0.5f, 0.36f, 0.14f, 0.005f, 0xFF0F172A.toInt(), "خط")
                tplText("عنوان شما", 0.45f, 0.11f, 0xFF0F172A.toInt(), "عنوان")
                tplText("توضیح کوتاه درباره‌ی موضوع", 0.54f, 0.045f, 0xFF64748B.toInt(), "توضیح")
                tplText("@asannet", 0.92f, 0.035f, 0xFF94A3B8.toInt(), "امضا")
            }
            1 -> {
                tplBg(0xFF4F46E5.toInt(), 0xFF9333EA.toInt())
                tplShape(2, 0.88f, 0.1f, 0.55f, 0.31f, 0x33FFFFFF, "دایره بالا")
                tplShape(2, 0.1f, 0.88f, 0.45f, 0.25f, 0x22FFFFFF, "دایره پایین")
                tplText("عنوان اصلی", 0.42f, 0.12f, white, "عنوان")
                tplText("زیرعنوان شما اینجا", 0.55f, 0.05f, 0xCCFFFFFF.toInt(), "زیرعنوان")
                tplShape(1, 0.5f, 0.75f, 0.5f, 0.07f, white, "دکمه")
                tplText("بیشتر بدانید", 0.75f, 0.045f, 0xFF4F46E5.toInt(), "متن دکمه", 0, 0.46f)
            }
            2 -> {
                tplBg(0xFF0B0B0F.toInt(), 0xFF211B0E.toInt())
                tplShape(0, 0.5f, 0.27f, 0.5f, 0.003f, 0xFFD4AF37.toInt(), "خط بالا")
                val t = tplText("عنوان لوکس", 0.38f, 0.12f, 0xFFFDE68A.toInt(), "عنوان")
                t.useGradient = true
                t.gradEnd = 0xFFB8860B.toInt()
                tplText("توضیحات شما اینجا", 0.5f, 0.045f, 0xFFE5E7EB.toInt(), "توضیح")
                tplShape(0, 0.5f, 0.6f, 0.5f, 0.003f, 0xFFD4AF37.toInt(), "خط پایین")
                tplText("WWW.SITE.IR", 0.9f, 0.04f, 0xFFD4AF37.toInt(), "آدرس")
            }
            3 -> {
                tplBg(0xFFEF4444.toInt(), 0xFFF97316.toInt())
                tplShape(5, 0.8f, 0.15f, 0.35f, 0.2f, 0xFFFACC15.toInt(), "ستاره")
                val t = tplText("فروش ویژه", 0.4f, 0.16f, white, "عنوان")
                t.outlineColor = Color.BLACK
                t.outlineWidth = doc.w * 0.012f
                tplText("فقط تا پایان هفته", 0.54f, 0.06f, white, "توضیح")
                tplShape(1, 0.5f, 0.75f, 0.6f, 0.09f, 0xFFFACC15.toInt(), "دکمه")
                tplText("همین حالا بخرید", 0.75f, 0.05f, Color.BLACK, "متن دکمه", 0, 0.56f)
            }
            4 -> {
                doc.bg = 0xFFFFF7ED.toInt()
                tplShape(1, 0.5f, 0.38f, 0.84f, 0.36f, 0xFFE5E7EB.toInt(), "جای عکس محصول")
                tplText("جای عکس محصول", 0.38f, 0.05f, 0xFF9CA3AF.toInt(), "راهنما")
                tplText("نام محصول", 0.65f, 0.075f, 0xFF1F2937.toInt(), "نام محصول")
                tplShape(2, 0.82f, 0.28f, 0.28f, 0.16f, 0xFFEF4444.toInt(), "قیمت")
                tplText("۱۲۰ هزار\nتومان", 0.28f, 0.04f, white, "متن قیمت", 0, 0.26f, 0.82f)
                tplShape(1, 0.5f, 0.82f, 0.6f, 0.08f, 0xFF16A34A.toInt(), "دکمه")
                tplText("سفارش دهید", 0.82f, 0.05f, white, "متن دکمه", 0, 0.56f)
            }
            5 -> {
                doc.bg = 0xFF0F172A.toInt()
                tplShape(0, 0.5f, 0.12f, 1f, 0.07f, 0xFFDC2626.toInt(), "نوار")
                tplText("خبر فوری", 0.12f, 0.05f, white, "برچسب")
                tplText("تیتر خبر در اینجا قرار می‌گیرد", 0.4f, 0.08f, white, "تیتر", 1)
                tplText("متن کوتاه خبر را اینجا بنویسید.", 0.62f, 0.045f, 0xFFCBD5E1.toInt(), "متن خبر", 1)
                tplShape(0, 0.5f, 0.95f, 1f, 0.05f, 0xFF1E293B.toInt(), "نوار پایین")
                tplText("آسان نت", 0.95f, 0.03f, 0xFF94A3B8.toInt(), "منبع")
            }
            6 -> {
                tplShape(0, 0.5f, 0.1f, 1f, 0.2f, 0xFF2563EB.toInt(), "سربرگ")
                tplText("اطلاعیه", 0.1f, 0.12f, white, "عنوان")
                tplText("متن اطلاعیه را اینجا بنویسید.\nتاریخ: ...\nساعت: ...\nمکان: ...", 0.5f, 0.05f, 0xFF1F2937.toInt(), "متن", 1)
                tplShape(0, 0.5f, 0.88f, 0.84f, 0.003f, 0xFF9CA3AF.toInt(), "خط")
                tplText("با تشکر", 0.92f, 0.04f, 0xFF6B7280.toInt(), "امضا")
            }
            7 -> {
                tplBg(0xFFEC4899.toInt(), 0xFFEF4444.toInt())
                tplText("تخفیف ویژه", 0.3f, 0.09f, white, "عنوان")
                val t = tplText("٪۵۰", 0.5f, 0.4f, 0xFFFACC15.toInt(), "درصد")
                t.outlineColor = 0xFF7C2D12.toInt()
                t.outlineWidth = doc.w * 0.015f
                t.shadow = true
                tplText("تا پایان این هفته", 0.72f, 0.055f, white, "توضیح")
                tplShape(1, 0.5f, 0.85f, 0.6f, 0.08f, white, "دکمه")
                tplText("خرید کنید", 0.85f, 0.05f, 0xFFEF4444.toInt(), "متن دکمه", 0, 0.56f)
            }
            8 -> {
                tplBg(0xFF0D9488.toInt(), 0xFF0F766E.toInt())
                tplText("خدمات ما", 0.2f, 0.1f, white, "عنوان")
                val ys = listOf(0.4f, 0.55f, 0.7f)
                val names = listOf("خدمت اول", "خدمت دوم", "خدمت سوم")
                for (k in 0 until 3) {
                    tplShape(2, 0.86f, ys[k], 0.09f, 0.05f, white, "دایره " + (k + 1))
                    tplText(names[k], ys[k], 0.055f, white, names[k], 1, 0.62f, 0.44f)
                }
                tplText("تماس: ۰۹۱۲۰۰۰۰۰۰۰", 0.9f, 0.045f, 0xFFCCFBF1.toInt(), "تماس")
            }
            9 -> {
                tplBg(0xFF065F46.toInt(), 0xFF064E3B.toInt())
                tplShape(5, 0.5f, 0.2f, 0.22f, 0.12f, 0xFFD4AF37.toInt(), "ستاره")
                val t = tplText("مناسبت مبارک", 0.45f, 0.12f, 0xFFFDE68A.toInt(), "عنوان")
                t.useGradient = true
                t.gradEnd = 0xFFB8860B.toInt()
                tplText("تبریک و آرزوی بهترین‌ها", 0.58f, 0.05f, white, "متن")
            }
            10 -> {
                tplBg(0xFFF472B6.toInt(), 0xFF8B5CF6.toInt())
                tplEmoji("🎂", 0.5f, 0.22f, 0.22f)
                tplEmoji("🎉", 0.15f, 0.82f, 0.16f)
                tplEmoji("🎈", 0.85f, 0.82f, 0.16f)
                val t = tplText("تولدت مبارک", 0.5f, 0.13f, white, "عنوان")
                t.outlineColor = 0xFF6D28D9.toInt()
                t.outlineWidth = doc.w * 0.01f
                tplText("نام شما", 0.63f, 0.07f, 0xFFFDE68A.toInt(), "نام")
            }
            11 -> {
                doc.bg = 0xFFFEF3C7.toInt()
                tplText("“", 0.25f, 0.4f, 0xFFD97706.toInt(), "نقل‌قول")
                tplText("نقل‌قول یا جمله‌ی الهام‌بخش را اینجا بنویسید.", 0.5f, 0.06f, 0xFF1F2937.toInt(), "متن")
                tplText("— نام گوینده", 0.7f, 0.04f, 0xFF92400E.toInt(), "گوینده")
            }
            else -> {
                tplBg(0xFF1D4ED8.toInt(), 0xFF1E3A8A.toInt())
                tplText("آموزش مرحله‌به‌مرحله", 0.15f, 0.085f, white, "عنوان")
                val ys = listOf(0.35f, 0.5f, 0.65f)
                val steps = listOf("مرحله‌ی اول", "مرحله‌ی دوم", "مرحله‌ی سوم")
                val nums = listOf("۱", "۲", "۳")
                for (k in 0 until 3) {
                    tplShape(2, 0.86f, ys[k], 0.12f, 0.07f, white, "دایره " + nums[k])
                    tplText(nums[k], ys[k], 0.06f, 0xFF1D4ED8.toInt(), "عدد " + nums[k], 0, 0.12f, 0.86f)
                    tplText(steps[k], ys[k], 0.055f, white, steps[k], 1, 0.62f, 0.43f)
                }
            }
        }
        select(null)
        studio.invalidate()
        commit()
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
        addLabel(shapePanel, "حالت رنگ داخل", 8)
        shapeGradientChips = addChips(shapePanel, listOf("رنگ ساده", "گرادیان"), 0) { i -> editShape { it.useGradient = (i == 1) } }
        addNote(shapePanel, "رنگ دوم گرادیان (پایین شکل)", 4)
        addColorRow(shapePanel, palette) { c -> editShape { it.gradEnd = c } }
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
        photoPanel.visibility = if (l is StudioPhotoLayer) View.VISIBLE else View.GONE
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
        if (l is StudioPhotoLayer) {
            brightBar.progress = l.brightness + 100
            contrastBar.progress = l.contrast + 100
            satBar.progress = l.saturation + 100
            warmBar.progress = l.warmth + 100
            exposureBar.progress = l.exposure + 100
            filterChips.select(l.filterIndex.coerceIn(0, StudioFilters.names.size - 1), false)
            filterStrengthBar.progress = l.filterStrength.coerceIn(0, 100)
        }
        if (l is StudioShapeLayer) {
            shapeGradientChips.select(if (l.useGradient) 1 else 0, false)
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
        var insertAt = doc.layers.size
        if (storyMode()) {
            val firstText = doc.layers.indexOfFirst { it is StudioTextLayer }
            if (firstText >= 0) insertAt = firstText
        }
        doc.layers.add(insertAt, layer)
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
        scheduleAutosave()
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
    private fun currentSide(): String = when (fontSideChips.selected) {
        0 -> "fa"
        1 -> "en"
        else -> "my"
    }

    private fun ensureIndex(side: String) {
        if (side == "my") return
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
        var online: List<StudioFonts.Entry>? = null
        if (side == "my") {
            all.addAll(StudioFonts.listMine(this))
        } else {
            all.addAll(StudioFonts.builtin(side))
            online = fontIndex[side]
            if (online != null) all.addAll(online)
        }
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
            side == "my" -> if (filtered.isEmpty()) "هنوز فونتی وارد نکرده‌اید." else "فونت‌های شما؛ برای حذف، روی هر فونت نگه دارید."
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
        sample.text = if (e.side == "en") "Sample Text 1234" else "نمونه متن فارسی ۱۲۳۴ Sample"
        sample.textSize = 20f
        sample.setTextColor(PhotoUi.color(this, R.color.text_main))
        sample.typeface = if (ready) StudioFonts.resolve(this, e.key) else Typeface.DEFAULT
        row.addView(sample)
        row.setOnClickListener { applyFont(e) }
        if (e.side == "my") {
            row.setOnLongClickListener {
                confirmDeleteFont(e)
                true
            }
        }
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

    private fun importFont(uri: Uri) {
        toast("در حال وارد کردن فونت...")
        lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                StudioFonts.importFont(this@PhotoStudioActivity, uri)
            }
            if (err == null) {
                toast("فونت اضافه شد")
                fontSideChips.select(2, false)
                fontLimit = 30
                refreshFontList()
            } else {
                toast(err)
            }
        }
    }

    private fun confirmDeleteFont(e: StudioFonts.Entry) {
        AlertDialog.Builder(this)
            .setTitle("حذف فونت")
            .setMessage("فونت «" + e.label + "» از لیست حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                StudioFonts.deleteMine(this, e)
                refreshFontList()
            }
            .setNegativeButton("نه", null)
            .show()
    }

    private fun downloadAllFonts() {
        if (downloadingAll) return
        val side = currentSide()
        if (side == "my") {
            toast("فونت‌های شما از قبل روی گوشی هستند")
            return
        }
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


/** «ساخت استوری اینستاگرام»: همان استودیو، با بوم ۱۰۸۰×۱۹۲۰ و قالب‌های آماده. */
class PhotoStoryActivity : PhotoStudioActivity() {
    override fun storyMode(): Boolean = true
}
