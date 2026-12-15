package com.kafinet.asannet

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val FULL = ViewGroup.LayoutParams.MATCH_PARENT
private const val FIT = ViewGroup.LayoutParams.WRAP_CONTENT

class DownloadsAdapter(
    private val onClick: (DownloadRecord, DownloadStatus) -> Unit,
    private val onToggle: (DownloadRecord, DownloadStatus) -> Unit,
    private val onRemove: (DownloadRecord) -> Unit
) : RecyclerView.Adapter<DownloadsAdapter.Holder>() {

    private var items: List<Pair<DownloadRecord, DownloadStatus>> = emptyList()
    private val samples = HashMap<Long, Pair<Long, Long>>() // id -> (بایت، زمان)
    private val speeds = HashMap<Long, Long>()
    private val dateFormat = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.US)

    class Holder(
        root: View, val state: TextView, val name: TextView, val video: ImageView, val ext: TextView,
        val bar: LinearLayout, val stats: TextView, val date: TextView
    ) : RecyclerView.ViewHolder(root)

    fun updateItems(newItems: List<Pair<DownloadRecord, DownloadStatus>>) {
        val now = SystemClock.elapsedRealtime()
        newItems.forEach { (record, status) ->
            val old = samples[record.downloadId]
            if (old != null && now - old.second >= 500) {
                speeds[record.downloadId] = maxOf(0L, (status.bytesDownloaded - old.first) * 1000 / (now - old.second))
            }
            if (old == null || now - old.second >= 500) samples[record.downloadId] = status.bytesDownloaded to now
        }
        items = newItems
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val context = parent.context
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun text(size: Float, color: Int) = TextView(context).apply {
            textSize = size
            setTextColor(color)
        }

        val root = LinearLayout(context)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_LTR
        root.layoutParams = RecyclerView.LayoutParams(FULL, FIT)
        root.setPadding(dp(12), dp(14), dp(12), dp(6))

        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        val state = text(12f, 0)
        state.gravity = Gravity.CENTER
        row.addView(state, LinearLayout.LayoutParams(dp(28), dp(28)))

        val name = text(15f, 0xFF111111.toInt())
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.MIDDLE
        val nameParams = LinearLayout.LayoutParams(0, FIT, 1f)
        nameParams.setMargins(dp(14), 0, dp(10), 0)
        row.addView(name, nameParams)

        val video = ImageView(context)
        video.setImageResource(R.drawable.ic_video)
        video.setColorFilter(0xFF9C27B0.toInt())
        row.addView(video, LinearLayout.LayoutParams(dp(26), dp(26)))
        val ext = text(11f, 0xFF9C27B0.toInt())
        row.addView(ext)
        root.addView(row, LinearLayout.LayoutParams(FULL, FIT))

        val bar = LinearLayout(context)
        bar.setPadding(dp(8), dp(6), dp(8), dp(6))
        val stats = text(12f, 0xFF111111.toInt())
        bar.addView(stats, LinearLayout.LayoutParams(0, FIT, 1f))
        val date = text(12f, 0xFF111111.toInt())
        bar.addView(date)
        val barParams = LinearLayout.LayoutParams(FULL, FIT)
        barParams.topMargin = dp(10)
        root.addView(bar, barParams)

        return Holder(root, state, name, video, ext, bar, stats, date)
    }

    private fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2fg", bytes / 1073741824.0)
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.1fm", bytes / 1048576.0)
        else -> "${bytes / 1024}k"
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val (record, status) = items[position]
        val done = status.state == DownloadState.SUCCESSFUL || status.state == DownloadState.UNKNOWN
        val running = status.state == DownloadState.RUNNING || status.state == DownloadState.PENDING

        val color = if (done || running) 0xFF64AA14.toInt() else 0xFFE53935.toInt() // سبز: در حال دانلود/تموم‌شده، قرمز: متوقف
        holder.state.text = if (done) "✓" else if (running) "❚❚" else "■"
        holder.state.setTextColor(color)
        holder.state.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke((2 * holder.itemView.resources.displayMetrics.density).toInt(), color)
        }
        holder.state.setOnClickListener { if (done) onClick(record, status) else onToggle(record, status) }

        holder.name.text = record.title

        val file = record.path.ifBlank { record.url }.substringBefore('?')
        val extension = file.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        val isVideo = record.mime.startsWith("video") || extension in setOf("mp4", "mkv", "avi", "webm", "mov")
        holder.video.visibility = if (isVideo) View.VISIBLE else View.GONE
        holder.ext.visibility = if (isVideo) View.GONE else View.VISIBLE
        holder.ext.text = extension.take(4).uppercase()

        val total = status.bytesTotal
        val got = status.bytesDownloaded
        val percent = if (total > 0) (got * 100 / total).toInt().coerceIn(0, 100) else 0
        val amount = if (total > 0) "${size(got)} / ${size(total)}" else size(got)
        holder.stats.text = when {
            done -> size(maxOf(total, got))
            running && status.message.contains("انتظار") -> "$amount • ${status.message}"
            running -> "$amount • ${size(speeds[record.downloadId] ?: 0L)}B/s • $percent%"
            status.state == DownloadState.FAILED -> "$amount • ${status.message.ifBlank { "ناموفق" }}"
            status.state == DownloadState.PAUSED -> "$amount • متوقف"
            else -> amount
        }
        holder.date.text = dateFormat.format(Date(record.timestamp))

        // دانلود چندتکه‌ای: هر تکه جدا پر می‌شه (مثل ADM)؛ وگرنه یه نوار ساده
        val parts = status.segments.split("|")
        val pieces = if (!done && parts.size == 3) parts[2].split(",").mapNotNull { it.toLongOrNull() } else emptyList()
        holder.bar.background = if (pieces.size > 1 && total > 0) {
            SegmentBar(pieces, (total + pieces.size - 1) / pieces.size, total)
        } else {
            val fill = ClipDrawable(ColorDrawable(0xFFB9DD8F.toInt()), Gravity.LEFT, ClipDrawable.HORIZONTAL)
            fill.level = if (done) 0 else percent * 100
            val base = ColorDrawable(if (done) 0xFF64AA14.toInt() else 0xFFF1F1F1.toInt())
            LayerDrawable(arrayOf(base, fill))
        }

        holder.itemView.setOnClickListener { if (done) onClick(record, status) else onToggle(record, status) }
        holder.itemView.setOnLongClickListener { onRemove(record); true }
    }
}

/** نوار پیشرفتِ تکه‌تکه مثل ADM: هر تکه جدا از اول خودش پر می‌شه. */
private class SegmentBar(private val done: List<Long>, private val chunk: Long, private val total: Long) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val gap = 4f
        val count = done.size
        val width = (bounds.width() - gap * (count - 1)) / count
        for (i in 0 until count) {
            val length = minOf(chunk, total - i * chunk).coerceAtLeast(1L)
            val left = bounds.left + i * (width + gap)
            paint.color = 0xFFE2E2E8.toInt()
            canvas.drawRect(left, bounds.top.toFloat(), left + width, bounds.bottom.toFloat(), paint)
            paint.color = 0xFF7CC24A.toInt()
            val filled = width * (done[i].toFloat() / length).coerceIn(0f, 1f)
            canvas.drawRect(left, bounds.top.toFloat(), left + filled, bounds.bottom.toFloat(), paint)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
