package com.kafinet.asannet

import android.content.Context
import android.graphics.Bitmap
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.nio.FloatBuffer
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

    private const val MODEL_ASSET = "u2netp.onnx"
    private const val MODEL_SIZE = 320
    private var ortSession: OrtSession? = null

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
            // اول مدل داخل خود اپ (آفلاین)، اگر نبود یا شکست خورد ML Kit
            var onnxError = ""
            var conf: FloatArray? = null
            try {
                conf = onnxConfidence(ctx, input)
            } catch (e: Throwable) {
                conf = null
                onnxError = "ONNX: " + describe(e)
            }
            if (conf == null) {
                if (onnxError.isEmpty()) onnxError = "ONNX: " + lastError
                conf = confidence(ctx, input)
                if (conf == null) lastError = onnxError + " | " + lastError
            } else {
                lastError = ""
            }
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

    @Synchronized
    private fun getSession(ctx: Context): OrtSession {
        val cur = ortSession
        if (cur != null) return cur
        val bytes = ctx.assets.open(MODEL_ASSET).use { it.readBytes() }
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(2)
        val s = OrtEnvironment.getEnvironment().createSession(bytes, opts)
        ortSession = s
        return s
    }

    /** مدل U²-Net-small داخل assets؛ کاملاً آفلاین. خروجی: اطمینانِ سوژه بودنِ هر پیکسل (۰ تا ۱). */
    private fun onnxConfidence(ctx: Context, src: Bitmap): FloatArray? {
        val names = ctx.assets.list("") ?: emptyArray()
        if (!names.contains(MODEL_ASSET)) {
            lastError = "فایل " + MODEL_ASSET + " در assets نیست"
            return null
        }
        val w = src.width
        val h = src.height
        val s = MODEL_SIZE
        val ss = s * s
        val session = getSession(ctx)

        val small = Bitmap.createScaledBitmap(src, s, s, true)
        val px = IntArray(ss)
        small.getPixels(px, 0, s, 0, 0, s, s)
        if (small !== src) small.recycle()
        var mx = 1e-6f
        for (p in px) {
            val r = ((p shr 16) and 0xFF).toFloat()
            val g = ((p shr 8) and 0xFF).toFloat()
            val b = (p and 0xFF).toFloat()
            if (r > mx) mx = r
            if (g > mx) mx = g
            if (b > mx) mx = b
        }
        val data = FloatArray(3 * ss)
        for (i in 0 until ss) {
            val p = px[i]
            data[i] = (((p shr 16) and 0xFF) / mx - 0.485f) / 0.229f
            data[ss + i] = (((p shr 8) and 0xFF) / mx - 0.456f) / 0.224f
            data[2 * ss + i] = ((p and 0xFF) / mx - 0.406f) / 0.225f
        }

        val env = OrtEnvironment.getEnvironment()
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, s.toLong(), s.toLong()))
        val pred = FloatArray(ss)
        try {
            val inName = session.inputNames.iterator().next()
            val res = session.run(mapOf(inName to tensor))
            try {
                val out = res.get(0) as OnnxTensor
                val fb = out.floatBuffer
                if (fb.remaining() < ss) {
                    lastError = "خروجی مدل ناقص بود"
                    return null
                }
                fb.get(pred, 0, ss)
            } finally {
                res.close()
            }
        } finally {
            tensor.close()
        }

        var mn = Float.MAX_VALUE
        var mxp = -Float.MAX_VALUE
        for (v in pred) {
            if (v < mn) mn = v
            if (v > mxp) mxp = v
        }
        val range = if (mxp - mn < 1e-6f) 1f else mxp - mn
        for (i in 0 until ss) pred[i] = (pred[i] - mn) / range

        // بزرگ‌کردن ماسک ۳۲۰×۳۲۰ تا اندازه‌ی عکس
        val up = FloatArray(w * h)
        for (y in 0 until h) {
            var fy = (y + 0.5f) * s / h - 0.5f
            if (fy < 0f) fy = 0f
            val y0 = minOf(fy.toInt(), s - 1)
            val y1 = minOf(y0 + 1, s - 1)
            val ty = fy - y0
            for (x in 0 until w) {
                var fx = (x + 0.5f) * s / w - 0.5f
                if (fx < 0f) fx = 0f
                val x0 = minOf(fx.toInt(), s - 1)
                val x1 = minOf(x0 + 1, s - 1)
                val tx = fx - x0
                val a = pred[y0 * s + x0] * (1 - tx) + pred[y0 * s + x1] * tx
                val b = pred[y1 * s + x0] * (1 - tx) + pred[y1 * s + x1] * tx
                up[y * w + x] = a * (1 - ty) + b * ty
            }
        }

        // دقیق‌کردن لبه‌ها با فیلتر راهنما: ماسک به لبه‌های واقعیِ خودِ عکس می‌چسبد
        val full = IntArray(w * h)
        src.getPixels(full, 0, w, 0, 0, w, h)
        val guide = FloatArray(w * h)
        for (i in 0 until w * h) {
            val p = full[i]
            guide[i] = (0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)) / 255f
        }
        val r = maxOf(6, maxOf(w, h) / 120)
        return guidedFilter(guide, up, w, h, r, 1e-3f)
    }

    private fun boxFilter(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0.0
            for (x in 0..minOf(r, w - 1)) sum += src[row + x]
            for (x in 0 until w) {
                val lo = maxOf(0, x - r)
                val hi = minOf(w - 1, x + r)
                tmp[row + x] = (sum / (hi - lo + 1)).toFloat()
                if (x + r + 1 <= w - 1) sum += src[row + x + r + 1]
                if (x - r >= 0) sum -= src[row + x - r]
            }
        }
        for (x in 0 until w) {
            var sum = 0.0
            for (y in 0..minOf(r, h - 1)) sum += tmp[y * w + x]
            for (y in 0 until h) {
                val lo = maxOf(0, y - r)
                val hi = minOf(h - 1, y + r)
                out[y * w + x] = (sum / (hi - lo + 1)).toFloat()
                if (y + r + 1 <= h - 1) sum += tmp[(y + r + 1) * w + x]
                if (y - r >= 0) sum -= tmp[(y - r) * w + x]
            }
        }
        return out
    }

    private fun guidedFilter(guide: FloatArray, p: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        val meanI = boxFilter(guide, w, h, r)
        val meanP = boxFilter(p, w, h, r)
        val ip = FloatArray(n)
        val ii = FloatArray(n)
        for (i in 0 until n) {
            ip[i] = guide[i] * p[i]
            ii[i] = guide[i] * guide[i]
        }
        val corrIp = boxFilter(ip, w, h, r)
        val corrII = boxFilter(ii, w, h, r)
        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = corrII[i] - meanI[i] * meanI[i]
            val cov = corrIp[i] - meanI[i] * meanP[i]
            a[i] = cov / (varI + eps)
            b[i] = meanP[i] - a[i] * meanI[i]
        }
        val meanA = boxFilter(a, w, h, r)
        val meanB = boxFilter(b, w, h, r)
        val q = FloatArray(n)
        for (i in 0 until n) {
            var v = meanA[i] * guide[i] + meanB[i]
            if (v < 0f) v = 0f
            if (v > 1f) v = 1f
            q[i] = v
        }
        return q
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
