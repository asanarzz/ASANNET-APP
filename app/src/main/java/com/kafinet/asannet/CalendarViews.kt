package com.kafinet.asannet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** حلقه‌ی پیشرفت ساده (هفته / ماه / فصل / سال) در صفحه‌ی تبدیل تاریخ */
class CalRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    /** عددی بین 0 و 1 */
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    init {
        val color = ContextCompat.getColor(context, R.color.primary)
        progressPaint.color = color
        trackPaint.color = (color and 0x00FFFFFF) or 0x33000000
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = min(width, height) * 0.13f
        trackPaint.strokeWidth = stroke
        progressPaint.strokeWidth = stroke
        val inset = stroke / 2f
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawOval(rect, trackPaint)
        if (progress > 0f) {
            canvas.drawArc(rect, -90f, 360f * progress, false, progressPaint)
        }
    }
}

/** شکل ماه (هلال/بدر…) بر اساس مرحله‌ی ماه: 0 = ماه نو، 0.5 = ماه کامل */
class CalMoonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3A3950") }
    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5F1D8") }
    private val path = Path()
    private val rect = RectF()
    private val termRect = RectF()

    var phase: Double = 0.0
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = min(width, height) / 2f - 1f
        if (r <= 0f) return
        val cx = width / 2f
        val cy = height / 2f

        canvas.drawCircle(cx, cy, r, darkPaint)

        val k = cos(2.0 * PI * phase).toFloat()   // 1 = ماه نو ... -1 = ماه کامل
        val w = max(abs(k) * r, 0.5f)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        termRect.set(cx - w, cy - r, cx + w, cy + r)

        path.reset()
        if (phase < 0.5) {
            // رو به بدر: سمت راست روشن است
            path.arcTo(rect, -90f, 180f)
            if (k > 0f) path.arcTo(termRect, 90f, -180f) else path.arcTo(termRect, 90f, 180f)
        } else {
            // رو به هلال: سمت چپ روشن است
            path.arcTo(rect, 90f, 180f)
            if (k > 0f) path.arcTo(termRect, 270f, -180f) else path.arcTo(termRect, 270f, 180f)
        }
        path.close()
        canvas.drawPath(path, litPaint)
    }
}
