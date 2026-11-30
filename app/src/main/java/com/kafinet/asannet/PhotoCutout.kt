package com.kafinet.asannet

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/* ===================================================================
 *  برش هوشمند سوژه (حذف دقیق پس‌زمینه)
 *
 *  ۱) سوژه‌ی عکس با ML Kit (رایگان، بدون کلید، روی خودِ گوشی) تشخیص داده می‌شود.
 *  ۲) ماسکِ خام پاک‌سازی می‌شود: لکه‌های کوچک بیرون سوژه حذف، سوراخ‌های ریز داخل سوژه پر،
 *     و لبه‌ها نرم می‌شوند.
 *  ۳) رنگِ پیکسل‌های لبه کمی به رنگ داخل سوژه نزدیک می‌شود تا هاله‌ی پس‌زمینه نماند.
 *  عکس ورودی هرگز تغییر نمی‌کند؛ نتیجه یک Bitmap جدید است.
 *
 *  فقط باید روی ترد پس‌زمینه صدا زده شود. اگر تشخیص ممکن نبود null برمی‌گرداند.
 *  دفعه‌ی اول مدل از طریق Google Play Services دانلود می‌شود و اینترنت لازم است.
 * =================================================================== */
object PhotoCutout {

    /** علتِ آخرین شکست (برای نمایش به کاربر). */
    @Volatile
    var lastError: String = ""

    fun cut(ctx: Context, src: Bitmap): Bitmap? {
        lastError = ""
        val w = src.width
        val h = src.height
        if (w < 16 || h < 16) {
            lastError = "عکس خیلی کوچک است"
            return null
        }
        try {
            val input: Bitmap = if (src.config == Bitmap.Config.ARGB_8888) {
                src
            } else {
                src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            }
            val conf = confidence(ctx, input)
            if (input !== src) input.recycle()
            if (conf == null) return null
            val alpha = refine(conf, w, h)
            if (alpha == null) {
                lastError = "سوژه‌ای در عکس پیدا نشد"
                return null
            }
            return apply(src, alpha)
        } catch (t: Throwable) {
            lastError = describe(t)
            return null
        }
    }

    /** اطمینانِ هر پیکسل از «سوژه بودن» (۰ تا ۱). */
    private fun describe(t: Throwable): String {
        var root: Throwable = t
        var guard = 0
        while (root.cause != null && guard < 6) {
            root = root.cause!!
            guard++
        }
        val m = root.message ?: ""
        val s = root.javaClass.name.substringAfterLast('.') + (if (m.isNotEmpty()) ": " + m else "")
        return if (s.length > 400) s.substring(0, 400) else s
    }

    /** مطمئن می‌شود مدل روی گوشی نصب است؛ اگر نبود، با اولویت بالا از Google Play Services دانلودش می‌کند. */
    private fun ensureModule(ctx: Context, segmenter: SubjectSegmenter): String {
        try {
            val client = ModuleInstall.getClient(ctx)
            val avail = Tasks.await(client.areModulesAvailable(segmenter), 20, TimeUnit.SECONDS)
            if (avail.areModulesAvailable()) return ""
            val latch = CountDownLatch(1)
            var finalState = -1
            val listener = object : InstallStatusListener {
                override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
                    val st = update.installState
                    if (st == ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED ||
                        st == ModuleInstallStatusUpdate.InstallState.STATE_FAILED ||
                        st == ModuleInstallStatusUpdate.InstallState.STATE_CANCELED
                    ) {
                        finalState = st
                        latch.countDown()
                    }
                }
            }
            val request = ModuleInstallRequest.newBuilder()
                .addApi(segmenter)
                .setListener(listener)
                .build()
            val res = Tasks.await(client.installModules(request), 30, TimeUnit.SECONDS)
            if (res.areModulesAlreadyInstalled()) return ""
            latch.await(240, TimeUnit.SECONDS)
            try {
                client.unregisterListener(listener)
            } catch (e: Throwable) {
            }
            return if (finalState == ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED) "" else "دانلود مدل کامل نشد (وضعیت $finalState)"
        } catch (e: Throwable) {
            return "نصب مدل: " + describe(e)
        }
    }

    private fun confidence(ctx: Context, bmp: Bitmap): FloatArray? {
        val n = bmp.width * bmp.height
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        try {
            val installNote = ensureModule(ctx, segmenter)
            var attempt = 0
            while (attempt < 6) {
                attempt++
                try {
                    val result = Tasks.await(segmenter.process(InputImage.fromBitmap(bmp, 0)), 120, TimeUnit.SECONDS)
                    val buf = result.foregroundConfidenceMask
                    if (buf == null || buf.capacity() < n) {
                        lastError = "خروجی مدل خالی بود"
                        return null
                    }
                    buf.rewind()
                    val out = FloatArray(n)
                    buf.get(out, 0, n)
                    lastError = ""
                    return out
                } catch (e: Throwable) {
                    lastError = describe(e) + (if (installNote.isNotEmpty()) " | " + installNote else "")
                    val low = lastError.lowercase()
                    val retryable = low.contains("module") || low.contains("download") || low.contains("wait")
                    if (!retryable) break
                    if (attempt < 6) Thread.sleep(4000)
                }
            }
            return null
        } finally {
            try {
                segmenter.close()
            } catch (e: Throwable) {
            }
        }
    }

    private class Comps(val label: IntArray, val area: IntArray, val border: BooleanArray, val count: Int)

    /** ناحیه‌های به‌هم‌چسبیده‌ی true را شماره‌گذاری می‌کند. */
    private fun label(set: BooleanArray, w: Int, h: Int): Comps {
        val n = w * h
        val label = IntArray(n)
        java.util.Arrays.fill(label, -1)
        val queue = IntArray(n)
        var areas = IntArray(64)
        var borders = BooleanArray(64)
        var count = 0
        for (s in 0 until n) {
            if (!set[s] || label[s] != -1) continue
            if (count == areas.size) {
                areas = areas.copyOf(count * 2)
                borders = borders.copyOf(count * 2)
            }
            var head = 0
            var tail = 0
            queue[tail++] = s
            label[s] = count
            var area = 0
            var border = false
            while (head < tail) {
                val i = queue[head++]
                area++
                val x = i % w
                val y = i / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) border = true
                if (x > 0) {
                    val m = i - 1
                    if (set[m] && label[m] == -1) {
                        label[m] = count
                        queue[tail++] = m
                    }
                }
                if (x < w - 1) {
                    val m = i + 1
                    if (set[m] && label[m] == -1) {
                        label[m] = count
                        queue[tail++] = m
                    }
                }
                if (y > 0) {
                    val m = i - w
                    if (set[m] && label[m] == -1) {
                        label[m] = count
                        queue[tail++] = m
                    }
                }
                if (y < h - 1) {
                    val m = i + w
                    if (set[m] && label[m] == -1) {
                        label[m] = count
                        queue[tail++] = m
                    }
                }
            }
            areas[count] = area
            borders[count] = border
            count++
        }
        return Comps(label, areas, borders, count)
    }

    /** ماسکِ خام را به آلفای ۰ تا ۲۵۵ پاک‌سازی‌شده تبدیل می‌کند. */
    private fun refine(conf: FloatArray, w: Int, h: Int): IntArray? {
        val n = w * h
        val a = IntArray(n)
        var cover = 0
        for (i in 0 until n) {
            var v = (conf[i] - 0.2f) / 0.6f
            if (v < 0f) v = 0f
            if (v > 1f) v = 1f
            v = v * v * (3f - 2f * v)
            a[i] = (v * 255f + 0.5f).toInt()
            if (a[i] > 40) cover++
        }
        // سوژه‌ای پیدا نشده
        if (cover < n / 100) return null

        // حذف لکه‌های کوچک بیرون سوژه (چند سوژه‌ی واقعی حفظ می‌شوند)
        val fg = BooleanArray(n)
        for (i in 0 until n) fg[i] = a[i] > 4
        val fgComps = label(fg, w, h)
        var maxArea = 0
        for (k in 0 until fgComps.count) maxArea = maxOf(maxArea, fgComps.area[k])
        val minKeep = maxOf(maxArea / 20, n / 2000)
        for (i in 0 until n) {
            if (fg[i] && fgComps.area[fgComps.label[i]] < minKeep) a[i] = 0
        }

        // پر کردن سوراخ‌های بسیار ریز داخل سوژه
        val bg = BooleanArray(n)
        for (i in 0 until n) bg[i] = a[i] <= 4
        val bgComps = label(bg, w, h)
        val maxHole = maxOf(n / 1500, 30)
        for (i in 0 until n) {
            if (bg[i]) {
                val k = bgComps.label[i]
                if (!bgComps.border[k] && bgComps.area[k] < maxHole) a[i] = 255
            }
        }

        // نرم‌کردنِ لبه (میانگین ۳×۳)
        val tmp = IntArray(n)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = if (x > 0) x - 1 else x
                val x1 = if (x < w - 1) x + 1 else x
                tmp[row + x] = (a[row + x0] + a[row + x] + a[row + x1]) / 3
            }
        }
        for (y in 0 until h) {
            val y0 = if (y > 0) y - 1 else y
            val y1 = if (y < h - 1) y + 1 else y
            for (x in 0 until w) {
                a[y * w + x] = (tmp[y0 * w + x] + tmp[y * w + x] + tmp[y1 * w + x]) / 3
            }
        }
        return a
    }

    /** ماسک را روی عکس اعمال می‌کند و رنگِ پیکسل‌های لبه را پاک‌سازی می‌کند. */
    private fun apply(src: Bitmap, alpha: IntArray): Bitmap {
        val w = src.width
        val h = src.height
        val n = w * h
        val px = IntArray(n)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(n)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val m = alpha[i]
                if (m <= 0) {
                    out[i] = 0
                    continue
                }
                var c = px[i]
                val sa = c ushr 24
                val na = sa * m / 255
                if (m < 250) {
                    var sr = 0
                    var sg = 0
                    var sb = 0
                    var cnt = 0
                    for (dy in -2..2) {
                        val yy = y + dy
                        if (yy < 0 || yy >= h) continue
                        for (dx in -2..2) {
                            val xx = x + dx
                            if (xx < 0 || xx >= w) continue
                            val j = yy * w + xx
                            if (alpha[j] >= 250) {
                                val p = px[j]
                                sr += (p shr 16) and 0xFF
                                sg += (p shr 8) and 0xFF
                                sb += p and 0xFF
                                cnt++
                            }
                        }
                    }
                    if (cnt > 0) {
                        val r = (((c shr 16) and 0xFF) * 4 + (sr / cnt) * 6) / 10
                        val g = (((c shr 8) and 0xFF) * 4 + (sg / cnt) * 6) / 10
                        val b = ((c and 0xFF) * 4 + (sb / cnt) * 6) / 10
                        c = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                out[i] = (na shl 24) or (c and 0x00FFFFFF)
            }
        }
        val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        res.setPixels(out, 0, w, 0, 0, w, h)
        return res
    }
}
