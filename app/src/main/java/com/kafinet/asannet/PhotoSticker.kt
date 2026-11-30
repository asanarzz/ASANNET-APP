package com.kafinet.asannet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ===================================================================
 *  ساخت استیکر (ایتا، تلگرام)
 *  خروجی: فایل WebP که یک ضلعش دقیقاً ۵۱۲ پیکسل و ضلع دیگرش حداکثر ۵۱۲ است، حجمش از ۵۱۲ کیلوبایت
 *  بیشتر نمی‌شود و جاهای خالی‌اش شفاف است؛ همان قواعدی که پیام‌رسان‌ها برای استیکر می‌خواهند.
 * =================================================================== */

/** تنظیمات ساخت استیکر. */
class StickerOptions(
    val square: Boolean,
    val fill: Boolean,
    val removeBg: Boolean,
    val tolerance: Int,
    val outline: Boolean,
    val smart: Boolean = false
) {
    /** همان تنظیمات ولی با روش ساده‌ی پس‌زمینه (وقتی تشخیص هوشمند ممکن نشد). */
    fun asSimple(): StickerOptions = StickerOptions(square, fill, true, tolerance, outline, false)
}

object PhotoSticker {

    const val SIZE = 512
    const val MAX_BYTES = 512L * 1024L

    /** عکس را به یک استیکر ۵۱۲ پیکسلی تبدیل می‌کند (عکس اصلی دست‌نخورده می‌ماند). */
    fun render(src: Bitmap, o: StickerOptions): Bitmap {
        val out: Bitmap
        var regionL = 0
        var regionT = 0
        val regionR: Int
        val regionB: Int

        if (o.square && o.fill) {
            // پر کردن کادر: از وسطِ عکس یک مربع بریده می‌شود
            val side = minOf(src.width, src.height)
            val cx = (src.width - side) / 2
            val cy = (src.height - side) / 2
            val cropped = if (side == src.width && side == src.height) src else Bitmap.createBitmap(src, cx, cy, side, side)
            val scaled = PhotoImageUtils.resizeSmooth(cropped, SIZE, SIZE)
            out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(scaled, 0f, 0f, null)
            if (scaled !== cropped) scaled.recycle()
            if (cropped !== src) cropped.recycle()
            regionR = SIZE
            regionB = SIZE
        } else {
            val s = SIZE.toFloat() / maxOf(src.width, src.height)
            val drawW = maxOf(1, Math.round(src.width * s))
            val drawH = maxOf(1, Math.round(src.height * s))
            val scaled = PhotoImageUtils.resizeSmooth(src, drawW, drawH)
            val canvasW = if (o.square) SIZE else drawW
            val canvasH = if (o.square) SIZE else drawH
            out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
            val left = (canvasW - drawW) / 2
            val top = (canvasH - drawH) / 2
            val canvas = Canvas(out)
            canvas.drawBitmap(scaled, left.toFloat(), top.toFloat(), null)
            if (scaled !== src) scaled.recycle()
            regionL = left
            regionT = top
            regionR = left + drawW
            regionB = top + drawH
        }

        if (o.removeBg) removeBackground(out, regionL, regionT, regionR, regionB, o.tolerance)
        if (o.outline) addOutline(out, 4)
        return out
    }

    /**
     * فایل نهایی WebP: کیفیت آن‌قدر کم می‌شود که حجم از targetBytes بیشتر نشود؛
     * ابعاد هرگز تغییر نمی‌کند (چون باید دقیقاً ۵۱۲ بماند).
     */
    fun encodeWithinSize(bmp: Bitmap, targetBytes: Long): PhotoImageUtils.Encoded {
        val fmt = PhotoImageUtils.Fmt.WEBP
        val high = PhotoImageUtils.encodeBytes(bmp, fmt, 95)
        if (high.size.toLong() <= targetBytes) {
            return PhotoImageUtils.Encoded(high, bmp.width, bmp.height, 95, true)
        }
        var lo = 10
        var hi = 95
        val low = PhotoImageUtils.encodeBytes(bmp, fmt, lo)
        if (low.size.toLong() > targetBytes) {
            return PhotoImageUtils.Encoded(low, bmp.width, bmp.height, lo, false)
        }
        var best = low
        var bestQuality = lo
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            val data = PhotoImageUtils.encodeBytes(bmp, fmt, mid)
            if (data.size.toLong() <= targetBytes) {
                lo = mid
                best = data
                bestQuality = mid
            } else {
                hi = mid
            }
        }
        return PhotoImageUtils.Encoded(best, bmp.width, bmp.height, bestQuality, true)
    }

    private fun isBackground(c: Int, refs: IntArray, count: Int, tol: Int): Boolean {
        if ((c ushr 24) < 128) return true
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        for (k in 0 until count) {
            val rc = refs[k]
            if (Math.abs(r - ((rc shr 16) and 0xFF)) <= tol &&
                Math.abs(g - ((rc shr 8) and 0xFF)) <= tol &&
                Math.abs(b - (rc and 0xFF)) <= tol
            ) {
                return true
            }
        }
        return false
    }

    /**
     * پس‌زمینه‌ی ساده را از لبه‌های عکس شروع می‌کند به پاک‌کردن و تا جایی ادامه می‌دهد که رنگ
     * شبیه رنگِ گوشه‌ها باشد. فقط به‌درد پس‌زمینه‌ی یکدست و ساده می‌خورد.
     */
    private fun removeBackground(bmp: Bitmap, l: Int, t: Int, r: Int, b: Int, tol: Int) {
        val w = bmp.width
        val h = bmp.height
        val rw = r - l
        val rh = b - t
        if (rw < 6 || rh < 6) return
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)

        // رنگ‌های مرجع: میانگین ۳×۳ پیکسل در هر چهار گوشه‌ی عکس
        val refs = IntArray(4)
        var refCount = 0
        for (k in 0 until 4) {
            val x0 = if (k % 2 == 0) l else r - 3
            val y0 = if (k < 2) t else b - 3
            var sr = 0
            var sg = 0
            var sb = 0
            var n = 0
            for (dy in 0 until 3) {
                for (dx in 0 until 3) {
                    val c = px[(y0 + dy) * w + (x0 + dx)]
                    if ((c ushr 24) >= 200) {
                        sr += (c shr 16) and 0xFF
                        sg += (c shr 8) and 0xFF
                        sb += c and 0xFF
                        n++
                    }
                }
            }
            if (n > 0) {
                refs[refCount] = (0xFF shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                refCount++
            }
        }

        val removed = BooleanArray(w * h)
        val queue = IntArray(rw * rh)
        var head = 0
        var tail = 0

        // شروع از لبه‌های عکس
        for (x in l until r) {
            val top = t * w + x
            val bottom = (b - 1) * w + x
            if (!removed[top] && isBackground(px[top], refs, refCount, tol)) {
                removed[top] = true
                queue[tail++] = top
            }
            if (!removed[bottom] && isBackground(px[bottom], refs, refCount, tol)) {
                removed[bottom] = true
                queue[tail++] = bottom
            }
        }
        for (y in t until b) {
            val left = y * w + l
            val right = y * w + (r - 1)
            if (!removed[left] && isBackground(px[left], refs, refCount, tol)) {
                removed[left] = true
                queue[tail++] = left
            }
            if (!removed[right] && isBackground(px[right], refs, refCount, tol)) {
                removed[right] = true
                queue[tail++] = right
            }
        }

        // گسترش به پیکسل‌های هم‌رنگ و به‌هم‌چسبیده
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            if (x > l) {
                val n = i - 1
                if (!removed[n] && isBackground(px[n], refs, refCount, tol)) {
                    removed[n] = true
                    queue[tail++] = n
                }
            }
            if (x < r - 1) {
                val n = i + 1
                if (!removed[n] && isBackground(px[n], refs, refCount, tol)) {
                    removed[n] = true
                    queue[tail++] = n
                }
            }
            if (y > t) {
                val n = i - w
                if (!removed[n] && isBackground(px[n], refs, refCount, tol)) {
                    removed[n] = true
                    queue[tail++] = n
                }
            }
            if (y < b - 1) {
                val n = i + w
                if (!removed[n] && isBackground(px[n], refs, refCount, tol)) {
                    removed[n] = true
                    queue[tail++] = n
                }
            }
        }

        // اگر تقریباً همه‌ی عکس پس‌زمینه تشخیص داده شد، دست نمی‌زنیم (حساسیت خیلی زیاد است)
        val total = rw * rh
        if (tail == 0 || tail.toDouble() > total * 0.97) return

        // لبه‌ی نرم: پیکسل‌های سوژه که کنار پس‌زمینه‌ی حذف‌شده‌اند کمی شفاف می‌شوند
        for (y in t until b) {
            for (x in l until r) {
                val i = y * w + x
                if (removed[i]) continue
                val touching = (x > l && removed[i - 1]) ||
                    (x < r - 1 && removed[i + 1]) ||
                    (y > t && removed[i - w]) ||
                    (y < b - 1 && removed[i + w])
                if (touching) px[i] = (150 shl 24) or (px[i] and 0x00FFFFFF)
            }
        }
        for (i in 0 until tail) {
            px[queue[i]] = 0
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    /** یک حاشیه‌ی سفید دور قسمت‌های دیدنی استیکر می‌کشد (تا روی هر زمینه‌ای خوانا باشد). */
    private fun addOutline(bmp: Bitmap, radius: Int) {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val inside = BooleanArray(w * h)
        var any = false
        for (i in px.indices) {
            if ((px[i] ushr 24) > 24) {
                inside[i] = true
                any = true
            }
        }
        if (!any) return
        val grown = dilate(inside, w, h, radius)
        var changed = false
        for (i in px.indices) {
            if (grown[i] && !inside[i]) {
                px[i] = Color.WHITE
                changed = true
            }
        }
        if (changed) bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    /** بزرگ‌کردنِ ناحیه‌ی true به اندازه‌ی radius پیکسل (افقی و بعد عمودی). */
    private fun dilate(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        val prefix = IntArray(maxOf(w, h) + 1)
        for (y in 0 until h) {
            val row = y * w
            prefix[0] = 0
            for (x in 0 until w) {
                prefix[x + 1] = prefix[x] + (if (src[row + x]) 1 else 0)
            }
            for (x in 0 until w) {
                val a = maxOf(0, x - radius)
                val b = minOf(w, x + radius + 1)
                tmp[row + x] = prefix[b] - prefix[a] > 0
            }
        }
        for (x in 0 until w) {
            prefix[0] = 0
            for (y in 0 until h) {
                prefix[y + 1] = prefix[y] + (if (tmp[y * w + x]) 1 else 0)
            }
            for (y in 0 until h) {
                val a = maxOf(0, y - radius)
                val b = minOf(h, y + radius + 1)
                out[y * w + x] = prefix[b] - prefix[a] > 0
            }
        }
        return out
    }
}

class PhotoStickerActivity : PhotoBatchActivity<StickerOptions>() {

    private lateinit var sizeChips: PhotoChips
    private lateinit var fitBox: LinearLayout
    private lateinit var fitChips: PhotoChips
    private lateinit var bgChips: PhotoChips
    private lateinit var toleranceBox: LinearLayout
    private lateinit var toleranceLabel: TextView
    private lateinit var outlineChips: PhotoChips
    private lateinit var previewImage: ImageView
    private var tolerance = 30
    private var previewBase: Bitmap? = null
    @Volatile private var previewCut: Bitmap? = null
    @Volatile private var previewCutFailed = false
    private var cutWarned = false
    private var baseToken = 0
    private var renderToken = 0

    override val usesDefaultPreview: Boolean = false

    override fun toolTitle(): String = "ساخت استیکر"

    override fun actionLabel(): String = "ساخت استیکرها"

    override fun resultHint(): String =
        "برای ایتا یا تلگرام، «اشتراک‌گذاری» را بزنید؛ دو روش دارد و اگر با روش ۱ استیکر نشد، روش ۲ را امتحان کنید. " +
            "یا «ذخیره در گالری» را بزنید و از خودِ گالری گوشی بفرستید. از سنجاق داخل ایتا نفرستید."

    override fun saveLabel(): String = "ذخیره در گالری"

    override fun performSave(list: List<PhotoResult>, onDone: (Int) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // اندروید ۹ و پایین‌تر: همان پوشه‌ی Downloads/آسان نت
            saveResults(list, onDone)
            return
        }
        saveResultsToGallery(list, true) { uris ->
            onDone(uris.size)
        }
    }

    override fun performShare(list: List<PhotoResult>) {
        StyledDialog.Builder(this)
            .setTitle("ارسال استیکر")
            .setMessage("اگر با روش ۱ استیکر نشد، روش ۲ را امتحان کنید.")
            .setItems(arrayOf("روش ۱: از طریق گالری", "روش ۲: به‌صورت فایل")) { _, which ->
                if (which == 0) {
                    shareViaGallery(list)
                } else {
                    shareAsFile(list)
                }
            }
            .show()
    }

    /** مثل اشتراک‌گذاری از خودِ گالری: اول در گالری ذخیره می‌شود و آدرسِ گالری به برنامه‌ی مقصد داده می‌شود. */
    private fun shareViaGallery(list: List<PhotoResult>) {
        saveResultsToGallery(list, false) { uris ->
            if (uris.isNotEmpty()) {
                PhotoFiles.shareUris(this, uris, "image/webp")
            } else {
                PhotoFiles.share(this, list.map { it.file }, "image/webp")
            }
        }
    }

    /** به‌صورت «فایل»؛ بعضی پیام‌رسان‌ها WebP را فقط وقتی به‌صورت فایل برسد استیکر حساب می‌کنند. */
    private fun shareAsFile(list: List<PhotoResult>) {
        PhotoFiles.share(this, list.map { it.file }, "application/octet-stream")
    }

    private fun updateToleranceLabel() {
        toleranceLabel.text = "حساسیت حذف پس‌زمینه: " + tolerance
    }

    private fun updateVisibility() {
        fitBox.visibility = if (sizeChips.selected == 0) View.VISIBLE else View.GONE
        toleranceBox.visibility = if (bgChips.selected == 2) View.VISIBLE else View.GONE
    }

    private fun onOptionChanged() {
        updateVisibility()
        refreshPreview()
    }

    private fun checkerDrawable(): BitmapDrawable {
        val cell = dp(10)
        val size = cell * 2
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.parseColor("#E5E7EB")
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.color = Color.parseColor("#F9FAFB")
        c.drawRect(0f, 0f, cell.toFloat(), cell.toFloat(), p)
        c.drawRect(cell.toFloat(), cell.toFloat(), size.toFloat(), size.toFloat(), p)
        val d = BitmapDrawable(resources, bmp)
        d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        return d
    }

    override fun buildOptions(container: LinearLayout) {
        val card = newCard(container, "تنظیمات استیکر")

        addLabel(card, "اندازه‌ی استیکر", 0)
        sizeChips = addChips(card, listOf("مربع ۵۱۲×۵۱۲ (پیشنهادی)", "نسبت اصلی عکس (ضلع بلند ۵۱۲)"), 0) { onOptionChanged() }

        fitBox = LinearLayout(this)
        fitBox.orientation = LinearLayout.VERTICAL
        addLabel(fitBox, "جای عکس در کادر", 14)
        fitChips = addChips(fitBox, listOf("کل عکس دیده شود", "پر کردن کادر (برش از وسط)"), 0) { onOptionChanged() }
        card.addView(fitBox, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))

        addLabel(card, "پس‌زمینه", 14)
        bgChips = addChips(card, listOf("نگه داشتن پس‌زمینه", "حذف هوشمند (دقیق)", "حذف پس‌زمینه‌ی ساده"), 0) { onOptionChanged() }
        addNote(
            card,
            "«حذف هوشمند» خودِ سوژه را تشخیص می‌دهد و لبه‌ها را دقیق و نرم می‌برد. بار اول برای دانلود مدل به اینترنت نیاز دارد؛ بعد از آن روی خودِ گوشی کار می‌کند.",
            4
        )

        toleranceBox = LinearLayout(this)
        toleranceBox.orientation = LinearLayout.VERTICAL
        toleranceLabel = PhotoUi.text(this, "", 14f, PhotoUi.color(this, R.color.text_main), true)
        toleranceBox.addView(toleranceLabel, LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP))
        toleranceBox.addView(
            PhotoUi.seekBar(this, 5, 80, tolerance) { v ->
                tolerance = v
                updateToleranceLabel()
                refreshPreview()
            },
            LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        )
        addNote(
            toleranceBox,
            "فقط برای پس‌زمینه‌ی ساده و یکدست خوب کار می‌کند. اگر بخشی از خودِ سوژه پاک شد، عدد را کم کنید؛ اگر پس‌زمینه ماند، زیاد کنید.",
            4
        )
        val tbLp = LinearLayout.LayoutParams(PhotoUi.MATCH, PhotoUi.WRAP)
        tbLp.topMargin = dp(10)
        card.addView(toleranceBox, tbLp)
        updateToleranceLabel()

        addLabel(card, "حاشیه", 14)
        outlineChips = addChips(card, listOf("بدون حاشیه", "حاشیه‌ی سفید دور استیکر"), 0) { onOptionChanged() }

        addNote(
            card,
            "خروجی WebP است؛ یک ضلعش دقیقاً ۵۱۲ پیکسل و حجمش کمتر از ۵۱۲ کیلوبایت. جاهای خالی شفاف می‌ماند.",
            12
        )

        // پیش‌نمایش ثابت بالای صفحه (با اسکرول‌کردن تنظیمات جابه‌جا نمی‌شود)
        previewImage = ImageView(this)
        previewImage.scaleType = ImageView.ScaleType.FIT_CENTER
        previewImage.background = checkerDrawable()
        pinned.addView(previewImage, LinearLayout.LayoutParams(PhotoUi.MATCH, pinnedHeight(0.3f, 140, 320)))
        pinned.visibility = View.GONE

        updateVisibility()
    }

    private fun currentOptions(): StickerOptions {
        return StickerOptions(
            sizeChips.selected == 0,
            fitChips.selected == 1,
            bgChips.selected == 2,
            tolerance,
            outlineChips.selected == 1,
            bgChips.selected == 1
        )
    }

    override fun onSourcesChanged() {
        val first = if (sources.isEmpty()) null else sources[0]
        baseToken++
        val token = baseToken
        previewCut = null
        previewCutFailed = false
        if (first == null) {
            previewBase = null
            pinned.visibility = View.GONE
            return
        }
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { PhotoImageUtils.decode(this@PhotoStickerActivity, first.uri, 700) }
            if (token == baseToken) {
                previewBase = bmp
                refreshPreview()
            }
        }
    }

    private fun refreshPreview() {
        val base = previewBase
        if (base == null) {
            pinned.visibility = View.GONE
            return
        }
        pinned.visibility = View.VISIBLE
        val options = currentOptions()
        renderToken++
        val token = renderToken
        lifecycleScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                try {
                    if (options.smart) {
                        if (previewCut == null && !previewCutFailed) {
                            val c = PhotoCutout.cut(applicationContext, base)
                            if (previewBase === base) {
                                if (c == null) previewCutFailed = true else previewCut = c
                            }
                        }
                        val cut = previewCut
                        if (cut != null) {
                            PhotoSticker.render(cut, options)
                        } else {
                            PhotoSticker.render(base, options.asSimple())
                        }
                    } else {
                        PhotoSticker.render(base, options)
                    }
                } catch (t: Throwable) {
                    null
                }
            }
            if (rendered != null && token == renderToken) {
                previewImage.setImageBitmap(rendered)
            }
            if (options.smart && previewCutFailed && !cutWarned) {
                cutWarned = true
                android.app.AlertDialog.Builder(this@PhotoStickerActivity)
                    .setTitle("تشخیص هوشمند انجام نشد")
                    .setMessage("بار اول برای دانلود مدل اینترنت لازم است. فعلاً روش ساده نمایش داده شد.\n\nعلت فنی:\n" + PhotoCutout.lastError)
                    .setPositiveButton("باشه", null)
                    .show()
            }
        }
    }

    override fun readOptions(): StickerOptions? {
        return currentOptions()
    }

    override fun processOne(source: PhotoSource, options: StickerOptions, index: Int): PhotoResult? {
        val decoded = PhotoImageUtils.decode(this, source.uri, 1100) ?: return null
        var smartFailed = false
        val sticker: Bitmap
        if (options.smart) {
            val cut = PhotoCutout.cut(applicationContext, decoded)
            if (cut != null) {
                sticker = PhotoSticker.render(cut, options)
                cut.recycle()
            } else {
                smartFailed = true
                sticker = PhotoSticker.render(decoded, options.asSimple())
            }
        } else {
            sticker = PhotoSticker.render(decoded, options)
        }
        decoded.recycle()
        val enc = PhotoSticker.encodeWithinSize(sticker, PhotoSticker.MAX_BYTES)
        val w = sticker.width
        val h = sticker.height
        sticker.recycle()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = PhotoFiles.newFile(this, "sticker_" + stamp + "_" + (index + 1) + ".webp")
        file.writeBytes(enc.bytes)
        var note = if (enc.reachedTarget) "" else "حجم این استیکر از ۵۱۲ کیلوبایت بیشتر شد."
        if (smartFailed) {
            note = (note + " تشخیص هوشمند انجام نشد (" + PhotoCutout.lastError + ")؛ با روش ساده ساخته شد.").trim()
        }
        return PhotoResult(file, file.name, "image/webp", source.name, source.sizeBytes, w, h, note)
    }
}
