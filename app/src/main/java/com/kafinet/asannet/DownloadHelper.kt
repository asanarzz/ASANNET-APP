package com.kafinet.asannet

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object DownloadHelper {

    const val STORAGE_PERMISSION_REQUEST_CODE = 1001

    /**
     * روی اندروید ۹ و پایین‌تر برای ذخیره در پوشه‌ی عمومی Downloads نیاز به اجازه است.
     * از اندروید ۱۰ به بعد نیازی نیست. اگر true برگرداند یعنی می‌توان دانلود را شروع کرد،
     * در غیر این صورت اجازه درخواست می‌شود و کاربر باید دوباره روی دکمه‌ی دانلود بزند.
     */
    fun ensureStoragePermission(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return true
        val granted = ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), STORAGE_PERMISSION_REQUEST_CODE)
        }
        return granted
    }

    /**
     * فایل را از لینک داده‌شده با موتور دانلودِ خود برنامه (AppDownloadService) در پوشه‌ی
     * Downloads/آسان نت ذخیره می‌کند و همین الان شروع می‌کند.
     */
    fun downloadUrl(context: Context, url: String, title: String) {
        enqueueAppDownload(context, url, title, startNow = true)
    }

    /** لینک را فقط به «لیست دانلود» اضافه می‌کند؛ دانلود وقتی شروع می‌شود که کاربر تو صفحه‌ی دانلودها ▶ را بزند. */
    fun addToDownloadList(context: Context, url: String, title: String) {
        enqueueAppDownload(context, url, title, startNow = false)
    }

    private fun enqueueAppDownload(context: Context, url: String, title: String, startNow: Boolean) {
        if (url.isBlank() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            Toast.makeText(context, R.string.error_loading, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            // اگه همین لینک قبلاً تو لیست بوده یا نیمه‌کاره مونده، همون رو ادامه می‌دیم (نه یه ردیف تکراری)
            val existing = AppDownloadManager.findOpenAppRecordByUrl(context, url)
            val id = existing?.downloadId ?: run {
                val fileName = AppDownloadStorage.sanitize(title.ifBlank { "kafinet_file" }) + guessExtension(url)
                AppDownloadManager.registerAppDownload(context, fileName, url)
            }
            if (startNow) {
                AppDownloadService.start(context, id)
                Toast.makeText(
                    context, "دانلود شروع شد — پیشرفتش رو تو «دانلودها» ببین", Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context, "به لیست دانلود اضافه شد — از «دانلودها» شروعش کن", Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, R.string.error_loading, Toast.LENGTH_SHORT).show()
        }
    }

    /** یک data URI (مثل خروجی canvas.toDataURL که ابزارهای HTML تولید می‌کنند) را
     *  در پوشه‌ی عمومی Downloads ذخیره می‌کند. */
    fun saveDataUri(context: Context, dataUri: String, suggestedName: String): Boolean {
        return try {
            val commaIndex = dataUri.indexOf(',')
            if (!dataUri.startsWith("data:") || commaIndex == -1) return false

            val header = dataUri.substring(5, commaIndex)
            val mimeType = header.substringBefore(';').ifBlank { "application/octet-stream" }
            val isBase64 = header.contains("base64")
            val payload = dataUri.substring(commaIndex + 1)
            val bytes = if (isBase64) {
                android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }

            val ext = when {
                mimeType.contains("png") -> ".png"
                mimeType.contains("jpeg") || mimeType.contains("jpg") -> ".jpg"
                mimeType.contains("pdf") -> ".pdf"
                mimeType.contains("webp") -> ".webp"
                mimeType.contains("json") -> ".json"
                else -> ""
            }
            val baseName = suggestedName.substringBeforeLast('.').ifBlank { "kafinet_file" }
                .replace(Regex("[^A-Za-z0-9آ-ی_\\- ]"), "_")
            val fileName = baseName + ext

            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = context.contentResolver
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + AppDownloadStorage.FOLDER_NAME)
                }
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
            } else {
                val dir = java.io.File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    AppDownloadStorage.FOLDER_NAME
                )
                if (!dir.exists()) dir.mkdirs()
                java.io.File(dir, fileName).outputStream().use { it.write(bytes) }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun guessExtension(url: String): String {
        val clean = url.substringBefore("?").substringBefore("#")
        val lastDot = clean.lastIndexOf('.')
        val lastSlash = clean.lastIndexOf('/')
        return if (lastDot > lastSlash && lastDot != -1) clean.substring(lastDot) else ""
    }

    /**
     * فایل APK را با نوار پیشرفت دانلود می‌کند و بعد صفحه‌ی نصب اندروید را باز می‌کند.
     * اگر اجازه‌ی «نصب از این منبع» روشن نباشد، اول کاربر را به همان تنظیمات می‌برد.
     */
    fun downloadAndInstallApk(context: Context, url: String, title: String) {
        if (context !is Activity) {
            downloadUrl(context, url, title)
            return
        }
        val activity: Activity = context

        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            StyledDialog.Builder(activity)
                .setTitle("اجازه‌ی نصب برنامه")
                .setMessage(
                    "برای نصب نسخه‌ی جدید، در صفحه‌ی بعد گزینه‌ی «اجازه از این منبع» را روشن کنید. " +
                        "بعد برگردید و دوباره روی «به‌روزرسانی برنامه» بزنید."
                )
                .setPositiveButton("باز کردن تنظیمات") { _, _ ->
                    try {
                        activity.startActivity(
                            android.content.Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.packageName)
                            )
                        )
                    } catch (e: Exception) {
                        Toast.makeText(activity, "تنظیمات باز نشد", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("بعداً", null)
                .show()
            return
        }

        showApkDownloadDialog(activity, url, title)
    }

    private fun toFa(s: String): String =
        s.map { c ->
            when {
                c in '0'..'9' -> '۰' + (c - '0')
                c == '.' -> '٫'
                else -> c
            }
        }.joinToString("")

    private fun mb(bytes: Long): String =
        toFa(String.format(java.util.Locale.US, "%.1f", bytes / 1048576.0))

    /** وضعیت دانلودِ فایل نصب به‌روزرسانی: NONE = شروع نشده/متوقف، RUNNING = همین الان در حال دانلود، READY = کامل دانلود شده و آماده‌ی نصب. */
    enum class ApkState { NONE, RUNNING, READY }

    private fun apkFileName(title: String): String {
        val base = AppDownloadStorage.sanitize(title.ifBlank { "app" })
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    private fun findApkRecord(context: Context, url: String, fileName: String): DownloadRecord? =
        AppDownloadManager.getAllRecords(context).firstOrNull { it.isApp && it.url == url && it.title == fileName }

    /** اگر فایل نصب کامل دانلود شده و هنوز روی گوشی هست، آدرسش را برمی‌گرداند؛ وگرنه null. */
    private fun readyApkUri(context: Context, rec: DownloadRecord): Uri? {
        val st = AppDownloadManager.queryStatus(context, rec.downloadId)
        if (st.state != DownloadState.SUCCESSFUL) return null
        val target = AppDownloadStorage.fromRecord(rec.uri, rec.path) ?: return null
        val size = AppDownloadStorage.size(context, target)
        if (size <= 0L) return null
        if (st.bytesTotal > 0L && size < st.bytesTotal) return null
        val file = target.file
        return if (file != null) {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            target.uri
        }
    }

    /** برای پنجره‌ی به‌روزرسانی اجباری: آیا دانلود این نسخه کامل شده یا همین الان در جریان است؟ */
    fun apkState(context: Context, url: String, title: String): ApkState {
        val app = context.applicationContext
        val rec = findApkRecord(app, url, apkFileName(title)) ?: return ApkState.NONE
        if (readyApkUri(app, rec) != null) return ApkState.READY
        return when (AppDownloadManager.queryStatus(app, rec.downloadId).state) {
            DownloadState.RUNNING, DownloadState.PENDING -> ApkState.RUNNING
            else -> ApkState.NONE
        }
    }

    /**
     * پنجره‌ی پیشرفت دانلودِ به‌روزرسانی. خودِ دانلود با موتور دانلودِ برنامه (سرویس پیش‌زمینه، قابل ادامه از همان‌جا)
     * انجام می‌شود، نه داخل همین پنجره؛ پس با بستن پنجره، رفتن به برنامه‌ی دیگر یا خاموش شدن صفحه دانلود از اول
     * شروع نمی‌شود. وقتی دوباره به برنامه برگردی، اگر کامل شده باشد یک‌راست صفحه‌ی نصب باز می‌شود.
     */
    private fun showApkDownloadDialog(activity: Activity, url: String, title: String) {
        val appCtx = activity.applicationContext
        val fileName = apkFileName(title)

        // اگر همین نسخه قبلاً کامل دانلود شده، مستقیم نصب
        var rec = findApkRecord(appCtx, url, fileName)
        if (rec != null) {
            val ready = readyApkUri(appCtx, rec)
            if (ready != null) {
                launchApkInstall(activity, ready)
                return
            }
            if (AppDownloadManager.queryStatus(appCtx, rec.downloadId).state == DownloadState.SUCCESSFUL) {
                // فایلش پاک شده؛ از نو
                AppDownloadManager.removeRecord(appCtx, rec.downloadId)
                rec = null
            }
        }
        if (rec == null) {
            // دانلودهای نیمه‌کاره‌ی نسخه‌های قدیمیِ خود برنامه را کنار بگذار
            for (old in AppDownloadManager.getAllRecords(appCtx)) {
                if (old.isApp && old.title != fileName && old.title.startsWith("ASANNET-") &&
                    old.title.endsWith(".apk", ignoreCase = true) &&
                    AppDownloadManager.queryStatus(appCtx, old.downloadId).state != DownloadState.SUCCESSFUL
                ) {
                    try {
                        AppDownloadManager.cancelDownload(appCtx, old.downloadId)
                        AppDownloadManager.removeRecord(appCtx, old.downloadId)
                    } catch (e: Exception) {
                    }
                }
            }
        }
        val id: Long = rec?.downloadId ?: AppDownloadManager.registerAppDownload(appCtx, fileName, url)

        fun startIfNeeded() {
            val st = AppDownloadManager.queryStatus(appCtx, id).state
            if (st != DownloadState.RUNNING && st != DownloadState.PENDING && st != DownloadState.SUCCESSFUL) {
                try {
                    AppDownloadService.start(appCtx, id)
                } catch (e: Exception) {
                    Toast.makeText(activity, "شروع دانلود ممکن نشد", Toast.LENGTH_LONG).show()
                }
            }
        }
        startIfNeeded()

        val builder = StyledDialog.Builder(activity)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val versionLabel = title.removePrefix("ASANNET-").takeIf { it != title && it.isNotBlank() }
        val statusText = TextView(ctx).apply {
            text = if (versionLabel != null) "در حال دانلود نسخه‌ی " + toFa(versionLabel) else "در حال دانلود نسخه‌ی جدید"
            textSize = 17f
            gravity = Gravity.CENTER
        }
        val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val detailText = TextView(ctx).apply {
            text = "در حال اتصال…"
            textSize = 14f
            gravity = Gravity.CENTER
        }
        val hintText = TextView(ctx).apply {
            text = "می‌توانی از برنامه بیرون بروی یا صفحه را خاموش کنی؛ دانلود در پس‌زمینه ادامه پیدا می‌کند و از اول شروع نمی‌شود.\n" +
                "بعد از پایان، برگرد و «به‌روزرسانی» را بزن تا نصب شود."
            textSize = 13f
            gravity = Gravity.CENTER
            alpha = 0.7f
        }
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(24), dp(24), dp(24), dp(8))
            addView(statusText)
            addView(
                bar,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(18)
                    bottomMargin = dp(10)
                }
            )
            addView(detailText)
            addView(
                hintText,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(14)
                }
            )
        }

        val dialog = builder
            .setView(layout)
            .setCancelable(false)
            .setPositiveButton("ادامه‌ی دانلود", null)
            .setNeutralButton("لغو دانلود", null)
            .setNegativeButton("ادامه در پس‌زمینه", null)
            .create()
        dialog.show()

        val retryBtn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        retryBtn.visibility = View.GONE
        retryBtn.setOnClickListener {
            retryBtn.visibility = View.GONE
            detailText.text = "در حال اتصال…"
            bar.isIndeterminate = true
            startIfNeeded()
        }
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            try {
                AppDownloadManager.cancelDownload(appCtx, id)
                AppDownloadManager.removeRecord(appCtx, id)
            } catch (e: Exception) {
            }
            try { if (dialog.isShowing) dialog.dismiss() } catch (e: Exception) { }
            Toast.makeText(activity, "دانلود لغو شد", Toast.LENGTH_SHORT).show()
        }
        dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            try { if (dialog.isShowing) dialog.dismiss() } catch (e: Exception) { }
        }

        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return
                val s = AppDownloadManager.queryStatus(appCtx, id)
                when (s.state) {
                    DownloadState.SUCCESSFUL -> {
                        try { if (dialog.isShowing) dialog.dismiss() } catch (e: Exception) { }
                        val r = AppDownloadManager.getAppRecord(appCtx, id)
                        val u = if (r != null) readyApkUri(appCtx, r) else null
                        if (u != null) launchApkInstall(activity, u)
                        else Toast.makeText(activity, "فایل دانلودشده پیدا نشد؛ دوباره تلاش کن", Toast.LENGTH_LONG).show()
                        return
                    }
                    DownloadState.FAILED, DownloadState.PAUSED -> {
                        bar.isIndeterminate = false
                        detailText.text = s.message.ifBlank {
                            if (s.state == DownloadState.FAILED) "دانلود ناموفق بود. اینترنت را بررسی کن و «ادامه‌ی دانلود» را بزن."
                            else "دانلود متوقف شد. «ادامه‌ی دانلود» را بزن."
                        }
                        retryBtn.visibility = View.VISIBLE
                    }
                    else -> {
                        retryBtn.visibility = View.GONE
                        if (s.bytesTotal > 0L) {
                            bar.isIndeterminate = false
                            val percent = (s.bytesDownloaded * 100 / s.bytesTotal).toInt().coerceIn(0, 100)
                            bar.progress = percent
                            detailText.text = toFa(percent.toString()) + "٪ — " + mb(s.bytesDownloaded) + " از " + mb(s.bytesTotal) + " مگابایت"
                        } else if (s.bytesDownloaded > 0L) {
                            detailText.text = mb(s.bytesDownloaded) + " مگابایت دانلود شد"
                        }
                    }
                }
                handler.postDelayed(this, 400)
            }
        }
        handler.post(tick)
    }

    /** صفحه‌ی نصب‌کننده‌ی اندروید را مستقیم باز می‌کند (بدون پنجره‌ی انتخاب برنامه). */
    @Suppress("DEPRECATION")
    private fun launchApkInstall(activity: Activity, uri: Uri) {
        try {
            val install = android.content.Intent(android.content.Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                activity.startActivity(install)
            } catch (e: Exception) {
                val view = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.startActivity(view)
            }
        } catch (e: Exception) {
            Toast.makeText(activity, "باز کردن صفحه‌ی نصب ناموفق بود", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * فایل رو دانلود می‌کنه (تو حافظه‌ی موقت خودِ اپ) و بعد با اپ نصب‌شده‌ی مناسب
     * گوشی (پلیر موزیک برای mp3، پلیر ویدیو برای mp4/mkv و...) بازش می‌کنه — چون
     * بعضی سرورها (مثل گیت‌هاب) نوع فایل رو اشتباه اعلام می‌کنن و باز کردن مستقیم
     * لینک ریموت باعث میشه گوشی نتونه اپ مناسب رو پیدا کنه.
     */
    fun downloadAndOpenExternally(
        context: Context,
        url: String,
        title: String,
        mimeType: String,
        showProgress: Boolean = false
    ) {
        if (showProgress && context is Activity) {
            downloadAndOpenWithProgress(context, url, title, mimeType)
            return
        }
        Toast.makeText(context, "در حال آماده‌سازی فایل…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.connect()

                val shareDir = java.io.File(context.cacheDir, "share")
                if (!shareDir.exists()) shareDir.mkdirs()
                val safeName = title.ifBlank { "kafinet_file" }.replace(Regex("[^A-Za-z0-9آ-ی_\\- ]"), "_")
                val file = java.io.File(shareDir, safeName + guessExtension(url))

                connection.inputStream.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }

                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, "${context.packageName}.fileprovider", file
                )
                val viewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (context is Activity) {
                    context.runOnUiThread {
                        try {
                            context.startActivity(android.content.Intent.createChooser(viewIntent, title))
                        } catch (e: Exception) {
                            Toast.makeText(context, R.string.err_app_not_installed, Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    context.startActivity(viewIntent)
                }
            } catch (e: Exception) {
                if (context is Activity) {
                    context.runOnUiThread {
                        Toast.makeText(context, "دانلود یا باز کردن فایل ناموفق بود", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    /**
     * حجم به مگابایت، با ارقام لاتین. فونت برنامه (یکان بوم) خودش ارقام لاتین رو با شکل فارسی
     * می‌کشه؛ ولی ارقام فارسی ۰۱۲۳۷۸۹ تو فونت نیست و با فونت دیگه‌ای کشیده می‌شه که بالا‌پایین دیده می‌شه.
     */
    private fun mbPlain(bytes: Long): String =
        String.format(java.util.Locale.US, "%.1f", bytes / 1048576.0)

    /**
     * مثل downloadAndOpenExternally، ولی به‌جای توست، یه پنجره با متن «در حال آماده‌سازی فایل…»
     * و زیرش نوار پر‌شونده‌ی دانلود (درصد + حجم + دکمه‌ی لغو) نشون می‌ده. بعد از تموم‌شدن
     * دانلود، همون لیست انتخاب پلیر باز می‌شه. فعلاً فقط برای موزیک استفاده می‌شه.
     */
    private fun downloadAndOpenWithProgress(activity: Activity, url: String, title: String, mimeType: String) {
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val builder = StyledDialog.Builder(activity)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val statusText = TextView(ctx).apply {
            text = "در حال آماده‌سازی فایل…"
            textSize = 17f
            gravity = Gravity.CENTER
        }
        val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val detailText = TextView(ctx).apply {
            text = "در حال اتصال…"
            textSize = 14f
            gravity = Gravity.CENTER
        }
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(24), dp(24), dp(24), dp(8))
            addView(statusText)
            addView(
                bar,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(18)
                    bottomMargin = dp(10)
                }
            )
            addView(detailText)
        }

        val dialog = builder
            .setView(layout)
            .setCancelable(false)
            .setNegativeButton("لغو") { _, _ -> cancelled.set(true) }
            .create()
        dialog.show()

        fun dismissSafely() {
            try {
                if (dialog.isShowing) dialog.dismiss()
            } catch (e: Exception) {
            }
        }

        Thread {
            var target: java.io.File? = null
            try {
                val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.instanceFollowRedirects = true
                connection.connect()
                if (connection.responseCode !in 200..299) {
                    throw java.io.IOException("HTTP " + connection.responseCode)
                }
                val total = connection.contentLength.toLong()

                val shareDir = java.io.File(activity.cacheDir, "share")
                if (!shareDir.exists()) shareDir.mkdirs()
                val safeName = title.ifBlank { "kafinet_file" }.replace(Regex("[^A-Za-z0-9آ-ی_\\- ]"), "_")
                val file = java.io.File(shareDir, safeName + guessExtension(url))
                target = file

                if (total > 0) {
                    activity.runOnUiThread { bar.isIndeterminate = false }
                }

                var downloaded = 0L
                var lastUpdate = 0L
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (!cancelled.get()) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUpdate > 150) {
                                lastUpdate = now
                                val d = downloaded
                                activity.runOnUiThread {
                                    if (total > 0) {
                                        val percent = (d * 100 / total).toInt().coerceIn(0, 100)
                                        bar.progress = percent
                                        detailText.text = percent.toString() + "٪ - " + mbPlain(d) + " از " + mbPlain(total) + " مگابایت"
                                    } else {
                                        detailText.text = mbPlain(d) + " مگابایت دانلود شد"
                                    }
                                }
                            }
                        }
                    }
                }

                if (cancelled.get()) {
                    file.delete()
                    activity.runOnUiThread { dismissSafely() }
                    return@Thread
                }
                if (total > 0 && downloaded < total) {
                    throw java.io.IOException("incomplete download")
                }

                activity.runOnUiThread {
                    dismissSafely()
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            activity, "${activity.packageName}.fileprovider", file
                        )
                        val viewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mimeType)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        activity.startActivity(android.content.Intent.createChooser(viewIntent, title))
                    } catch (e: Exception) {
                        Toast.makeText(activity, R.string.err_app_not_installed, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                try {
                    target?.delete()
                } catch (ignored: Exception) {
                }
                activity.runOnUiThread {
                    dismissSafely()
                    if (!cancelled.get()) {
                        Toast.makeText(activity, "دانلود یا باز کردن فایل ناموفق بود", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }
}
