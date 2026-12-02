package com.kafinet.asannet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/* ===================================================================
 *  ذخیره و بازیابی پروژه‌ی «استودیو» (یک پروژه‌ی ذخیره‌شده، خودکار).
 *  همه‌ی لایه‌ها قابل ویرایش می‌مانند: عکس‌ها به‌صورت فایل و بقیه به‌صورت JSON ذخیره می‌شوند.
 * =================================================================== */
object StudioProject {

    private fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "studio_project")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun exists(ctx: Context): Boolean {
        val f = File(dir(ctx), "project.json")
        return f.exists() && f.length() > 10
    }

    fun clear(ctx: Context) {
        val d = dir(ctx)
        val files = d.listFiles() ?: return
        for (f in files) f.delete()
    }

    private fun hasTransparency(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        val w = b.width
        val h = b.height
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (px in row) {
                if ((px ushr 24) < 250) return true
            }
            y += 3
        }
        return false
    }

    private fun strokesToJson(list: List<StudioStroke>): JSONArray {
        val arr = JSONArray()
        for (st in list) {
            val o = JSONObject()
            o.put("c", st.color)
            o.put("w", st.width.toDouble())
            o.put("m", st.mode)
            val pts = JSONArray()
            for (i in 0 until st.n) pts.put(Math.round(st.pts[i] * 10f) / 10.0)
            o.put("p", pts)
            arr.put(o)
        }
        return arr
    }

    private fun strokesFromJson(arr: JSONArray?, into: ArrayList<StudioStroke>) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val st = StudioStroke(o.getInt("c"), o.getDouble("w").toFloat(), o.getInt("m"))
            val pts = o.getJSONArray("p")
            var k = 0
            while (k + 1 < pts.length()) {
                st.add(pts.getDouble(k).toFloat(), pts.getDouble(k + 1).toFloat())
                k += 2
            }
            into.add(st)
        }
    }

    private fun baseToJson(l: StudioLayer, type: String): JSONObject {
        val o = JSONObject()
        o.put("t", type)
        o.put("id", l.id)
        o.put("name", l.name)
        o.put("cx", l.cx.toDouble())
        o.put("cy", l.cy.toDouble())
        o.put("sc", l.scale.toDouble())
        o.put("rot", l.rotation.toDouble())
        o.put("a", l.alpha)
        o.put("vis", l.visible)
        o.put("lock", l.locked)
        o.put("fx", l.flipX)
        o.put("fy", l.flipY)
        return o
    }

    private fun readBase(o: JSONObject, l: StudioLayer) {
        l.id = o.getLong("id")
        l.name = o.optString("name")
        l.cx = o.getDouble("cx").toFloat()
        l.cy = o.getDouble("cy").toFloat()
        l.scale = o.getDouble("sc").toFloat()
        l.rotation = o.getDouble("rot").toFloat()
        l.alpha = o.getInt("a")
        l.visible = o.optBoolean("vis", true)
        l.locked = o.optBoolean("lock", false)
        l.flipX = o.optBoolean("fx", false)
        l.flipY = o.optBoolean("fy", false)
    }

    /** باید روی ترد پس‌زمینه صدا زده شود. snap باید کپیِ مستقلی از لایه‌ها باشد. */
    fun save(ctx: Context, snap: StudioSnapshot): Boolean {
        try {
            val d = dir(ctx)
            val root = JSONObject()
            root.put("v", 1)
            root.put("w", snap.w)
            root.put("h", snap.h)
            root.put("bg", snap.bg)
            val layers = JSONArray()
            val keep = HashSet<String>()
            keep.add("project.json")
            for (l in snap.layers) {
                if (l is StudioPhotoLayer) {
                    val o = baseToJson(l, "photo")
                    val opaque = !hasTransparency(l.bitmap)
                    val fname = "photo_" + l.id + (if (opaque) ".jpg" else ".png")
                    keep.add(fname)
                    val f = File(d, fname)
                    if (!f.exists() || f.length() < 100) {
                        val tmp = File(d, fname + ".part")
                        FileOutputStream(tmp).use { out ->
                            if (opaque) l.bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                            else l.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        if (f.exists()) f.delete()
                        tmp.renameTo(f)
                    }
                    o.put("file", fname)
                    o.put("br", l.brightness)
                    o.put("co", l.contrast)
                    o.put("sa", l.saturation)
                    o.put("wa", l.warmth)
                    o.put("ex", l.exposure)
                    o.put("fi", l.filterIndex)
                    o.put("fs", l.filterStrength)
                    o.put("strokes", strokesToJson(l.strokes))
                    layers.put(o)
                } else if (l is StudioTextLayer) {
                    val o = baseToJson(l, "text")
                    o.put("text", l.text)
                    o.put("font", l.fontKey)
                    o.put("size", l.sizePx.toDouble())
                    o.put("color", l.color)
                    o.put("align", l.alignMode)
                    o.put("box", l.boxWidth.toDouble())
                    o.put("ow", l.outlineWidth.toDouble())
                    o.put("oc", l.outlineColor)
                    o.put("sh", l.shadow)
                    o.put("gl", l.glow)
                    o.put("glc", l.glowColor)
                    o.put("ug", l.useGradient)
                    o.put("ge", l.gradEnd)
                    layers.put(o)
                } else if (l is StudioShapeLayer) {
                    val o = baseToJson(l, "shape")
                    o.put("kind", l.kind)
                    o.put("sw", l.w.toDouble())
                    o.put("sh", l.h.toDouble())
                    o.put("fill", l.fillColor)
                    o.put("stroke", l.strokeColor)
                    o.put("stw", l.strokeWidth.toDouble())
                    o.put("ug", l.useGradient)
                    o.put("ge", l.gradEnd)
                    layers.put(o)
                } else if (l is StudioDrawLayer) {
                    val o = baseToJson(l, "draw")
                    o.put("dw", l.contentWidth().toDouble())
                    o.put("dh", l.contentHeight().toDouble())
                    o.put("strokes", strokesToJson(l.strokes))
                    layers.put(o)
                }
            }
            root.put("layers", layers)
            val tmp = File(d, "project.json.part")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            val target = File(d, "project.json")
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) return false
            // پاک‌کردن عکس‌هایی که دیگر در پروژه نیستند
            val all = d.listFiles()
            if (all != null) {
                for (f in all) {
                    if (!keep.contains(f.name)) f.delete()
                }
            }
            return true
        } catch (e: Throwable) {
            return false
        }
    }

    /** پروژه‌ی ذخیره‌شده را می‌خواند (باید روی ترد پس‌زمینه صدا زده شود). null یعنی نشد. */
    fun load(ctx: Context): StudioSnapshot? {
        try {
            val d = dir(ctx)
            val f = File(d, "project.json")
            if (!f.exists()) return null
            val root = JSONObject(f.readText(Charsets.UTF_8))
            val layers = ArrayList<StudioLayer>()
            val arr = root.getJSONArray("layers")
            var maxId = 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val type = o.getString("t")
                var layer: StudioLayer? = null
                if (type == "photo") {
                    val bmp = BitmapFactory.decodeFile(File(d, o.getString("file")).path) ?: continue
                    val l = StudioPhotoLayer(bmp)
                    l.brightness = o.optInt("br", 0)
                    l.contrast = o.optInt("co", 0)
                    l.saturation = o.optInt("sa", 0)
                    l.warmth = o.optInt("wa", 0)
                    l.exposure = o.optInt("ex", 0)
                    l.filterIndex = o.optInt("fi", 0)
                    l.filterStrength = o.optInt("fs", 100)
                    strokesFromJson(o.optJSONArray("strokes"), l.strokes)
                    layer = l
                } else if (type == "text") {
                    val l = StudioTextLayer(o.optString("text"))
                    l.fontKey = o.optString("font", StudioFonts.KEY_FA_DEFAULT)
                    l.face = StudioFonts.resolve(ctx, l.fontKey)
                    l.sizePx = o.getDouble("size").toFloat()
                    l.color = o.getInt("color")
                    l.alignMode = o.optInt("align", 0)
                    l.boxWidth = o.getDouble("box").toFloat()
                    l.outlineWidth = o.optDouble("ow", 0.0).toFloat()
                    l.outlineColor = o.optInt("oc", 0xFF000000.toInt())
                    l.shadow = o.optBoolean("sh", false)
                    l.glow = o.optBoolean("gl", false)
                    l.glowColor = o.optInt("glc", 0xFF22D3EE.toInt())
                    l.useGradient = o.optBoolean("ug", false)
                    l.gradEnd = o.optInt("ge", 0xFF9CA3AF.toInt())
                    layer = l
                } else if (type == "shape") {
                    val l = StudioShapeLayer(o.getInt("kind"))
                    l.w = o.getDouble("sw").toFloat()
                    l.h = o.getDouble("sh").toFloat()
                    l.fillColor = o.getInt("fill")
                    l.strokeColor = o.getInt("stroke")
                    l.strokeWidth = o.optDouble("stw", 0.0).toFloat()
                    l.useGradient = o.optBoolean("ug", false)
                    l.gradEnd = o.optInt("ge", 0xFF7C3AED.toInt())
                    layer = l
                } else if (type == "draw") {
                    val l = StudioDrawLayer(o.getDouble("dw").toFloat(), o.getDouble("dh").toFloat())
                    strokesFromJson(o.optJSONArray("strokes"), l.strokes)
                    layer = l
                }
                if (layer != null) {
                    readBase(o, layer)
                    if (layer.id > maxId) maxId = layer.id
                    layers.add(layer)
                }
            }
            StudioIds.ensureAbove(maxId)
            return StudioSnapshot(root.getInt("w"), root.getInt("h"), root.getInt("bg"), layers, -1L)
        } catch (e: Throwable) {
            return null
        }
    }
}
