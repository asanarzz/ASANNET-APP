package com.kafinet.asannet

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest

/**
 * کانفیگ‌های V2Ray که مدیر در پنل گذاشته (یا خودکار از منبع‌ها گرفته شده). Supabase آن‌ها را رتبه‌بندی می‌کند:
 * اول کانفیگ‌هایی که گوشی‌های دیگر «کار کرد» گزارش کرده‌اند. نتیجه‌ی تست هر گوشی هم به همین رتبه‌بندی کمک می‌کند.
 */
object XrayRepository {

    private fun routes(): List<Proxy> =
        listOfNotNull(Proxy.NO_PROXY, ProxyManager.active?.toJavaProxy()).distinct()

    /** لیست رتبه‌بندی‌شده از سرور؛ null یعنی نشد (لیست قبلی سر جایش می‌ماند). */
    suspend fun fetchRanked(context: Context, limit: Int = 300): List<String>? = withContext(Dispatchers.IO) {
        val base = context.getString(R.string.supabase_url).trimEnd('/')
        val key = context.getString(R.string.supabase_anon_key)
        if (base.isBlank() || key.isBlank()) return@withContext null
        val body = JSONObject().put("lim", limit).toString().toByteArray(Charsets.UTF_8)
        for (route in routes()) {
            try {
                val conn = URL("$base/rest/v1/rpc/xray_ranked").openConnection(route) as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000
                conn.readTimeout = 12000
                conn.setRequestProperty("apikey", key)
                conn.setRequestProperty("Authorization", "Bearer $key")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body) }
                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    continue
                }
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val arr = JSONArray(text)
                val list = (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optString("link").takeIf { l -> l.isNotBlank() } }
                XrayLinks.saveServer(context, list)
                return@withContext list
            } catch (e: Exception) {
                // مسیر بعدی
            }
        }
        null
    }

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** نتیجه‌ی تست یک کانفیگ (فقط کار کرد / نکرد) به سرور فرستاده می‌شود؛ هیچ اطلاعات شخصی‌ای نمی‌رود. */
    fun reportAsync(context: Context, link: String, ok: Boolean) {
        val app = context.applicationContext
        if (!XrayLinks.loadServer(app).contains(link)) return   // فقط کانفیگ‌هایی که سرور خودش می‌شناسد
        CoroutineScope(Dispatchers.IO).launch {
            val base = app.getString(R.string.supabase_url).trimEnd('/')
            val key = app.getString(R.string.supabase_anon_key)
            if (base.isBlank() || key.isBlank()) return@launch
            val row = JSONObject().put("proxy_key", "xray:" + md5(link)).put("ok", ok).put("ms", JSONObject.NULL)
            val bytes = JSONArray().put(row).toString().toByteArray(Charsets.UTF_8)
            for (route in routes()) {
                try {
                    val conn = URL("$base/rest/v1/proxy_reports").openConnection(route) as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.setRequestProperty("apikey", key)
                    conn.setRequestProperty("Authorization", "Bearer $key")
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("Prefer", "return=minimal")
                    conn.outputStream.use { it.write(bytes) }
                    val code = conn.responseCode
                    conn.disconnect()
                    if (code in 200..299) return@launch
                } catch (e: Exception) {
                    // مسیر بعدی
                }
            }
        }
    }
}
