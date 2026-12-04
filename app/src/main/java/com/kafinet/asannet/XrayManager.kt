package com.kafinet.asannet

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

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
        "https://raw.githubusercontent.com/itsyebekhe/Simorgh/main/subscriptions/normal/high_speed",
        "https://raw.githubusercontent.com/itsyebekhe/Simorgh/main/subscriptions/normal/mixed",
        "https://raw.githubusercontent.com/itsyebekhe/PSG/main/subscriptions/xray/mix",
        "https://raw.githubusercontent.com/morpheusadam/v2ray-config/main/subs/bundles/reality.txt",
        "https://raw.githubusercontent.com/morpheusadam/v2ray-config/main/subs/bundles/vless.txt",
        "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/All_Configs_Sub.txt"
    )

    private val mutex = Mutex()
    private val badUntil = ConcurrentHashMap<String, Long>()
    private const val BAD_TTL_MS = 30 * 60 * 1000L

    @Volatile
    var lastError: String? = null

    /** اگر آخرین اتصال تست واقعی «اینستاگرام داخل مرورگر برنامه» را رد کرده باشد، متن خطا اینجاست. */
    @Volatile
    var lastWebError: String? = null

    /** گزارش کوتاه آخرین «تست همه» (برای اینکه معلوم شود کار در کدام مرحله گیر کرده). */
    @Volatile
    var lastReport: String? = null
    @Volatile private var dbgStarted = false
    @Volatile private var dbgPassed = 0
    @Volatile private var dbgWebTried = 0
    @Volatile private var dbgWebErr: String? = null

    val available: Boolean get() = XrayCore.available

    fun isXrayEntry(e: ProxyEntry?): Boolean =
        e != null && e.host == "127.0.0.1" && e.name.startsWith(NAME_PREFIX)

    fun isBad(raw: String): Boolean = (badUntil[raw] ?: 0L) > System.currentTimeMillis()

    // ------------------------------------------------------------------ سلامت کانفیگ‌ها (ماندگار)

    /** نتیجه‌ی آخرین تست یک کانفیگ: سالم بود یا نه، و میانگین زمان پاسخ. */
    data class Health(val ok: Boolean, val ms: Long, val at: Long)

    private const val HEALTH_PREFS = "xray_health"
    private const val OK_TTL_MS = 60 * 60 * 1000L   // نشان «سالم» تا یک ساعت می‌ماند

    private fun hkey(raw: String): String =
        java.security.MessageDigest.getInstance("MD5").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** null یعنی هنوز تست نشده یا نتیجه‌ی تست قدیمی شده است. */
    fun health(context: Context, raw: String): Health? {
        val s = context.applicationContext.getSharedPreferences(HEALTH_PREFS, Context.MODE_PRIVATE)
            .getString(hkey(raw), null) ?: return null
        val p = s.split("|")
        if (p.size < 3) return null
        val at = p[1].toLongOrNull() ?: return null
        val ok = p[0] == "ok"
        val ttl = if (ok) OK_TTL_MS else BAD_TTL_MS
        if (System.currentTimeMillis() - at > ttl) return null
        return Health(ok, p[2].toLongOrNull() ?: 0L, at)
    }

    private fun markHealth(app: Context, raw: String, ok: Boolean, ms: Long) {
        val sp = app.getSharedPreferences(HEALTH_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val ed = sp.edit().putString(hkey(raw), (if (ok) "ok" else "bad") + "|" + now + "|" + ms)
        if (ok) badUntil.remove(raw) else badUntil[raw] = now + BAD_TTL_MS
        // نتیجه‌های خیلی قدیمی را پاک کن تا فایل بزرگ نشود
        if (sp.all.size > 800) {
            sp.all.forEach { (k, v) ->
                val at = (v as? String)?.split("|")?.getOrNull(1)?.toLongOrNull() ?: 0L
                if (now - at > OK_TTL_MS) ed.remove(k)
            }
        }
        ed.apply()
    }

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
    suspend fun connect(context: Context, raw: String, requireWorking: Boolean = true, strictWeb: Boolean = false): Long? =
        withContext(Dispatchers.IO) {
            mutex.withLock { connectLocked(context.applicationContext, raw, requireWorking, strictWeb) }
        }

    private suspend fun connectLocked(app: Context, raw: String, requireWorking: Boolean, strictWeb: Boolean): Long? {
        lastError = null
        lastWebError = null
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
            markHealth(app, raw, false, 0L)
            return null
        }
        delay(300)

        val ms = if (requireWorking) probe(port) else 0L
        if (ms == null) {
            XrayCore.stop()
            markHealth(app, raw, false, 0L)
            XrayRepository.reportAsync(app, raw, false)
            lastError = "اینستاگرام از این کانفیگ باز نشد"
            return null
        }
        badUntil.remove(raw)

        val name = XrayLinks.describe(raw)?.name ?: "کانفیگ"
        val entry = ProxyEntry(NAME_PREFIX + name, "socks5", "127.0.0.1", port)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE_LINK, raw).apply()
        withContext(Dispatchers.Main) { ProxyManager.setActive(app, entry) }

        if (requireWorking) {
            // تست واقعی: خودِ مرورگر برنامه (همان WebView صفحه‌ی «لینک») باید اینستاگرام را بالا بیاورد
            delay(600)
            val webErr = webCheck(app)
            lastWebError = webErr
            markHealth(app, raw, webErr == null, if (webErr == null) ms else 0L)
            XrayRepository.reportAsync(app, raw, webErr == null)
            if (webErr != null && strictWeb) {
                withContext(Dispatchers.Main) { ProxyManager.setActive(app, null) }   // موتور را هم خاموش می‌کند
                lastError = "اینستاگرام داخل مرورگر برنامه باز نشد: $webErr"
                return null
            }
        }
        return ms
    }

    /**
     * با پروکسی فعلی، اینستاگرام را داخل یک WebView پنهان باز می‌کند (همان مسیری که صفحه‌های «لینک» می‌روند).
     * null یعنی بالا آمد؛ وگرنه متن خطا (مثلاً net::ERR_CONNECTION_TIMED_OUT).
     */
    private suspend fun webCheck(app: Context, timeoutMs: Long = 20000L): String? =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<String?> { cont ->
                val handler = Handler(Looper.getMainLooper())
                var wv: WebView? = null
                var done = false
                lateinit var timeout: Runnable
                fun finish(r: String?) {
                    if (done) return
                    done = true
                    handler.removeCallbacks(timeout)
                    try {
                        wv?.stopLoading()
                        wv?.destroy()
                    } catch (e: Throwable) {
                    }
                    if (cont.isActive) cont.resume(r)
                }
                timeout = Runnable { finish("زمان تمام شد (صفحه بالا نیامد)") }
                try {
                    val w = WebView(app)
                    wv = w
                    w.settings.javaScriptEnabled = true
                    w.settings.domStorageEnabled = true
                    w.webViewClient = object : WebViewClient() {
                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) finish("${error?.description ?: "خطا"} (${error?.errorCode})")
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            finish(null)
                        }
                    }
                    w.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            if (newProgress >= 60) finish(null)
                        }
                    }
                    cont.invokeOnCancellation { handler.post { finish("لغو شد") } }
                    handler.postDelayed(timeout, timeoutMs)
                    w.loadUrl("https://www.instagram.com/")
                } catch (t: Throwable) {
                    finish("خطا در ساخت وب‌ویو: ${t.message}")
                }
            }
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
        val app = context.applicationContext
        val usable = links.filter { XrayLinks.describe(it) != null }
        // اول آن‌هایی که تست شده و سالم‌اند (سریع‌ترها اول)، بعد تست‌نشده‌ها به ترتیب لیست؛ خراب‌ها رد می‌شوند
        val good = usable.mapNotNull { r -> health(app, r)?.takeIf { it.ok }?.let { r to it.ms } }
            .sortedBy { it.second }.map { it.first }
        val goodSet = good.toSet()
        val rest = usable.filter { it !in goodSet && !isBad(it) && health(app, it) == null }
        val candidates = (good + rest).take(maxTries)
        for ((i, raw) in candidates.withIndex()) {
            coroutineContext.ensureActive()
            val nm = XrayLinks.describe(raw)?.name ?: ""
            withContext(Dispatchers.Main) { onProgress(i + 1, candidates.size, nm) }
            if (connect(context, raw, requireWorking = true, strictWeb = true) != null) return raw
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

    // ------------------------------------------------------------------ تست همه (بدون وصل شدن)

    /**
     * کانفیگ‌هایی که هنوز تست نشده‌اند را یکی‌یکی امتحان می‌کند و نتیجه را (سالم/خراب) ذخیره می‌کند تا در لیست
     * با نشان سبز دیده شود. وقتی [enough] کانفیگ سالم تازه پیدا شد متوقف می‌شود. اگر با V2Ray وصل بودی،
     * موقع تست موقتاً قطع می‌شود و بعد دوباره وصل می‌شود. تعداد کل سالم‌ها را برمی‌گرداند.
     */
    suspend fun testAll(
        context: Context,
        links: List<String>,
        maxTests: Int,
        enough: Int,
        onProgress: (i: Int, n: Int, name: String, good: Int, found: Boolean) -> Unit
    ): Int {
        val t0 = System.currentTimeMillis()
        val app = context.applicationContext
        val usable = links.filter { XrayLinks.describe(it) != null }
        val goodStart = usable.count { health(app, it)?.ok == true }
        val untested = usable.filter { health(app, it) == null }.take(maxTests)
        if (untested.isEmpty()) return goodStart
        lastError = null
        lastReport = null
        dbgStarted = false; dbgPassed = 0; dbgWebTried = 0; dbgWebErr = null

        // مرحله ۱ (چند ثانیه): سرورهایی که اصلاً به پورتشان نمی‌شود وصل شد، هم‌زمان رد می‌شوند
        withContext(Dispatchers.Main) { onProgress(0, untested.size, "مرحله ۱: بررسی سریع سرورها", goodStart, false) }
        val alive = tcpAlive(app, untested)
        if (alive.isEmpty()) {
            lastReport = "از ${untested.size} کانفیگ، هیچ سروری به پورتش وصل نشد (شاید اینترنت یا فیلترینگ شدید)."
            return goodStart
        }

        val prev = if (isXrayEntry(ProxyManager.active)) activeLink(app) else null
        if (prev != null) withContext(Dispatchers.Main) { ProxyManager.setActive(app, null) }

        var good = goodStart
        try {
            mutex.withLock {
                XrayCore.stop()
                // مرحله ۲ (حداکثر حدود ۳۰ ثانیه): چند موتور هم‌زمان، فقط تست اینستاگرام
                val passers = batchProbe(app, alive, t0, good, onProgress)
                dbgPassed = passers.size
                // مرحله ۳: هر کدام که رد شد، داخل مرورگر برنامه امتحان می‌شود (فقط همین‌ها «سالم» حساب می‌شوند)
                for ((i, pr) in passers.withIndex()) {
                    coroutineContext.ensureActive()
                    if (System.currentTimeMillis() - t0 > TEST_BUDGET_MS) break
                    val nm = XrayLinks.describe(pr.first)?.name ?: ""
                    withContext(Dispatchers.Main) { onProgress(i + 1, passers.size, "مرحله ۳: تست مرورگر برنامه • $nm", good, false) }
                    if (webTest(app, pr.first, pr.second)) {
                        good++
                        withContext(Dispatchers.Main) { onProgress(i + 1, passers.size, nm, good, true) }
                        if (good - goodStart >= enough) break
                    }
                }
            }
        } finally {
            if (prev != null) withContext(NonCancellable) { connect(app, prev, false) }
        }
        lastReport = "بررسی‌شده: ${untested.size}\n" +
            "سرور زنده (وصل شدن به پورت): ${alive.size}\n" +
            "موتور V2Ray روشن شد: " + (if (dbgStarted) "بله" else "نه") + "\n" +
            "اینستاگرام از طریق کانفیگ باز شد (تست سریع): $dbgPassed\n" +
            "در مرورگر برنامه امتحان شد: $dbgWebTried  •  تأیید شد: ${good - goodStart}" +
            (dbgWebErr?.let { "\nنمونه خطای مرورگر: $it" } ?: "")
        return good
    }

    private const val TEST_BUDGET_MS = 52_000L       // بعد از این، کانفیگ تازه‌ای وارد مرحله‌ی ۳ نمی‌شود
    private const val PARALLEL_DEADLINE_MS = 28_000L // بعد از این، مرحله‌ی ۲ کانفیگ تازه‌ای شروع نمی‌کند

    private val portLock = Any()
    private val usedPorts = HashSet<Int>()

    private fun reservePort(): Int = synchronized(portLock) {
        var p: Int
        do { p = freePort() } while (!usedPorts.add(p))
        p
    }

    private fun releasePort(p: Int) {
        synchronized(portLock) { usedPorts.remove(p) }
    }

    // ------------------------------------------------------------------ تست دسته‌ای (یک موتور، ده‌ها کانفیگ)

    /** یک رشته‌ی نخ بزرگ برای تست‌های شبکه (Dispatchers.IO فقط ۶۴ کار هم‌زمان را قبول می‌کند). */
    private val netDispatcher by lazy {
        val ex = java.util.concurrent.Executors.newFixedThreadPool(300) as java.util.concurrent.ThreadPoolExecutor
        ex.setKeepAliveTime(5, java.util.concurrent.TimeUnit.SECONDS)
        ex.allowCoreThreadTimeOut(true)
        ex.asCoroutineDispatcher()
    }

    private const val BATCH_SIZE = 250

    private class Piece(val raw: String, val port: Int, val inbound: JSONObject, val outbound: JSONObject)

    /** چند کانفیگ را در «یک» فایل Xray می‌گذارد: هر کانفیگ یک پورت SOCKS جدا دارد و فقط به خروجی خودش می‌رود. */
    private fun assemble(ps: List<Piece>): String {
        val inbounds = JSONArray()
        val outbounds = JSONArray()
        val rules = JSONArray()
        for ((i, p) in ps.withIndex()) {
            p.inbound.put("tag", "i$i")
            p.outbound.put("tag", "o$i")
            inbounds.put(p.inbound)
            outbounds.put(p.outbound)
            rules.put(JSONObject().put("type", "field")
                .put("inboundTag", JSONArray().put("i$i")).put("outboundTag", "o$i"))
        }
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "none"))
            // فقط DNS رمزنگاری‌شده؛ DNS معمولی در ایران جواب جعلی می‌دهد (برای حالت «بدون سرور» لازم است)
            .put("dns", JSONObject().put("servers", JSONArray().put("https+local://1.1.1.1/dns-query").put("https+local://8.8.8.8/dns-query")).put("queryStrategy", "UseIPv4"))
            .put("inbounds", inbounds)
            .put("outbounds", outbounds)
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
            .toString()
    }

    /**
     * مرحله‌ی ۲: کانفیگ‌ها دسته‌های ۲۵۰تایی می‌شوند؛ هر دسته با یک موتور روشن و هر ۱۰۰ تا هم‌زمان با اینستاگرام
     * تست می‌شوند (حدود ۵ ثانیه برای هر دسته). خروجی: (لینک، ms) آن‌هایی که اینستاگرام را باز کردند، سریع‌ترها اول.
     */
    private suspend fun batchProbe(
        app: Context,
        raws: List<String>,
        t0: Long,
        good0: Int,
        onProgress: (i: Int, n: Int, name: String, good: Int, found: Boolean) -> Unit
    ): List<Pair<String, Long>> {
        val passers = ArrayList<Pair<String, Long>>()
        val started = BooleanArray(1)
        var done = 0
        for (batch in raws.chunked(BATCH_SIZE)) {
            coroutineContext.ensureActive()
            if (System.currentTimeMillis() - t0 > PARALLEL_DEADLINE_MS) break
            withContext(Dispatchers.Main) { onProgress(done, raws.size, "مرحله ۲: تست سریع کانفیگ‌ها", good0, false) }

            val ports = ArrayList<Int>()
            try {
                val pieces = coroutineScope {
                    batch.map { raw ->
                        val port = reservePort()
                        ports.add(port)
                        async(netDispatcher) {
                            val cfg = XrayLinks.toConfig(raw, port)
                            if (cfg == null) {
                                markHealth(app, raw, false, 0L)
                                null
                            } else {
                                val j = JSONObject(cfg)
                                Piece(raw, port,
                                    j.getJSONArray("inbounds").getJSONObject(0),
                                    j.getJSONArray("outbounds").getJSONObject(0))
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                passers.addAll(probePieces(app, pieces, started))
            } finally {
                ports.forEach { releasePort(it) }
            }
            done += batch.size
        }
        dbgStarted = started[0]
        if (!started[0]) lastError = "موتور V2Ray روشن نشد"
        return passers.sortedBy { it.second }
    }

    private suspend fun probePieces(app: Context, ps: List<Piece>, started: BooleanArray): List<Pair<String, Long>> {
        if (ps.isEmpty()) return emptyList()
        val h = XrayCore.startDetached(app, assemble(ps))
        if (h == null) {
            // یک کانفیگ ناسازگار کل دسته را خراب می‌کند؛ دسته را نصف می‌کنیم تا خراب پیدا شود
            if (ps.size == 1) {
                if (started[0]) markHealth(app, ps[0].raw, false, 0L)
                return emptyList()
            }
            val mid = ps.size / 2
            return probePieces(app, ps.subList(0, mid), started) + probePieces(app, ps.subList(mid, ps.size), started)
        }
        started[0] = true
        try {
            delay(150)
            val res = coroutineScope {
                ps.map { p -> async(netDispatcher) { p to probeOne(p.port, PROBES[0], 6000, deep = true) } }.awaitAll()
            }
            val out = ArrayList<Pair<String, Long>>()
            for ((p, ms) in res) {
                if (ms != null) out.add(p.raw to ms) else markHealth(app, p.raw, false, 0L)
            }
            return out
        } finally {
            XrayCore.stopDetached(h)
        }
    }

    /** تست نهایی: کانفیگ را روشن می‌کند و اینستاگرام را داخل مرورگر برنامه باز می‌کند. */
    private suspend fun webTest(app: Context, raw: String, ms: Long): Boolean {
        XrayCore.stop()
        val port = reservePort()
        try {
            val cfg = XrayLinks.toConfig(raw, port)
            if (cfg == null || XrayCore.start(app, cfg) != null) {
                markHealth(app, raw, false, 0L)
                return false
            }
            delay(150)
            val name = XrayLinks.describe(raw)?.name ?: "کانفیگ"
            val entry = ProxyEntry(NAME_PREFIX + name, "socks5", "127.0.0.1", port)
            withContext(Dispatchers.Main) { ProxyManager.setActive(app, entry) }
            delay(300)
            val err = try {
                webCheck(app, 7000L)
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { ProxyManager.setActive(app, null) }
            }
            val ok = err == null
            dbgWebTried++
            if (!ok && dbgWebErr == null) dbgWebErr = err
            markHealth(app, raw, ok, if (ok) ms else 0L)
            XrayRepository.reportAsync(app, raw, ok)
            return ok
        } finally {
            releasePort(port)
            XrayCore.stop()
        }
    }

    /** هم‌زمان (۳۰۰ تا) فقط وصل شدن TCP به سرور را امتحان می‌کند؛ نرسیده‌ها «خراب» ثبت می‌شوند. */
    private suspend fun tcpAlive(app: Context, raws: List<String>): List<String> {
        val res = coroutineScope {
            raws.map { raw ->
                async(netDispatcher) {
                    val d = XrayLinks.describe(raw)
                    val ok = XrayLinks.isFragment(raw) || d != null && try {
                        java.net.Socket().use { it.connect(InetSocketAddress(d.host, d.port), 1800) }
                        true
                    } catch (e: Exception) {
                        false
                    }
                    raw to ok
                }
            }.awaitAll()
        }
        val alive = ArrayList<String>()
        for ((raw, ok) in res) {
            if (ok) alive.add(raw) else markHealth(app, raw, false, 0L)
        }
        return alive
    }

    // ------------------------------------------------------------------ تست از طریق موتور

    private val PROBES = listOf(
        "https://www.instagram.com/",
        "https://www.youtube.com/generate_204",
        "https://telegram.org/"
    )

    /**
     * سه سایت هم‌زمان تست می‌شوند. اینستاگرام حتماً باید باز شود (و واقعاً داده برسد) و حداقل یکی از دو
     * سایت دیگر هم. میانگین زمان (ms) یا null.
     */
    private suspend fun probe(port: Int): Long? {
        // تردهای بلاک‌شونده را با scope جدا می‌اندازیم تا اگر اینستاگرام رد شد، منتظر بقیه نمانیم
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val ds = PROBES.mapIndexed { i, u -> scope.async { probeOne(port, u, 5000, deep = i == 0) } }
            val insta = ds[0].await() ?: return null          // اینستاگرام رد شد: همین‌جا تمام
            val others = ds.drop(1).awaitAll().filterNotNull()
            if (others.isEmpty()) return null
            return ((insta + others.sum()) / (1 + others.size)).coerceAtLeast(1L)
        } finally {
            scope.cancel()
        }
    }

    /** زمان پاسخ (ms) یا null. در حالت deep باید حداقل ۱ کیلوبایت از صفحه هم برسد. */
    private fun probeOne(port: Int, url: String, timeoutMs: Int, deep: Boolean): Long? = try {
        val t0 = System.currentTimeMillis()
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
        var ok = code in 200..399
        if (ok && deep && code == 200) {
            val n = c.inputStream.use { ins ->
                val buf = ByteArray(8192)
                var tot = 0
                while (tot < 4096) {
                    val r = ins.read(buf)
                    if (r < 0) break
                    tot += r
                }
                tot
            }
            ok = n >= 1024
        }
        c.disconnect()
        if (ok) System.currentTimeMillis() - t0 else null
    } catch (e: Exception) {
        null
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
        return importFrom(context, DEFAULT_SOURCES.joinToString("\n"), 400)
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
