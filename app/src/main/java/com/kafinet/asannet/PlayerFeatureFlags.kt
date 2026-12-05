package com.kafinet.asannet

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.TrackSelectionOverride
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * کلیدهای روشن/خاموش قابلیت‌های پخش‌کننده‌ی تلویزیون و رادیو (شمارنده‌ی حجم مصرفی و انتخاب کیفیت).
 * مقدارها از فایل player_settings.json (کنار content.json در مخزن) خوانده می‌شوند و از پنل مدیریت عوض می‌شوند.
 * پیش‌فرضِ همه‌ی کلیدها «روشن» است — اگه فایل هنوز ساخته نشده یا اینترنت نبود، آخرین مقدار ذخیره‌شده
 * (و اگه هیچ مقداری ذخیره نشده بود، روشن) استفاده می‌شود.
 */
object PlayerFeatureFlags {

    data class Flags(
        val tvUsageMeter: Boolean = true,
        val tvQuality: Boolean = true,
        val radioUsageMeter: Boolean = true,
        val radioQuality: Boolean = true
    )

    private const val PREFS = "player_feature_flags"
    private const val FILE_NAME = "player_settings.json"
    private val mainHandler = Handler(Looper.getMainLooper())

    /** آخرین مقدار ذخیره‌شده روی گوشی (فوری، بدون اینترنت). */
    fun cached(context: Context): Flags {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Flags(
            tvUsageMeter = p.getBoolean("tvUsageMeter", true),
            tvQuality = p.getBoolean("tvQuality", true),
            radioUsageMeter = p.getBoolean("radioUsageMeter", true),
            radioQuality = p.getBoolean("radioQuality", true)
        )
    }

    /**
     * مقدار تازه را از GitHub می‌گیرد، ذخیره می‌کند و روی نخ اصلی به onDone می‌دهد.
     * اگه گرفتن مقدار ناموفق بود، onDone صدا زده نمی‌شود (مقدار قبلی معتبر می‌ماند).
     */
    fun refresh(context: Context, onDone: (Flags) -> Unit) {
        val app = context.applicationContext
        val base = app.getString(R.string.remote_content_url)
        if (base.isBlank()) return
        val url = base.substringBeforeLast('/') + "/" + FILE_NAME + "?t=" + System.currentTimeMillis()
        thread {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 4000
                c.readTimeout = 4000
                c.requestMethod = "GET"
                c.useCaches = false
                if (c.responseCode != HttpURLConnection.HTTP_OK) return@thread
                val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val o = JSONObject(text)
                val flags = Flags(
                    tvUsageMeter = o.optBoolean("tvUsageMeter", true),
                    tvQuality = o.optBoolean("tvQuality", true),
                    radioUsageMeter = o.optBoolean("radioUsageMeter", true),
                    radioQuality = o.optBoolean("radioQuality", true)
                )
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean("tvUsageMeter", flags.tvUsageMeter)
                    .putBoolean("tvQuality", flags.tvQuality)
                    .putBoolean("radioUsageMeter", flags.radioUsageMeter)
                    .putBoolean("radioQuality", flags.radioQuality)
                    .apply()
                mainHandler.post { onDone(flags) }
            } catch (_: Exception) {
                // اینترنت یا فایل در دسترس نبود — مقدار ذخیره‌شده‌ی قبلی می‌ماند
            }
        }
    }
}

/** نمایش حجم و سرعت مصرف به‌صورت خوانا. */
object DataUsageFormat {

    fun bytes(b: Long): String {
        val v = b.coerceAtLeast(0L).toDouble()
        return when {
            v < 1024.0 -> "%d B".format(v.toLong())
            v < 1024.0 * 1024.0 -> "%.0f KB".format(v / 1024.0)
            v < 1024.0 * 1024.0 * 1024.0 -> "%.2f MB".format(v / (1024.0 * 1024.0))
            else -> "%.2f GB".format(v / (1024.0 * 1024.0 * 1024.0))
        }
    }

    /** سرعت مصرف: بایت در ثانیه → «KB/s» یا «MB/s». */
    fun rate(bytesPerSec: Long): String {
        val v = bytesPerSec.coerceAtLeast(0L).toDouble()
        return if (v < 1024.0 * 1024.0) "%.0f KB/s".format(v / 1024.0) else "%.2f MB/s".format(v / (1024.0 * 1024.0))
    }
}

/** سرعت لحظه‌ای مصرف را از روی تغییر مجموع بایت‌ها در چند ثانیه‌ی اخیر حساب می‌کند. */
class UsageRateMeter {
    private var lastTotal = 0L
    private var lastTime = 0L
    private var smoothed = 0.0

    fun update(total: Long, nowMs: Long = System.currentTimeMillis()): Long {
        if (lastTime == 0L) {
            lastTotal = total
            lastTime = nowMs
            return 0L
        }
        val dt = (nowMs - lastTime) / 1000.0
        if (dt <= 0.0) return smoothed.toLong()
        val inst = (total - lastTotal).coerceAtLeast(0L) / dt
        smoothed = if (smoothed == 0.0) inst else smoothed * 0.6 + inst * 0.4
        lastTotal = total
        lastTime = nowMs
        return smoothed.toLong()
    }
}

/**
 * گزینه‌ی کیفیت (تصویر یا صدا) که از خودِ استریم خوانده شده.
 * label برای نمایش، override برای اعمال روی پخش‌کننده؛ override=null یعنی «خودکار».
 */
data class QualityOption(val label: String, val override: TrackSelectionOverride?)
