package com.kafinet.asannet

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/* ===================================================================
 *  کتابخانه‌ی فونت «استودیو»
 *  - فونت‌ها داخل APK نیستند (حجم اپ زیاد نمی‌شود).
 *  - فهرست فونت‌ها خودکار از پوشه‌های fonts-online/fa و fonts-online/en در گیت‌هاب خوانده می‌شود.
 *  - هر فونت وقتی کاربر انتخابش کرد یک بار دانلود می‌شود و بعد آفلاین کار می‌کند.
 * =================================================================== */
object StudioFonts {

    const val KEY_FA_DEFAULT = "builtin:yekan"
    const val KEY_EN_DEFAULT = "builtin:default"

    private const val REPO = "asanarzz/ASANNET-APP"
    private const val BRANCH = "main"
    private const val UA = "AsanNet-App"

    class Entry(val key: String, val label: String, val side: String, val fileName: String?)

    private val faces = HashMap<String, Typeface>()

    fun builtin(side: String): List<Entry> {
        return if (side == "fa") {
            listOf(Entry(KEY_FA_DEFAULT, "یکان بوم (پیش‌فرض)", "fa", null))
        } else {
            listOf(Entry(KEY_EN_DEFAULT, "Default", "en", null))
        }
    }

    private fun dir(ctx: Context, side: String): File {
        val d = File(ctx.filesDir, "studio_fonts/" + side)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun isReady(ctx: Context, e: Entry): Boolean {
        val name = e.fileName ?: return true
        val f = File(dir(ctx, e.side), name)
        return f.exists() && f.length() > 1000
    }

    @Synchronized
    fun resolve(ctx: Context, key: String): Typeface {
        val cachedFace = faces[key]
        if (cachedFace != null) return cachedFace
        var tf: Typeface? = null
        if (key == KEY_FA_DEFAULT) {
            tf = PhotoUi.font(ctx)
        } else if (!key.startsWith("builtin:") && key.contains(":")) {
            val side = key.substringBefore(":")
            val name = key.substringAfter(":")
            val f = File(dir(ctx, side), name)
            if (f.exists()) {
                try {
                    tf = Typeface.createFromFile(f)
                } catch (ex: Exception) {
                    tf = null
                }
            }
        }
        if (tf != null) {
            faces[key] = tf
            return tf
        }
        return Typeface.DEFAULT
    }

    /** فونت‌هایی که کاربر خودش از حافظه‌ی گوشی وارد کرده است. */
    fun listMine(ctx: Context): List<Entry> {
        val files = dir(ctx, "my").listFiles() ?: return emptyList()
        val out = ArrayList<Entry>()
        for (f in files) {
            val n = f.name
            val low = n.lowercase()
            if (f.isFile && (low.endsWith(".ttf") || low.endsWith(".otf"))) {
                out.add(Entry("my:" + n, labelOf(n), "my", n))
            }
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    /** یک فایل فونت را از حافظه کپی می‌کند. null یعنی موفق؛ در غیر این صورت متن خطا. باید روی ترد پس‌زمینه صدا زده شود. */
    fun importFont(ctx: Context, uri: Uri): String? {
        try {
            var display = ""
            val cursor = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null) {
                cursor.use { c ->
                    if (c.moveToFirst()) display = c.getString(0) ?: ""
                }
            }
            val input = ctx.contentResolver.openInputStream(uri) ?: return "فایل باز نشد"
            val bytes = input.use { it.readBytes() }
            if (bytes.size < 1000) return "فایل خیلی کوچک است"
            if (bytes.size > 30 * 1024 * 1024) return "فایل خیلی بزرگ است"
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            val isTtf = (b0 == 0 && b1 == 1 && b2 == 0 && b3 == 0) || (b0 == 0x74 && b1 == 0x72 && b2 == 0x75 && b3 == 0x65)
            val isOtf = (b0 == 0x4F && b1 == 0x54 && b2 == 0x54 && b3 == 0x4F)
            if (!isTtf && !isOtf) return "این فایل فونت TTF یا OTF نیست"
            val ext = if (isOtf) ".otf" else ".ttf"
            var base = display.substringBeforeLast('.')
            if (base.isEmpty()) base = "font_" + System.currentTimeMillis()
            base = base.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            val d = dir(ctx, "my")
            var target = File(d, base + ext)
            var k = 2
            while (target.exists()) {
                target = File(d, base + "_" + k + ext)
                k++
            }
            target.writeBytes(bytes)
            return null
        } catch (ex: Exception) {
            return "وارد کردن فونت ممکن نشد"
        }
    }

    @Synchronized
    fun deleteMine(ctx: Context, e: Entry) {
        val name = e.fileName ?: return
        File(dir(ctx, "my"), name).delete()
        faces.remove(e.key)
    }

    private fun labelOf(name: String): String = name.substringBeforeLast('.').replace('_', ' ')

    /** فهرست فونت‌های یک پوشه؛ اگر اینترنت نبود از آخرین فهرستِ ذخیره‌شده. null یعنی هیچ فهرستی در دسترس نیست. */
    fun loadIndex(ctx: Context, side: String): List<Entry>? {
        val cacheFile = File(ctx.filesDir, "studio_fonts_index_" + side + ".json")
        var json: String? = null
        try {
            val url = URL("https://api.github.com/repos/" + REPO + "/contents/fonts-online/" + side + "?ref=" + BRANCH)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode == 200) {
                json = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                cacheFile.writeText(json)
            }
            conn.disconnect()
        } catch (ex: Exception) {
            json = null
        }
        if (json == null && cacheFile.exists()) {
            json = try {
                cacheFile.readText()
            } catch (ex: Exception) {
                null
            }
        }
        if (json == null) return null
        val out = ArrayList<Entry>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name")
                val lower = name.lowercase()
                if (o.optString("type") == "file" && (lower.endsWith(".ttf") || lower.endsWith(".otf"))) {
                    out.add(Entry(side + ":" + name, labelOf(name), side, name))
                }
            }
        } catch (ex: Exception) {
            return null
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    /** یک فونت را دانلود می‌کند (باید روی ترد پس‌زمینه صدا زده شود). */
    fun download(ctx: Context, e: Entry): Boolean {
        val name = e.fileName ?: return true
        val target = File(dir(ctx, e.side), name)
        if (target.exists() && target.length() > 1000) return true
        val tmp = File(target.path + ".part")
        try {
            val url = URL("https://raw.githubusercontent.com/" + REPO + "/" + BRANCH + "/fonts-online/" + e.side + "/" + Uri.encode(name))
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.setRequestProperty("User-Agent", UA)
            if (conn.responseCode != 200) {
                conn.disconnect()
                return false
            }
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            }
            conn.disconnect()
            if (tmp.length() < 1000) {
                tmp.delete()
                return false
            }
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return false
            }
            return true
        } catch (ex: Exception) {
            tmp.delete()
            return false
        }
    }
}
