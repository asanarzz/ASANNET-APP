package com.kafinet.asannet

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLDecoder

/** یک کانفیگ V2Ray (لینک vless:// ، vmess:// ، trojan:// یا ss://) آماده‌ی نمایش در لیست. */
data class XrayLink(
    val raw: String,
    val name: String,
    val protocol: String,   // vless / vmess / trojan / ss
    val host: String,
    val port: Int
)

/**
 * خواندن لینک‌های V2Ray، ساختن کانفیگ JSON موتور Xray از روی آن‌ها، و نگه‌داری لیست در گوشی.
 */
object XrayLinks {

    private const val PREFS = "xray_prefs"
    private const val KEY_LINKS = "links"
    const val MAX_LINKS = 3000

    private val LINK_REGEX = Regex("(?i)\\b(?:vless|vmess|trojan|ss)://[^\\s\"'<>`]+")

    private class Parsed(
        val protocol: String,
        val name: String,
        val host: String,
        val port: Int,
        val user: String,                 // uuid یا رمز
        val params: Map<String, String>   // پارامترهای لینک (type, security, sni, ...)
    )

    // ------------------------------------------------------------------ ذخیره‌سازی

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LINKS, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private const val KEY_SERVER = "server_links"

    /** کانفیگ‌هایی که از سرور (پنل مدیریت) آمده‌اند، به ترتیب رتبه (سالم‌ها اول). */
    fun loadServer(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SERVER, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveServer(context: Context, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SERVER, arr.toString()).apply()
    }

    /** سرور + دستیِ خود کاربر، بدون تکرار؛ ترتیب سرور حفظ می‌شود. */
    // ---- «مستقیم + شکستن بسته» (بدون هیچ سرور و کانفیگی؛ همان fragment مهسا ان‌جی). چند حالت برای امتحان.
    const val FRAG_PREFIX = "fragment://"
    private val FRAGMENTS = listOf(
        FRAG_PREFIX + "direct?pk=tlshello&len=100-200&int=10-20#بدون سرور: شکستن بسته (۱)",
        FRAG_PREFIX + "direct?pk=tlshello&len=10-30&int=10-20#بدون سرور: شکستن بسته (۲)",
        FRAG_PREFIX + "direct?pk=tlshello&len=50-100&int=5-10#بدون سرور: شکستن بسته (۳)",
        FRAG_PREFIX + "direct?pk=1-3&len=100-200&int=10-20#بدون سرور: شکستن بسته (۴)"
    )

    fun isFragment(raw: String): Boolean = raw.startsWith(FRAG_PREFIX)

    private fun fragDescribe(raw: String): XrayLink =
        XrayLink(raw, raw.substringAfter('#', "مستقیم"), "fragment", "مستقیم", 0)

    private fun fragConfig(raw: String, socksPort: Int): String {
        val q = parseQuery(raw.substringAfter('?', "").substringBefore('#'))
        val frag = JSONObject()
            .put("packets", q["pk"] ?: "tlshello")
            .put("length", q["len"] ?: "100-200")
            .put("interval", q["int"] ?: "10-20")
        val inbound = JSONObject()
            .put("tag", "in")
            .put("listen", "127.0.0.1")
            .put("port", socksPort)
            .put("protocol", "socks")
            .put("settings", JSONObject().put("auth", "noauth").put("udp", false))
        val out = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "UseIPv4").put("fragment", frag))
        // DNS رمزنگاری‌شده (DoH): DNS معمولی در ایران جواب جعلی می‌دهد
        val dns = JSONObject()
            .put("servers", JSONArray().put("https+local://1.1.1.1/dns-query").put("https+local://8.8.8.8/dns-query"))
            .put("queryStrategy", "UseIPv4")
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "none"))
            .put("dns", dns)
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(out))
            .toString()
    }

    fun loadAll(context: Context): List<String> = (FRAGMENTS + loadServer(context) + load(context)).distinct()

    private fun save(context: Context, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LINKS, arr.toString()).apply()
    }

    /** تعداد لینک‌های تازه‌ای که واقعاً اضافه شد را برمی‌گرداند. */
    fun add(context: Context, links: List<String>): Int {
        val old = load(context)
        val seen = old.toHashSet()
        val fresh = links.filter { seen.add(it) }
        if (fresh.isEmpty()) return 0
        // تازه‌ها اول می‌آیند؛ اگر از سقف گذشت، قدیمی‌ترها حذف می‌شوند
        save(context, (fresh + old).take(MAX_LINKS))
        return fresh.size
    }

    fun remove(context: Context, raw: String) {
        save(context, load(context).filterNot { it == raw })
        saveServer(context, loadServer(context).filterNot { it == raw })
    }

    fun clear(context: Context) {
        save(context, emptyList())
        saveServer(context, emptyList())
    }

    // ------------------------------------------------------------------ پیدا کردن لینک از داخل متن

    /** همه‌ی لینک‌های V2Ray داخل یک متن. اگر متن یک «اشتراک base64» باشد، اول آن را باز می‌کند. */
    fun extract(text: String): List<String> {
        var found = findIn(text)
        if (found.isEmpty()) {
            val decoded = decodeBase64(text.filterNot { it.isWhitespace() })
            if (decoded != null) found = findIn(decoded)
        }
        return found
    }

    private fun findIn(text: String): List<String> =
        LINK_REGEX.findAll(text).map { it.value.trimEnd(',', ';', ')', '.') }.distinct().toList()

    /** لینک را می‌خواند و اگر پشتیبانی‌شده بود برای نمایش در لیست برمی‌گرداند؛ وگرنه null. */
    fun describe(raw: String): XrayLink? {
        if (isFragment(raw)) return fragDescribe(raw)
        val p = parse(raw) ?: return null
        if (!supported(p)) return null
        val nm = p.name.trim().ifBlank { "${p.host}:${p.port}" }
        return XrayLink(raw, if (nm.length > 40) nm.take(40) + "…" else nm, p.protocol, p.host, p.port)
    }

    // ------------------------------------------------------------------ خواندن لینک

    private fun parse(raw: String): Parsed? = try {
        val r = raw.trim()
        when (r.substringBefore("://").lowercase()) {
            "vless" -> parseUrlLike(r, "vless")
            "trojan" -> parseUrlLike(r, "trojan")
            "vmess" -> parseVmess(r)
            "ss" -> parseShadowsocks(r)
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (e: Exception) {
        s
    }

    private fun parseQuery(q: String): Map<String, String> {
        val m = HashMap<String, String>()
        q.split('&').forEach { kv ->
            if (kv.isEmpty()) return@forEach
            val i = kv.indexOf('=')
            if (i <= 0) return@forEach
            m[kv.substring(0, i)] = decode(kv.substring(i + 1))
        }
        return m
    }

    private fun splitHostPort(hp: String): Pair<String, Int>? {
        val s = hp.trim().trimEnd('/')
        val host: String
        val portStr: String
        if (s.startsWith("[")) {
            val end = s.indexOf(']')
            if (end < 0) return null
            host = s.substring(1, end)
            portStr = s.substring(end + 1).removePrefix(":")
        } else {
            val i = s.lastIndexOf(':')
            if (i < 0) return null
            host = s.substring(0, i)
            portStr = s.substring(i + 1)
        }
        val port = portStr.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return Pair(host, port)
    }

    private fun parseUrlLike(raw: String, proto: String): Parsed? {
        var rest = raw.substringAfter("://")
        val name = decode(rest.substringAfter('#', ""))
        rest = rest.substringBefore('#')
        val query = rest.substringAfter('?', "")
        rest = rest.substringBefore('?')
        val at = rest.lastIndexOf('@')
        if (at < 0) return null
        val user = decode(rest.substring(0, at))
        val (host, port) = splitHostPort(rest.substring(at + 1)) ?: return null
        if (user.isBlank()) return null
        return Parsed(proto, name, host, port, user, parseQuery(query))
    }

    private fun parseVmess(raw: String): Parsed? {
        val body = raw.substringAfter("://").substringBefore('#')
        val json = JSONObject(decodeBase64(body) ?: return null)
        val host = json.optString("add", "").trim()
        val port = json.optString("port", "0").trim().toIntOrNull() ?: return null
        val id = json.optString("id", "").trim()
        if (host.isBlank() || port !in 1..65535 || id.isBlank()) return null
        val net = json.optString("net", "tcp").ifBlank { "tcp" }
        val params = HashMap<String, String>()
        params["type"] = net
        params["security"] = if (json.optString("tls", "").equals("tls", true)) "tls" else "none"
        params["sni"] = json.optString("sni", "")
        params["host"] = json.optString("host", "")
        params["path"] = json.optString("path", "")
        params["alpn"] = json.optString("alpn", "")
        params["fp"] = json.optString("fp", "")
        params["aid"] = json.optString("aid", "0")
        params["scy"] = json.optString("scy", "auto").ifBlank { "auto" }
        params["headerType"] = json.optString("type", "none")
        if (net == "grpc") params["serviceName"] = json.optString("path", "")
        return Parsed("vmess", json.optString("ps", ""), host, port, id, params.filterValues { it.isNotEmpty() })
    }

    private fun parseShadowsocks(raw: String): Parsed? {
        var rest = raw.substringAfter("://")
        val name = decode(rest.substringAfter('#', ""))
        rest = rest.substringBefore('#')
        val query = rest.substringAfter('?', "")
        rest = rest.substringBefore('?')
        val params = parseQuery(query)
        if (params.containsKey("plugin")) return null   // افزونه‌های ss پشتیبانی نمی‌شوند
        val userInfo: String
        val hostPort: String
        val at = rest.lastIndexOf('@')
        if (at >= 0) {
            val u = rest.substring(0, at)
            userInfo = decodeBase64(u)?.takeIf { it.contains(':') } ?: decode(u)
            hostPort = rest.substring(at + 1)
        } else {
            val all = decodeBase64(rest) ?: return null
            val i = all.lastIndexOf('@')
            if (i < 0) return null
            userInfo = all.substring(0, i)
            hostPort = all.substring(i + 1)
        }
        val c = userInfo.indexOf(':')
        if (c <= 0) return null
        val method = userInfo.substring(0, c)
        val password = userInfo.substring(c + 1)
        val (host, port) = splitHostPort(hostPort) ?: return null
        val p = HashMap(params)
        p["method"] = method
        return Parsed("ss", name, host, port, password, p)
    }

    private fun decodeBase64(s: String): String? {
        val t = s.trim()
        if (t.length < 8) return null
        return try {
            val fixed = t.replace('-', '+').replace('_', '/')
            val padded = fixed + "=".repeat((4 - fixed.length % 4) % 4)
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            val out = String(bytes, Charsets.UTF_8)
            // اگر نتیجه‌ی رمزگشایی کاراکتر خراب داشت، یعنی ورودی اصلاً base64 نبوده
            if (out.any { it == '�' }) null else out
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ ساخت کانفیگ Xray

    private fun networkOf(p: Parsed): String? {
        val net = (p.params["type"] ?: "tcp").lowercase().ifBlank { "tcp" }
        return when (net) {
            "tcp", "raw" -> "tcp"
            "ws", "websocket" -> "ws"
            "grpc", "gun" -> "grpc"
            "httpupgrade" -> "httpupgrade"
            "xhttp", "splithttp" -> "xhttp"
            else -> null   // kcp ،quic و ... پشتیبانی نمی‌شوند
        }
    }

    private fun supported(p: Parsed): Boolean {
        if (networkOf(p) == null) return false
        if (p.protocol == "vless") {
            val enc = (p.params["encryption"] ?: "none").lowercase()
            if (enc != "none" && enc.isNotBlank()) return false
        }
        return true
    }

    private fun isIp(h: String): Boolean =
        Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(h) || h.contains(':')

    /** آدرس دامنه را از قبل به IP تبدیل می‌کنیم تا موتور Xray برای حل DNS مشکلی نداشته باشد. */
    private fun resolve(host: String): String {
        if (isIp(host)) return host
        return try {
            InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress ?: host
        } catch (e: Exception) {
            host
        }
    }

    /**
     * کانفیگ کامل JSON برای Xray: یک ورودی SOCKS محلی روی 127.0.0.1:[socksPort] و یک خروجی که همان کانفیگ است.
     * باید در ترد پس‌زمینه صدا زده شود (DNS دارد). null یعنی این لینک قابل‌استفاده نیست.
     */
    fun toConfig(raw: String, socksPort: Int): String? {
        if (isFragment(raw)) return fragConfig(raw, socksPort)
        val p = parse(raw) ?: return null
        if (!supported(p)) return null
        val net = networkOf(p) ?: return null
        val address = resolve(p.host)

        // نسخه‌های جدید Xray فیلدها را «تخت» می‌خوانند (address/port/id) و نسخه‌های قدیمی‌تر داخل vnext/servers؛
        // هر دو شکل را می‌نویسیم تا با هر نسخه‌ی libv2ray.aar کار کند (فیلد اضافه نادیده گرفته می‌شود).
        val out = JSONObject().put("tag", "proxy")
        val settings = JSONObject().put("address", address).put("port", p.port)
        when (p.protocol) {
            "vless" -> {
                settings.put("id", p.user).put("encryption", "none")
                val flow = p.params["flow"]?.takeIf { it.isNotBlank() }
                if (flow != null) settings.put("flow", flow)
                val user = JSONObject().put("id", p.user).put("encryption", "none")
                if (flow != null) user.put("flow", flow)
                settings.put("vnext", JSONArray().put(
                    JSONObject().put("address", address).put("port", p.port).put("users", JSONArray().put(user))
                ))
                out.put("protocol", "vless")
            }
            "vmess" -> {
                val sec = p.params["scy"] ?: "auto"
                settings.put("id", p.user).put("security", sec)
                val user = JSONObject().put("id", p.user).put("alterId", 0).put("security", sec)
                settings.put("vnext", JSONArray().put(
                    JSONObject().put("address", address).put("port", p.port).put("users", JSONArray().put(user))
                ))
                out.put("protocol", "vmess")
            }
            "trojan" -> {
                settings.put("password", p.user)
                settings.put("servers", JSONArray().put(
                    JSONObject().put("address", address).put("port", p.port).put("password", p.user)
                ))
                out.put("protocol", "trojan")
            }
            "ss" -> {
                val method = p.params["method"] ?: "aes-256-gcm"
                settings.put("method", method).put("password", p.user)
                settings.put("servers", JSONArray().put(
                    JSONObject().put("address", address).put("port", p.port).put("method", method).put("password", p.user)
                ))
                out.put("protocol", "shadowsocks")
            }
            else -> return null
        }
        out.put("settings", settings)
        out.put("streamSettings", streamSettings(p, net))

        val inbound = JSONObject()
            .put("tag", "socks-in")
            .put("listen", "127.0.0.1")
            .put("port", socksPort)
            .put("protocol", "socks")
            .put("settings", JSONObject().put("auth", "noauth").put("udp", false))

        val cfg = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put("8.8.8.8").put("1.1.1.1")))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray()
                .put(out)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom")))
        return cfg.toString()
    }

    private fun streamSettings(p: Parsed, net: String): JSONObject {
        val q = p.params
        val security = (q["security"] ?: if (p.protocol == "trojan") "tls" else "none").lowercase()
        val sni = (q["sni"] ?: q["peer"])?.takeIf { it.isNotBlank() } ?: q["host"]?.takeIf { it.isNotBlank() } ?: p.host
        val hostHeader = q["host"]?.takeIf { it.isNotBlank() } ?: p.host
        val path = q["path"]?.takeIf { it.isNotBlank() } ?: "/"
        val fp = q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome"

        val s = JSONObject().put("network", net)

        when (security) {
            "tls" -> {
                s.put("security", "tls")
                val tls = JSONObject().put("serverName", sni).put("fingerprint", fp)
                val alpn = q["alpn"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                if (alpn.isNotEmpty()) tls.put("alpn", JSONArray(alpn))
                s.put("tlsSettings", tls)
            }
            "reality" -> {
                s.put("security", "reality")
                s.put("realitySettings", JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", fp)
                    .put("publicKey", q["pbk"] ?: "")
                    .put("shortId", q["sid"] ?: "")
                    .put("spiderX", q["spx"] ?: ""))
            }
            else -> s.put("security", "none")
        }

        when (net) {
            "ws" -> s.put("wsSettings", JSONObject().put("path", path)
                .put("headers", JSONObject().put("Host", hostHeader)))
            "grpc" -> s.put("grpcSettings", JSONObject()
                .put("serviceName", q["serviceName"] ?: "")
                .put("multiMode", (q["mode"] ?: "").equals("multi", true)))
            "httpupgrade" -> s.put("httpupgradeSettings", JSONObject().put("path", path).put("host", hostHeader))
            "xhttp" -> s.put("xhttpSettings", JSONObject().put("path", path).put("host", hostHeader)
                .put("mode", q["mode"]?.takeIf { it.isNotBlank() } ?: "auto"))
            "tcp" -> if ((q["headerType"] ?: "none").equals("http", true)) {
                s.put("tcpSettings", JSONObject().put("header", JSONObject()
                    .put("type", "http")
                    .put("request", JSONObject()
                        .put("path", JSONArray().put(path))
                        .put("headers", JSONObject().put("Host", JSONArray().put(hostHeader))))))
            }
        }
        return s
    }
}
