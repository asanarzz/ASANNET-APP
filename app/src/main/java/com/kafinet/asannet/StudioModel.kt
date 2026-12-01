package com.kafinet.asannet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint

/* ===================================================================
 *  مدل «استودیو»: هر چیزِ روی بوم (عکس، متن، ایموجی) یک لایه‌ی مستقل است
 *  و همیشه قابل ویرایش می‌ماند. هیچ چیزی روی عکس اصلی نقاشی نمی‌شود.
 * =================================================================== */

object StudioIds {
    private var counter = 0L

    @Synchronized
    fun next(): Long {
        counter++
        return counter
    }
}

abstract class StudioLayer {
    var id: Long = StudioIds.next()
    var name: String = ""

    /** مرکز لایه روی بوم (به پیکسلِ بوم). */
    var cx = 0f
    var cy = 0f
    var scale = 1f

    /** چرخش به درجه (ساعت‌گرد). */
    var rotation = 0f

    /** شفافیت ۰ تا ۲۵۵. */
    var alpha = 255
    var visible = true
    var locked = false

    abstract fun contentWidth(): Float
    abstract fun contentHeight(): Float
    protected abstract fun drawContent(canvas: Canvas, alphaValue: Int)
    abstract fun cloneLayer(): StudioLayer

    protected fun copyBaseTo(o: StudioLayer) {
        o.id = id
        o.name = name
        o.cx = cx
        o.cy = cy
        o.scale = scale
        o.rotation = rotation
        o.alpha = alpha
        o.visible = visible
        o.locked = locked
    }

    fun draw(canvas: Canvas) {
        if (!visible || alpha <= 0) return
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotation)
        canvas.scale(scale, scale)
        canvas.translate(-contentWidth() / 2f, -contentHeight() / 2f)
        drawContent(canvas, alpha)
        canvas.restore()
    }

    /** آیا نقطه‌ی (x, y) روی بوم داخل این لایه است؟ */
    fun hit(x: Float, y: Float, slop: Float): Boolean {
        val rad = Math.toRadians(rotation.toDouble())
        val dx = (x - cx).toDouble()
        val dy = (y - cy).toDouble()
        val lx = ((dx * Math.cos(rad) + dy * Math.sin(rad)) / scale).toFloat()
        val ly = ((-dx * Math.sin(rad) + dy * Math.cos(rad)) / scale).toFloat()
        val hw = contentWidth() / 2f + slop / scale
        val hh = contentHeight() / 2f + slop / scale
        return Math.abs(lx) <= hw && Math.abs(ly) <= hh
    }
}

class StudioPhotoLayer(val bitmap: Bitmap) : StudioLayer() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun contentWidth(): Float = bitmap.width.toFloat()

    override fun contentHeight(): Float = bitmap.height.toFloat()

    override fun drawContent(canvas: Canvas, alphaValue: Int) {
        paint.alpha = alphaValue
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
    }

    override fun cloneLayer(): StudioLayer {
        val o = StudioPhotoLayer(bitmap)
        copyBaseTo(o)
        return o
    }
}

/** متن (فارسی و انگلیسی) و ایموجی. شکل‌دهی حروف فارسی و راست‌به‌چپ را خودِ اندروید درست انجام می‌دهد. */
class StudioTextLayer(var text: String) : StudioLayer() {
    var fontKey: String = StudioFonts.KEY_FA_DEFAULT
    var face: Typeface = Typeface.DEFAULT
    var sizePx = 80f
    var color = Color.BLACK

    /** ۰ = وسط، ۱ = راست‌چین، ۲ = چپ‌چین */
    var alignMode = 0
    var boxWidth = 800f
    var outlineWidth = 0f
    var outlineColor = Color.BLACK
    var shadow = false

    private var cached: StaticLayout? = null
    private var cachedKey = ""

    private fun buildLayout(): StaticLayout {
        val key = text + "|" + sizePx + "|" + boxWidth + "|" + alignMode + "|" + System.identityHashCode(face)
        val old = cached
        if (old != null && key == cachedKey) return old
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.textSize = sizePx
        tp.typeface = face
        val t = if (text.isEmpty()) " " else text
        val rtl = TextDirectionHeuristics.FIRSTSTRONG_RTL.isRtl(t, 0, t.length)
        val alignment = when (alignMode) {
            1 -> if (rtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
            2 -> if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val built = StaticLayout.Builder.obtain(t, 0, t.length, tp, Math.max(20, boxWidth.toInt()))
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setIncludePad(false)
            .build()
        cached = built
        cachedKey = key
        return built
    }

    override fun contentWidth(): Float = Math.max(20f, boxWidth)

    override fun contentHeight(): Float = buildLayout().height.toFloat().coerceAtLeast(10f)

    override fun drawContent(canvas: Canvas, alphaValue: Int) {
        val l = buildLayout()
        val p = l.paint
        if (outlineWidth > 0f) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = outlineWidth
            p.strokeJoin = Paint.Join.ROUND
            p.clearShadowLayer()
            p.color = Color.argb(
                Color.alpha(outlineColor) * alphaValue / 255,
                Color.red(outlineColor), Color.green(outlineColor), Color.blue(outlineColor)
            )
            l.draw(canvas)
        }
        p.style = Paint.Style.FILL
        p.color = Color.argb(
            Color.alpha(color) * alphaValue / 255,
            Color.red(color), Color.green(color), Color.blue(color)
        )
        if (shadow) {
            p.setShadowLayer(sizePx * 0.08f, sizePx * 0.05f, sizePx * 0.05f, Color.argb(170 * alphaValue / 255, 0, 0, 0))
        } else {
            p.clearShadowLayer()
        }
        l.draw(canvas)
        p.clearShadowLayer()
    }

    override fun cloneLayer(): StudioLayer {
        val o = StudioTextLayer(text)
        copyBaseTo(o)
        o.fontKey = fontKey
        o.face = face
        o.sizePx = sizePx
        o.color = color
        o.alignMode = alignMode
        o.boxWidth = boxWidth
        o.outlineWidth = outlineWidth
        o.outlineColor = outlineColor
        o.shadow = shadow
        return o
    }
}

class StudioSnapshot(
    val w: Int,
    val h: Int,
    val bg: Int,
    val layers: List<StudioLayer>,
    val selectedId: Long
)

class StudioDoc {
    var w = 1080
    var h = 1080
    var bg = Color.WHITE
    val layers = ArrayList<StudioLayer>()

    fun snapshot(selectedId: Long): StudioSnapshot {
        val copy = ArrayList<StudioLayer>()
        for (l in layers) copy.add(l.cloneLayer())
        return StudioSnapshot(w, h, bg, copy, selectedId)
    }

    fun restore(s: StudioSnapshot) {
        w = s.w
        h = s.h
        bg = s.bg
        layers.clear()
        for (l in s.layers) layers.add(l.cloneLayer())
    }
}

object StudioRender {
    fun draw(canvas: Canvas, w: Int, h: Int, bg: Int, layers: List<StudioLayer>) {
        if (Color.alpha(bg) > 0) {
            val p = Paint()
            p.color = bg
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
        for (l in layers) l.draw(canvas)
    }
}
