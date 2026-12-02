package com.kafinet.asannet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/* بومِ لمسی «استودیو»: انتخاب لایه، کشیدن، و با دو انگشت بزرگ‌کردن و چرخاندن. */
class StudioView(context: Context) : View(context) {

    var doc: StudioDoc = StudioDoc()
    var selected: StudioLayer? = null
    var onSelect: ((StudioLayer?) -> Unit)? = null
    var onCommit: (() -> Unit)? = null

    /** ۰ خاموش، ۱ قلم، ۲ ماژیک، ۳ پاک‌کن نقاشی، ۴ پاک‌کن عکس، ۵ بازیابی عکس */
    var drawMode = 0
    var brushColor = 0xFF000000.toInt()
    var brushWidth = 24f

    /** لایه‌ای که خط روی آن کشیده می‌شود؛ اگر null بدهد (مثلاً لایه‌ی مناسب انتخاب نشده)، کاری انجام نمی‌شود. */
    var strokeTarget: ((Int) -> StudioLayer?)? = null
    private var activeStroke: StudioStroke? = null
    private var activeLayer: StudioLayer? = null

    private val density = resources.displayMetrics.density
    private var fit = 1f
    private var offX = 0f
    private var offY = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    private var changed = false
    private var pinching = false
    private var startDist = 1f
    private var startAngle = 0f
    private var startScale = 1f
    private var startRot = 0f
    private val slop = 8f * density

    init {
        selPaint.style = Paint.Style.STROKE
        selPaint.strokeWidth = 2f * density
        dotPaint.style = Paint.Style.FILL
    }

    private fun computeFit() {
        val pad = 10f * density
        val aw = Math.max(1f, width - 2 * pad)
        val ah = Math.max(1f, height - 2 * pad)
        fit = Math.min(aw / doc.w, ah / doc.h)
        offX = (width - doc.w * fit) / 2f
        offY = (height - doc.h * fit) / 2f
    }

    private fun drawChecker(c: Canvas, l: Float, t: Float, r: Float, b: Float) {
        val s = 10f * density
        var y = t
        var row = 0
        while (y < b) {
            var x = l
            var col = row % 2
            while (x < r) {
                paint.color = if (col % 2 == 0) 0xFFE5E7EB.toInt() else 0xFFF9FAFB.toInt()
                c.drawRect(x, y, Math.min(x + s, r), Math.min(y + s, b), paint)
                x += s
                col++
            }
            y += s
            row++
        }
    }

    override fun onDraw(canvas: Canvas) {
        computeFit()
        val pageL = offX
        val pageT = offY
        val pageR = offX + doc.w * fit
        val pageB = offY + doc.h * fit

        canvas.save()
        canvas.clipRect(pageL, pageT, pageR, pageB)
        if (Color.alpha(doc.bg) < 255) drawChecker(canvas, pageL, pageT, pageR, pageB)
        canvas.translate(offX, offY)
        canvas.scale(fit, fit)
        StudioRender.draw(canvas, doc.w, doc.h, doc.bg, doc.layers)
        canvas.restore()

        val s = selected
        if (s != null && doc.layers.contains(s)) {
            val color = if (s.locked) 0xFF9CA3AF.toInt() else 0xFF4F46E5.toInt()
            selPaint.color = color
            dotPaint.color = color
            canvas.save()
            canvas.translate(offX + s.cx * fit, offY + s.cy * fit)
            canvas.rotate(s.rotation)
            val hw = s.contentWidth() * s.scale * fit / 2f
            val hh = s.contentHeight() * s.scale * fit / 2f
            canvas.drawRect(-hw, -hh, hw, hh, selPaint)
            val r = 5f * density
            canvas.drawCircle(-hw, -hh, r, dotPaint)
            canvas.drawCircle(hw, -hh, r, dotPaint)
            canvas.drawCircle(-hw, hh, r, dotPaint)
            canvas.drawCircle(hw, hh, r, dotPaint)
            canvas.restore()
        }
    }

    private fun findHit(x: Float, y: Float): StudioLayer? {
        val slopDoc = 10f * density / fit
        for (i in doc.layers.indices.reversed()) {
            val l = doc.layers[i]
            if (l.visible && l.hit(x, y, slopDoc)) return l
        }
        return null
    }

    private fun dist(e: MotionEvent): Float {
        val dx = e.getX(1) - e.getX(0)
        val dy = e.getY(1) - e.getY(0)
        return Math.max(1f, Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat())
    }

    private fun angle(e: MotionEvent): Float {
        val dx = e.getX(1) - e.getX(0)
        val dy = e.getY(1) - e.getY(0)
        return Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun handleDrawTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                computeFit()
                activeStroke = null
                activeLayer = null
                val layer = strokeTarget?.invoke(drawMode)
                val holder = layer as? StudioStrokeHolder
                if (layer != null && holder != null) {
                    val mode = if (drawMode == 5) 2 else if (drawMode == 3 || drawMode == 4) 1 else 0
                    var color = brushColor
                    if (drawMode == 2) color = Color.argb(110, Color.red(color), Color.green(color), Color.blue(color))
                    val w = Math.max(0.5f, brushWidth / layer.scale)
                    val st = StudioStroke(color, w, mode)
                    val pt = layer.toLocal((e.x - offX) / fit, (e.y - offY) / fit)
                    st.add(pt[0], pt[1])
                    holder.strokes.add(st)
                    activeStroke = st
                    activeLayer = layer
                    invalidate()
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val st = activeStroke
                val layer = activeLayer
                if (st != null && layer != null && e.pointerCount == 1) {
                    val pt = layer.toLocal((e.x - offX) / fit, (e.y - offY) / fit)
                    val dx = pt[0] - st.pts[st.n - 2]
                    val dy = pt[1] - st.pts[st.n - 1]
                    if (dx * dx + dy * dy >= 0.25f) {
                        st.add(pt[0], pt[1])
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeStroke != null) {
                    activeStroke = null
                    activeLayer = null
                    onCommit?.invoke()
                }
            }
        }
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (drawMode != 0) return handleDrawTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                computeFit()
                val px = (e.x - offX) / fit
                val py = (e.y - offY) / fit
                val hit = findHit(px, py)
                if (hit !== selected) {
                    selected = hit
                    onSelect?.invoke(hit)
                }
                downX = e.x
                downY = e.y
                lastX = e.x
                lastY = e.y
                moved = false
                changed = false
                pinching = false
                invalidate()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val s = selected
                if (e.pointerCount == 2 && s != null) {
                    pinching = true
                    startDist = dist(e)
                    startAngle = angle(e)
                    startScale = s.scale
                    startRot = s.rotation
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val s = selected
                if (s != null && !s.locked) {
                    if (pinching && e.pointerCount >= 2) {
                        s.scale = (startScale * dist(e) / startDist).coerceIn(0.02f, 60f)
                        s.rotation = startRot + (angle(e) - startAngle)
                        changed = true
                        invalidate()
                    } else if (!pinching && e.pointerCount == 1) {
                        if (!moved) {
                            val dx0 = e.x - downX
                            val dy0 = e.y - downY
                            if (Math.sqrt((dx0 * dx0 + dy0 * dy0).toDouble()) < slop) return true
                            moved = true
                            lastX = e.x
                            lastY = e.y
                        }
                        s.cx += (e.x - lastX) / fit
                        s.cy += (e.y - lastY) / fit
                        lastX = e.x
                        lastY = e.y
                        changed = true
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (pinching) {
                    pinching = false
                    val idx = if (e.actionIndex == 0) 1 else 0
                    if (idx < e.pointerCount) {
                        lastX = e.getX(idx)
                        lastY = e.getY(idx)
                    }
                    moved = true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pinching = false
                if (changed) {
                    changed = false
                    onCommit?.invoke()
                }
            }
        }
        return true
    }
}
