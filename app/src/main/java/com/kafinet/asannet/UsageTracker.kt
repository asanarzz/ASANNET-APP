package com.kafinet.asannet

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/**
 * آمار استفاده: کاربر کجا رفته، چقدر مانده و چه چیزی را باز یا پخش کرده.
 * رویدادها اول روی گوشی در صف می‌مانند و بعد به Supabase فرستاده می‌شوند (اگر اینترنت نبود، دفعه‌ی بعد).
 */
object UsageTracker {

    private const val PREFS = "usage_tracker"
    private const val KEY_QUEUE = "queue"
    private const val MAX_QUEUE = 1000
    private const val SPLIT_MS = 5 * 60 * 1000L
    private const val POLL_MS = 10 * 1000L
    private const val KEY_DOWNLOADS = "seen_downloads"

    private class Session(
        val kind: String,
        val section: String,
        val screen: String,
        val title: String
    ) {
        val id: String = UUID.randomUUID().toString()
        val startWall = System.currentTimeMillis()
        var startUp = SystemClock.elapsedRealtime()
        // زمانِ قبل از مکث‌های کوتاه
        var doneMs = 0L
        var stoppedAt = 0L
        fun totalMs() = doneMs + (SystemClock.elapsedRealtime() - startUp)
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    private var screenSession: Session? = null
    private var screenOwner = 0
    private val playing = mutableMapOf<String, Session>()
    private val stopped = mutableMapOf<String, Session>()
    private var lastSection = "صفحه اصلی"

    private val screenNames = mapOf(
        "MainActivity" to "صفحه اصلی",
        "CategoryListActivity" to "فهرست",
        "NewsActivity" to "اخبار",
        "PdfViewerActivity" to "فایل PDF",
        "ImageViewerActivity" to "عکس",
        "GalleryDetailActivity" to "گالری",
        "MediaDetailActivity" to "جزئیات",
        "VideoDetailActivity" to "صفحه‌ی فیلم",
        "VideoPlayerActivity" to "تماشای ویدیو",
        "ExoPlayerActivity" to "پخش زنده/ویدیو",
        "M3uPlaylistActivity" to "فهرست کانال‌ها",
        "WebViewActivity" to "صفحه‌ی وب",
        "RadioPlayerActivity" to "پخش‌کننده‌ی صدا",
        "MusicPlayerActivity" to "پخش‌کننده‌ی موزیک"
    )

    // صفحه‌هایی که بخش مستقل خودشان هستند (بقیه زیرِ آخرین بخشِ بازشده حساب می‌شوند)
    private val ownSections = mapOf(
        "MainActivity" to "صفحه اصلی",
        "AdsActivity" to "تبلیغات",
        "PollsActivity" to "نظرسنجی",
        "PollDetailActivity" to "نظرسنجی",
        "CreatePollActivity" to "نظرسنجی",
        "PhotoStudioActivity" to "استودیو عکس",
        "PhotoHubActivity" to "عکس",
        "PhotoToolsActivity" to "عکس",
        "PhotoResizeActivity" to "عکس",
        "PhotoIdActivity" to "عکس",
        "PhotoConvertActivity" to "عکس",
        "PhotoPdfActivity" to "عکس",
        "PhotoEditorActivity" to "عکس",
        "PhotoWatermarkActivity" to "عکس",
        "PhotoStickerActivity" to "عکس",
        "PhotoStoryActivity" to "عکس",
        "AdDetailActivity" to "تبلیغات",
        "PostAdActivity" to "تبلیغات",
        "MyAdsActivity" to "تبلیغات",
        "AdImageViewerActivity" to "تبلیغات",
        "FileManagerActivity" to "مدیریت فایل",
        "DownloadsActivity" to "دانلودها",
        "LocalCastActivity" to "پخش روی تلویزیون",
        "CalendarActivity" to "تقویم",
        "DateConverterActivity" to "تبدیل تاریخ",
        "AlarmsActivity" to "زنگ هشدار",
        "RemindersActivity" to "یادآورها",
        "SettingsActivity" to "تنظیمات",
        "SupportActivity" to "پشتیبانی",
        "ChatActivity" to "گفتگو",
        "ChatsActivity" to "گفتگو",
        "SubmitDocumentsActivity" to "ارسال مدارک",
        "ReferralActivity" to "معرفی به دوستان",
        "AboutActivity" to "درباره",
        "ContactActivity" to "تماس با ما"
    )

    // عنوان این صفحه‌ها خصوصی است و ثبت نمی‌شود
    private val noTitle = setOf("ChatActivity", "ChatsActivity", "SupportActivity", "SubmitDocumentsActivity")
    private val ignored = setOf("SplashActivity", "RegistrationActivity", "ForgotPasswordActivity")

    fun install(app: Application) {
        appContext = app
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                startScreen(activity)
                flush()
            }

            override fun onActivityPaused(activity: Activity) {
                if (screenOwner == System.identityHashCode(activity)) {
                    endScreen()
                    flush()
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        main.postDelayed(object : Runnable {
            override fun run() {
                splitLongSessions()
                main.postDelayed(this, SPLIT_MS)
            }
        }, SPLIT_MS)
        // وضعیت رادیو، موزیک و دانلودها از بیرون خوانده می‌شود تا به کد خودشان دست نخورد
        main.post(object : Runnable {
            override fun run() {
                checkPlayers()
                checkDownloads()
                main.postDelayed(this, POLL_MS)
            }
        })
    }

    private fun checkPlayers() {
        playback("رادیو و صدا", RadioPlayerService.currentTitle, RadioPlayerService.isPlayingNow)
        playback(
            "موزیک",
            MusicPlayerService.queueTitles.getOrNull(MusicPlayerService.currentIndex) ?: "موزیک",
            MusicPlayerService.isPlayingNow
        )
    }

    private fun checkDownloads() {
        val context = appContext ?: return
        try {
            val records = AppDownloadManager.getAllRecords(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val seen = prefs.getStringSet(KEY_DOWNLOADS, null)
            val now = records.map { it.downloadId.toString() }.toSet()
            // بار اول، دانلودهای قدیمی ثبت نمی‌شوند
            if (seen != null) {
                records.filter { it.downloadId.toString() !in seen }
                    .forEach { save(Session("دانلود", lastSection, "دانلود", it.title), 0) }
            }
            if (seen != now) prefs.edit().putStringSet(KEY_DOWNLOADS, now).apply()
        } catch (e: Exception) {
            // آمار نباید برنامه را خراب کند
        }
    }

    private fun startScreen(activity: Activity) {
        endScreen()
        val name = activity.javaClass.simpleName
        if (name in ignored) return
        val intent = activity.intent
        val label = intent?.getStringExtra(CategoryListActivity.EXTRA_LABEL).orEmpty()

        // «مشاهده‌ی همه» در بخش فیلم
        val grid = intent?.getStringExtra("extra_grid")
        val section = when {
            name == "CategoryListActivity" && grid != null -> "فیلم"
            name == "CategoryListActivity" && label.isNotBlank() -> label
            name == "NewsActivity" ->
                if (intent?.getBooleanExtra(NewsActivity.EXTRA_POWER, false) == true) "خاموشی برق" else "اخبار"
            name == "RadioPlayerActivity" && lastSection == "صفحه اصلی" -> "رادیو"
            else -> ownSections[name] ?: lastSection
        }
        lastSection = section

        var title = ""
        if (name !in noTitle && name !in ownSections.keys && name != "NewsActivity" && name != "CategoryListActivity") {
            title = intent?.getStringExtra("extra_title").orEmpty()
            if (title.isBlank()) {
                val id = activity.resources.getIdentifier("txtTitle", "id", activity.packageName)
                if (id != 0) title = activity.findViewById<TextView>(id)?.text?.toString().orEmpty()
            }
        }
        if (name == "CategoryListActivity" && grid != null) title = label
        screenOwner = System.identityHashCode(activity)
        screenSession = Session("screen", section, screenNames[name] ?: section, title)
    }

    private fun endScreen() {
        val s = screenSession ?: return
        screenSession = null
        record(s)
    }

    /** پخش صدا (رادیو و موزیک)، حتی وقتی برنامه در پس‌زمینه است. */
    private fun playback(section: String, title: String, isPlaying: Boolean) {
        val current = playing[section]
        if (isPlaying) {
            if (current != null && current.title == title) return
            if (current != null) record(current)
            // ادامه‌ی همان پخش بعد از یک مکث یا بافرِ کوتاه، دوباره شمرده نمی‌شود
            val last = stopped.remove(section)
            playing[section] =
                if (last != null && last.title == title && SystemClock.elapsedRealtime() - last.stoppedAt < 60_000L) {
                    last.startUp = SystemClock.elapsedRealtime()
                    last
                } else {
                    Session("play", section, "پخش صدا", title)
                }
        } else if (current != null) {
            playing.remove(section)
            record(current)
            current.doneMs = current.totalMs()
            current.stoppedAt = SystemClock.elapsedRealtime()
            stopped[section] = current
        }
    }

    private fun record(s: Session) {
        val seconds = (s.totalMs() / 1000).toInt()
        if (seconds >= 1) save(s, seconds)
    }

    /** اگر برنامه ناگهان بسته شود، زمان‌های طولانی از دست نرود (همان رویداد به‌روز می‌شود). */
    private fun splitLongSessions() {
        screenSession?.let { record(it) }
        playing.values.forEach { record(it) }
        flush()
    }

    private fun save(s: Session, seconds: Int) {
        val context = appContext ?: return
        val event = JSONObject()
            .put("id", s.id)
            .put("kind", s.kind)
            .put("section", s.section)
            .put("screen", s.screen)
            .put("title", s.title.take(200))
            .put("at", s.startWall.toString())
            .put("sec", seconds.toString())
        io.execute {
            val queue = readQueue(context)
            // همان رویداد اگر هنوز در صف است، جایگزین می‌شود
            for (i in queue.length() - 1 downTo 0) {
                if (queue.getJSONObject(i).optString("id") == s.id) queue.remove(i)
            }
            queue.put(event)
            while (queue.length() > MAX_QUEUE) queue.remove(0)
            writeQueue(context, queue)
        }
    }

    private fun flush() {
        val context = appContext ?: return
        io.execute {
            val phone = SessionManager.getNationalCode(context)
            if (phone.isNullOrBlank()) return@execute
            val queue = readQueue(context)
            if (queue.length() == 0) return@execute
            val count = minOf(queue.length(), 100)
            val batch = JSONArray()
            for (i in 0 until count) batch.put(queue.getJSONObject(i))
            if (send(context, phone, batch)) {
                for (i in 0 until count) queue.remove(0)
                writeQueue(context, queue)
            }
        }
    }

    private fun send(context: Context, phone: String, batch: JSONArray): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val base = context.getString(R.string.supabase_url).trimEnd('/')
            val key = context.getString(R.string.supabase_anon_key)
            connection = URL("$base/rest/v1/rpc/log_usage").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.setRequestProperty("apikey", key)
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("p_phone", phone).put("p_events", batch).toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            connection.responseCode in 200..299
        } catch (e: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun readQueue(context: Context): JSONArray = try {
        JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_QUEUE, "[]"))
    } catch (e: Exception) {
        JSONArray()
    }

    private fun writeQueue(context: Context, queue: JSONArray) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_QUEUE, queue.toString()).apply()
    }
}
