package com.kafinet.asannet

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity

/**
 * یک نقطه‌ی واحد برای باز کردن هر لینک یا فایلی، در هر گوشه‌ی برنامه که باشه —
 * صفحه‌ی اصلی، داخل یه دسته، داخل یه پوشه‌ی بخش‌بندی‌شده، یا صفحه‌ی جزئیات یه آیتم.
 * تصمیم می‌گیره بر اساس «پسوند فایل»، نه نوع دسته‌بندی — یعنی مثلاً اگه یه لینک
 * تصویری تو دسته‌ی «لینک» گذاشته بشه، بازم به‌جای مرورگر، تو نمایشگر عکس باز می‌شه.
 */
object ContentOpener {

    /** true: پخش‌کننده‌ی جدید (ExoPlayer) — false: پخش‌کننده‌ی قبلی */
    private const val USE_EXO_PLAYER = true

    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
    private val audioExtensions = setOf("mp3", "m4a", "wav", "ogg", "aac", "flac")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "3gp", "m3u8")

    fun open(
        activity: AppCompatActivity,
        url: String,
        title: String,
        allowExternalBrowser: Boolean = true,
        desktopMode: Boolean = true,
        allowImageDownload: Boolean = false,
        hideVideoDownload: Boolean = false,
        // true برای دسته‌ی «سرگرمی»: صفحه‌های html (مثل بازی‌ها) دکمه‌ی دانلود بالای صفحه نداشته باشند
        hideWebDownload: Boolean = false,
        // دکمه‌ی دانلود بالای صفحه‌ی وب: پیش‌فرض خاموش؛ از پنل مدیریت برای هر مورد روشن می‌شود
        allowWebDownload: Boolean = false
    ) {
        if (url.isBlank()) return

        val cleanUrl = url.substringBefore("?").substringBefore("#").lowercase()
        val extension = cleanUrl.substringAfterLast('.', "")

        when (extension) {
            "html", "htm" -> openWeb(activity, resolveUrl(url), title, allowDownload = allowWebDownload, allowExternalBrowser, desktopMode, allowImageDownload)
            "pdf" -> openPdf(activity, url, title, allowExternalBrowser, desktopMode)
            "apk" -> DownloadHelper.downloadAndInstallApk(activity, url, title)
            in imageExtensions -> openImage(activity, url, title)
            in audioExtensions -> openAudio(activity, url, title)
            "m3u" -> {
                activity.startActivity(
                    Intent(activity, M3uPlaylistActivity::class.java).apply {
                        putExtra(M3uPlaylistActivity.EXTRA_URL, url)
                        putExtra(M3uPlaylistActivity.EXTRA_TITLE, title)
                        putExtra(VideoPlayerActivity.EXTRA_HIDE_DOWNLOAD, hideVideoDownload)
                    }
                )
            }
            "m3u8" -> openVideo(activity, url, title, hideVideoDownload)
            in videoExtensions -> DownloadHelper.downloadAndOpenExternally(activity, resolveUrl(url), title, "video/*")
            else -> {
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    openWeb(activity, url, title, allowDownload = allowWebDownload, allowExternalBrowser, desktopMode, allowImageDownload)
                } else if (DownloadHelper.ensureStoragePermission(activity)) {
                    DownloadHelper.downloadUrl(activity, url, title)
                }
            }
        }
    }

    /**
     * برای مواقعی که از قبل مشخصه محتوا یه فایل قابل‌دانلود ساده‌ست (نه لینک وب) —
     * اگه پسوندش شناخته‌شده باشه (عکس/صدا/ویدیو/پی‌دی‌اف/اچ‌تی‌ام‌ال/apk) داخل اپ باز
     * می‌شه، وگرنه دانلود می‌شه.
     */
    fun openFile(
        activity: AppCompatActivity,
        url: String,
        title: String,
        allowExternalBrowser: Boolean = true,
        desktopMode: Boolean = true
    ) {
        open(activity, url, title, allowExternalBrowser, desktopMode)
    }

    private fun openWeb(
        activity: AppCompatActivity,
        url: String,
        title: String,
        allowDownload: Boolean,
        allowExternalBrowser: Boolean = true,
        desktopMode: Boolean = true,
        allowImageDownload: Boolean = false
    ) {
        val intent = Intent(activity, WebViewActivity::class.java)
        intent.putExtra(WebViewActivity.EXTRA_URL, url)
        intent.putExtra(WebViewActivity.EXTRA_TITLE, title)
        intent.putExtra(WebViewActivity.EXTRA_ALLOW_DOWNLOAD, allowDownload)
        intent.putExtra(WebViewActivity.EXTRA_ALLOW_EXTERNAL_BROWSER, allowExternalBrowser)
        intent.putExtra(WebViewActivity.EXTRA_DESKTOP_MODE, desktopMode)
        intent.putExtra(WebViewActivity.EXTRA_ALLOW_IMAGE_DOWNLOAD, allowImageDownload)
        activity.startActivity(intent)
    }

    private fun openImage(activity: AppCompatActivity, url: String, title: String) {
        val intent = Intent(activity, ImageViewerActivity::class.java)
        intent.putExtra(ImageViewerActivity.EXTRA_URL, url)
        intent.putExtra(ImageViewerActivity.EXTRA_TITLE, title)
        activity.startActivity(intent)
    }

    private fun openAudio(activity: AppCompatActivity, url: String, title: String) {
        // همون سرویس پخش پس‌زمینه‌ای که برای رادیو استفاده می‌شه، برای هر فایل صوتی
        // دیگه‌ای هم کار می‌کنه — با خروج از اپ یا خاموش‌شدن صفحه قطع نمی‌شه
        val intent = Intent(activity, RadioPlayerActivity::class.java)
        intent.putExtra(RadioPlayerActivity.EXTRA_URL, url)
        intent.putExtra(RadioPlayerActivity.EXTRA_TITLE, title)
        // این یه فایل صوتی معمولی (نه رادیوی زنده) هست — اول کامل دانلود بشه، بعد پخش
        intent.putExtra(RadioPlayerActivity.EXTRA_DOWNLOADABLE, true)
        activity.startActivity(intent)
    }

    private fun openVideo(activity: AppCompatActivity, url: String, title: String, hideDownload: Boolean = false) {
        // برای برگشت به پخش‌کننده‌ی قبلی، USE_EXO_PLAYER را false کنید
        val target = if (USE_EXO_PLAYER) ExoPlayerActivity::class.java else VideoPlayerActivity::class.java
        val intent = Intent(activity, target)
        intent.putExtra(VideoPlayerActivity.EXTRA_URL, url)
        intent.putExtra(VideoPlayerActivity.EXTRA_TITLE, title)
        intent.putExtra(VideoPlayerActivity.EXTRA_HIDE_DOWNLOAD, hideDownload)
        activity.startActivity(intent)
    }

    private fun openPdf(
        activity: AppCompatActivity,
        url: String,
        title: String,
        allowExternalBrowser: Boolean = true,
        desktopMode: Boolean = true
    ) {
        // PDF داخل نمایشگر خودِ برنامه باز می‌شود (بدون گوگل و بدون نوار دانلود)
        val intent = Intent(activity, PdfViewerActivity::class.java)
        intent.putExtra(PdfViewerActivity.EXTRA_URL, resolveUrl(url))
        intent.putExtra(PdfViewerActivity.EXTRA_TITLE, title)
        activity.startActivity(intent)
    }

    private fun resolveUrl(url: String): String {
        return if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            "file:///android_asset/${url.removePrefix("/")}"
        }
    }
}
