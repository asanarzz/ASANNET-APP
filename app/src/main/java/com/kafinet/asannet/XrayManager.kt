package com.kafinet.asannet

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * اتصال با کانفیگ V2Ray: موتور Xray یک پروکسی SOCKS5 محلی (127.0.0.1) بالا می‌آورد و بقیه‌ی برنامه
 * (WebView و ...) همان را مثل هر پروکسی دیگر از طریق [ProxyManager] استفاده می‌کنند.
 */
object XrayManager {

    private const val PREFS = "xray_prefs"
    private const val KEY_ACTIVE_LINK = "active_link"
    const val NAME_PREFIX = "V2Ray: "

    /** لیست‌های رایگان و عمومی که با «دریافت لیست آماده» خوانده می‌شود. */
    val DEFAULT_SOURCES = listOf(
        "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Splitted-By-Protocol/vless.txt",
        "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Splitted-By-Protocol/trojan.txt",
        "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Splitted-By-Protocol/vmess.txt"
    )

    private val mutex = Mutex()
    private val badUntil = ConcurrentHashMap<String, Long>()
    private const val BAD_TTL_MS = 30 * 60 * 1000L

    @Volatile
    var lastError: String? = null

    val available: Boolean get() = XrayCore.available

    fun isXrayEntry(e: ProxyEntry?): Boolean =
        e != null && e.host == "127.0.0.1" && e.name.startsWith(NAME_PREFIX)

    fun isBad(raw: String): Boolean = (badUntil[raw] ?: 0L) > System.currentTimeMillis()

    /** لینکی که الان وصل است (اگر باشد). */
    fun activeLink(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACTIVE_LINK, null)

    /** از [ProxyManager.setActive] صدا زده می‌شود: اگر پروکسی عوض شد یا قطع شد، موتور Xray هم خاموش می‌شود. */
    fun onProxyChanged(context: Context, entry: ProxyEntry?) {
        if (isXrayEntry(entry)) return
        if (!XrayCore.available) return
        XrayCore.stop()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_ACTIVE_LINK).apply()
    }

    private fun freePort(): Int =
        ServerSocket(0, 0, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    // ------------------------------------------------------------------ اتصال

    /**
     * این کانفیگ را روشن و با چند سایت فیلترشده تست می‌کند. اگر کار کرد، همه‌ی برنامه را به آن وصل می‌کند
     * و زمان پاسخ (ms) را برمی‌گرداند؛ وگرنه null ([lastError] علت را دارد).
     * اگر [requireWorking] برابر false باشد، تست را رد می‌کند (برای وقتی که کاربر دستی اصرار دارد).
     */
    suspend fun connect(context: Context, raw: String, requireWorking: Boolean = true): Long? =
        withContext(Dispatchers.IO) {
            mutex.withLock { connectLocked(context.applicationContext, raw, requireWorking) }
        }

    private suspend fun connectLocked(app: Context, raw: String, requireWorking: Boolean): Long? {
        lastError = null
        if (!XrayCore.available) {
            lastError = "موتور V2Ray داخل این نسخه‌ی اپ نیست"
            return null
        }
        XrayLinks.describe(raw) ?: run {
            lastError = "این نوع لینک پشتیبانی نمی‌شود"
            return null
        }
        // اگر قبلاً با V2Ray وصل بود، اول قطعش می‌کنیم (این کار موتور را هم خاموش می‌کند)
        withContext(Dispatchers.Main) {
            if (isXrayEntry(ProxyManager.active)) ProxyManager.setActive(app, null)
        }
        XrayCore.stop()

        val port = freePort()
        val cfg = XrayLinks.toConfig(raw, port)
        if (cfg == null) {
            lastError = "ساخت کانفیگ ناموفق بود"
            return null
        }
        val err = XrayCore.start(app, cfg)
        if (err != null) {
            lastError = err
            badUntil[raw] = System.currentTimeMillis() + BAD_TTL_MS
            return null
        }
        delay(300)

        val ms = if (requireWorking) probe(port) else 0L
        if (requireWorking) XrayRepository.reportAsync(app, raw, ms != null)
        if (ms == null) {
            XrayCore.stop()
            badUntil[raw] = System.currentTimeMillis() + BAD_TTL_MS
            lastError = "به سایت‌های فیلترشده نرسید"
            return null
        }
        badUntil.remove(raw)

        val name = XrayLinks.describe(raw)?.name ?: "کانفیگ"
        val entry = ProxyEntry(NAME_PREFIX + name, "socks5", "127.0.0.1", port)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE_LINK, raw).apply()
        withContext(Dispatchers.Main) { ProxyManager.setActive(app, entry) }
        return ms
    }

    /**
     * از اولین لینک‌های لیست شروع می‌کند و هر کدام را تا وقتی یکی کار کند امتحان می‌کند.
     * لینکی که قبلاً (در ۳۰ دقیقه‌ی اخیر) خراب بوده رد می‌شود. raw لینکِ وصل‌شده را برمی‌گرداند یا null.
     */
    suspend fun autoConnect(
        context: Context,
        links: List<String>,
        maxTries: Int,
        onProgress: (tried: Int, total: Int, name: String) -> Unit
    ): String? {
        val candidates = links.filter { !isBad(it) && XrayLinks.describe(it) != null }.take(maxTries)   // ترتیب لیست (سالم‌ها اول) حفظ می‌شود
        for ((i, raw) in candidates.withIndex()) {
            coroutineContext.ensureActive()
            val nm = XrayLinks.describe(raw)?.name ?: ""
            withContext(Dispatchers.Main) { onProgress(i + 1, candidates.size, nm) }
            if (connect(context, raw) != null) return raw
        }
        return null
    }

    fun disconnect(context: Context) {
        ProxyManager.setActive(context, null)   // این خودش موتور Xray را هم خاموش می‌کند
    }

    /** بعد از باز شدن اپ: اگر قبلاً با V2Ray وصل بوده، دوباره بی‌صدا وصل می‌شود. */
    fun restoreAsync(context: Context) {
        val app = context.applicationContext
        val raw = activeLink(app)
        if (raw == null || !XrayCore.available) return
        CoroutineScope(Dispatchers.IO).launch {
            mutex.withLock {
                try {
                    val port = freePort()
                    val cfg = XrayLinks.toConfig(raw, port) ?: return@withLock
                    if (XrayCore.start(app, cfg) != null) {
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_ACTIVE_LINK).apply()
                        return@withLock
                    }
                    delay(300)
                    val name = XrayLinks.describe(raw)?.name ?: "کانفیگ"
                    val entry = ProxyEntry(NAME_PREFIX + name, "socks5", "127.0.0.1", port)
                    withContext(Dispatchers.Main) { ProxyManager.setActive(app, entry) }
                } catch (e: Exception) {
                    // اهمیتی ندارد؛ کاربر دوباره وصل می‌شود
                }
            }
        }
    }

    // ------------------------------------------------------------------ تست از طریق موتور

    private val PROBES = listOf(
        "https://www.instagram.com/",
        "https://www.youtube.com/generate_204",
        "https://telegram.org/"
    )

    /** حداقل ۲ تا از ۳ سایت فیلترشده باید باز شوند. میانگین زمان (ms) یا null. */
    private fun probe(port: Int): Long? {
        var ok = 0
        var fail = 0
        var total = 0L
        for (u in PROBES) {
            val t0 = System.currentTimeMillis()
            if (probeOne(port, u, 8000)) {
                ok++
                total += System.currentTimeMillis() - t0
            } else {
                fail++
            }
            if (ok >= 2 || fail >= 2) break
        }
        return if (ok >= 2) (total / ok).coerceAtLeast(1L) else null
    }

    private fun probeOne(port: Int, url: String, timeoutMs: Int): Boolean = try {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val c = URL(url).openConnection(proxy) as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.instanceFollowRedirects = false
        c.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        )
        val code = c.responseCode
        c.disconnect()
        code in 200..399
    } catch (e: Exception) {
        false
    }

    // ------------------------------------------------------------------ گرفتن لیست

    /**
     * ورودی می‌تواند لینک‌های vless:// ... یا آدرس https یک فایل لیست (حتی «اشتراک» base64) باشد.
     * از هر آدرس حداکثر [perSource] لینک (به‌صورت تصادفی) برداشته می‌شود. خروجی: (لینک‌های پیدا‌شده، تازه‌های اضافه‌شده).
     */
    suspend fun importFrom(context: Context, input: String, perSource: Int = 150): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            val direct = XrayLinks.extract(input)
            var rest = input
            direct.forEach { rest = rest.replace(it, " ") }
            val urls = Regex("https?://[^\\s\"'<>]+").findAll(rest).map { it.value }.distinct().toList()

            val all = ArrayList<String>(direct)
            for (u in urls) {
                val text = fetchText(u) ?: continue
                all.addAll(XrayLinks.extract(text).shuffled().take(perSource * 3))
            }
            val usable = all.distinct().filter { XrayLinks.describe(it) != null }
            val picked = if (urls.isEmpty()) usable else (direct.filter { XrayLinks.describe(it) != null } +
                usable.filter { it !in direct }.take(perSource * urls.size))
            Pair(picked.size, XrayLinks.add(context.applicationContext, picked))
        }

    /**
     * لیست آماده را می‌گیرد: اول از سرور خودمان (کانفیگ‌های پنل، سالم‌ها اول)؛
     * اگر سرور چیزی نداشت یا در دسترس نبود، از لیست‌های عمومی گیت‌هاب. (تعداد پیدا‌شده، تعداد تازه)
     */
    suspend fun importDefaults(context: Context): Pair<Int, Int> {
        val before = XrayLinks.loadAll(context).toSet()
        val server = XrayRepository.fetchRanked(context)
        if (!server.isNullOrEmpty()) {
            val usable = server.filter { XrayLinks.describe(it) != null }
            return Pair(usable.size, usable.count { it !in before })
        }
        return importFrom(context, DEFAULT_SOURCES.joinToString("\n"), 150)
    }

    private fun fetchText(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        val ok = c.responseCode in 200..299
        val text = if (ok) {
            c.inputStream.use { ins ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = ins.read(chunk)
                    if (n < 0 || total > 8 * 1024 * 1024) break
                    buf.write(chunk, 0, n)
                    total += n
                }
                buf.toString("UTF-8")
            }
        } else null
        c.disconnect()
        text
    } catch (e: Exception) {
        null
    }
}
