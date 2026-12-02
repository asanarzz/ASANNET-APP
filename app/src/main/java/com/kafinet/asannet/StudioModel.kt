package com.kafinet.asannet

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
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

/** یک خط قلم یا پاک‌کن. mode: ۰ = رنگ، ۱ = پاک‌کن، ۲ = بازیابی (فقط روی عکس). نقطه‌ها به مختصاتِ خودِ لایه‌اند. */
class StudioStroke(val color: Int, val width: Float, val mode: Int) {
    var pts = FloatArray(64)
    var n = 0
    private var cachedPath: Path? = null
    private var cachedN = -1

    fun add(x: Float, y: Float) {
        if (n + 2 > pts.size) pts = pts.copyOf(pts.size * 2)
        pts[n] = x
        pts[n + 1] = y
        n += 2
    }

    @Synchronized
    fun path(): Path {
        val c = cachedPath
        if (c != null && cachedN == n) return c
        val p = Path()
        if (n >= 2) {
            p.moveTo(pts[0], pts[1])
            if (n == 2) {
                p.lineTo(pts[0] + 0.01f, pts[1])
            } else {
                var i = 2
                var px = pts[0]
                var py = pts[1]
                while (i + 1 < n) {
                    val x = pts[i]
                    val y = pts[i + 1]
                    p.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
                    px = x
                    py = y
                    i += 2
                }
                p.lineTo(px, py)
            }
        }
        cachedPath = p
        cachedN = n
        return p
    }
}

interface StudioStrokeHolder {
    val strokes: ArrayList<StudioStroke>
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
    var flipX = false
    var flipY = false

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
        o.flipX = flipX
        o.flipY = flipY
    }

    fun draw(canvas: Canvas) {
        if (!visible || alpha <= 0) return
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotation)
        canvas.scale(if (flipX) -scale else scale, if (flipY) -scale else scale)
        canvas.translate(-contentWidth() / 2f, -contentHeight() / 2f)
        drawContent(canvas, alpha)
        canvas.restore()
    }

    /** تبدیلِ نقطه‌ی بوم به مختصاتِ خودِ لایه (با در نظر گرفتن چرخش، اندازه و قرینه). */
    fun toLocal(x: Float, y: Float): FloatArray {
        val rad = Math.toRadians(rotation.toDouble())
        val dx = (x - cx).toDouble()
        val dy = (y - cy).toDouble()
        var lx = ((dx * Math.cos(rad) + dy * Math.sin(rad)) / scale).toFloat()
        var ly = ((-dx * Math.sin(rad) + dy * Math.cos(rad)) / scale).toFloat()
        if (flipX) lx = -lx
        if (flipY) ly = -ly
        return floatArrayOf(lx + contentWidth() / 2f, ly + contentHeight() / 2f)
    }

    /** آیا نقطه‌ی (x, y) روی بوم داخل این لایه است؟ */
    open fun hit(x: Float, y: Float, slop: Float): Boolean {
        val p = toLocal(x, y)
        val sl = slop / scale
        return p[0] >= -sl && p[0] <= contentWidth() + sl && p[1] >= -sl && p[1] <= contentHeight() + sl
    }
}

class StudioPhotoLayer(val bitmap: Bitmap) : StudioLayer(), StudioStrokeHolder {
    override val strokes = ArrayList<StudioStroke>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var shader: BitmapShader? = null

    override fun contentWidth(): Float = bitmap.width.toFloat()

    override fun contentHeight(): Float = bitmap.height.toFloat()

    private fun getShader(): BitmapShader {
        val s = shader
        if (s != null) return s
        val n = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader = n
        return n
    }

    override fun drawContent(canvas: Canvas, alphaValue: Int) {
        if (strokes.isEmpty()) {
            paint.alpha = alphaValue
            canvas.drawBitmap(bitmap, 0f, 0f, paint)
            return
        }
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val sc = canvas.saveLayerAlpha(0f, 0f, w, h, alphaValue)
        paint.alpha = 255
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        sp.style = Paint.Style.STROKE
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        for (st in strokes) {
            sp.strokeWidth = st.width
            if (st.mode == 1) {
                sp.shader = null
                sp.xfermode = clear
                sp.color = Color.BLACK
            } else {
                sp.xfermode = null
                sp.shader = getShader()
            }
            canvas.drawPath(st.path(), sp)
        }
        canvas.restoreToCount(sc)
    }

    override fun cloneLayer(): StudioLayer {
        val o = StudioPhotoLayer(bitmap)
        copyBaseTo(o)
        o.strokes.addAll(strokes)
        return o
    }
}

/** لایه‌ی نقاشی آزاد (قلم، ماژیک و پاک‌کن). خط‌ها برداری‌اند و در هر اندازه‌ی خروجی تیز می‌مانند. */
class StudioDrawLayer(private val w: Float, private val h: Float) : StudioLayer(), StudioStrokeHolder {
    override val strokes = ArrayList<StudioStroke>()

    override fun contentWidth(): Float = w

    override fun contentHeight(): Float = h

    /** با لمس روی بوم انتخاب نمی‌شود تا جلوی لایه‌های زیرش را نگیرد؛ از فهرست لایه‌ها انتخاب می‌شود. */
    override fun hit(x: Float, y: Float, slop: Float): Boolean = false

    override fun drawContent(canvas: Canvas, alphaValue: Int) {
        if (strokes.isEmpty()) return
        val sc = canvas.saveLayerAlpha(0f, 0f, w, h, alphaValue)
        val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        sp.style = Paint.Style.STROKE
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        for (st in strokes) {
            sp.strokeWidth = st.width
            if (st.mode == 1) {
                sp.xfermode = clear
                sp.color = Color.BLACK
            } else {
                sp.xfermode = null
                sp.color = st.color
            }
            canvas.drawPath(st.path(), sp)
        }
        canvas.restoreToCount(sc)
    }

    override fun cloneLayer(): StudioLayer {
        val o = StudioDrawLayer(w, h)
        copyBaseTo(o)
        o.strokes.addAll(strokes)
        return o
    }
}

/** اشکال: ۰ مستطیل، ۱ مستطیل گرد، ۲ دایره/بیضی، ۳ خط، ۴ فلش، ۵ ستاره */
class StudioShapeLayer(var kind: Int) : StudioLayer() {
    var w = 400f
    var h = 400f
    var fillColor = 0xFF4F46E5.toInt()
    var strokeColor = Color.WHITE
    var strokeWidth = 0f

    override fun contentWidth(): Float = Math.max(2f, w)

    override fun contentHeight(): Float = Math.max(2f, h)

    private fun withAlpha(c: Int, a: Int): Int =
        Color.argb(Color.alpha(c) * a / 255, Color.red(c), Color.green(c), Color.blue(c))

    private fun buildPath(): Path {
        val i = strokeWidth / 2f
        val ww = contentWidth()
        val hh = contentHeight()
        val l = i
        val t = i
        val r = Math.max(l + 1f, ww - i)
        val b = Math.max(t + 1f, hh - i)
        val p = Path()
        when (kind) {
            0 -> p.addRect(l, t, r, b, Path.Direction.CW)
            1 -> {
                val rad = Math.min(r - l, b - t) * 0.22f
                p.addRoundRect(RectF(l, t, r, b), rad, rad, Path.Direction.CW)
            }
            2 -> p.addOval(RectF(l, t, r, b), Path.Direction.CW)
            3 -> {
                val rad = (b - t) / 2f
                p.addRoundRect(RectF(l, t, r, b), rad, rad, Path.Direction.CW)
            }
            4 -> {
                val midY = (t + b) / 2f
                val shaft = (b - t) * 0.38f
                var headStart = r - (b - t) * 0.9f
                if (headStart < l + (r - l) * 0.4f) headStart = l + (r - l) * 0.4f
                p.moveTo(l, midY - shaft / 2f)
                p.lineTo(headStart, midY - shaft / 2f)
                p.lineTo(headStart, t)
                p.lineTo(r, midY)
                p.lineTo(headStart, b)
                p.lineTo(headStart, midY + shaft / 2f)
                p.lineTo(l, midY + shaft / 2f)
                p.close()
            }
            else -> {
                val cxx = (l + r) / 2f
                val cyy = (t + b) / 2f
                val rx = (r - l) / 2f
                val ry = (b - t) / 2f
                for (k in 0 until 10) {
                    val ang = Math.toRadians(-90.0 + k * 36.0)
                    val rr = if (k % 2 == 0) 1f else 0.42f
                    val x = cxx + rx * rr * Math.cos(ang).toFloat()
                    val y = cyy + ry * rr * Math.sin(ang).toFloat()
                    if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
        }
        return p
    }

    override fun drawContent(canvas: Canvas, alphaValue: Int) {
        val path = buildPath()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (Color.alpha(fillColor) > 0) {
            p.style = Paint.Style.FILL
            p.color = withAlpha(fillColor, alphaValue)
            canvas.drawPath(path, p)
        }
        if (strokeWidth > 0f) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = strokeWidth
            p.strokeJoin = Paint.Join.ROUND
            p.color = withAlpha(strokeColor, alphaValue)
            canvas.drawPath(path, p)
        }
    }

    override fun cloneLayer(): StudioLayer {
        val o = StudioShapeLayer(kind)
        copyBaseTo(o)
        o.w = w
        o.h = h
        o.fillColor = fillColor
        o.strokeColor = strokeColor
        o.strokeWidth = strokeWidth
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
    var glow = false
    var glowColor = 0xFF22D3EE.toInt()
    var useGradient = false
    var gradEnd = 0xFF9CA3AF.toInt()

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
        if (useGradient) {
            p.shader = LinearGradient(0f, 0f, 0f, Math.max(1f, l.height.toFloat()), color, gradEnd, Shader.TileMode.CLAMP)
            p.color = Color.WHITE
            p.alpha = alphaValue
        } else {
            p.shader = null
            p.color = Color.argb(
                Color.alpha(color) * alphaValue / 255,
                Color.red(color), Color.green(color), Color.blue(color)
            )
        }
        val glowArgb = Color.argb(
            Color.alpha(glowColor) * alphaValue / 255,
            Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)
        )
        if (glow) {
            p.setShadowLayer(sizePx * 0.3f, 0f, 0f, glowArgb)
            l.draw(canvas)
            p.setShadowLayer(sizePx * 0.1f, 0f, 0f, glowArgb)
        } else if (shadow) {
            p.setShadowLayer(sizePx * 0.08f, sizePx * 0.05f, sizePx * 0.05f, Color.argb(170 * alphaValue / 255, 0, 0, 0))
        } else {
            p.clearShadowLayer()
        }
        l.draw(canvas)
        p.clearShadowLayer()
        p.shader = null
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
        o.glow = glow
        o.glowColor = glowColor
        o.useGradient = useGradient
        o.gradEnd = gradEnd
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
