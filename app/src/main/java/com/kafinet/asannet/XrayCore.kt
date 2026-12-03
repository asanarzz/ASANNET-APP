package com.kafinet.asannet

import android.content.Context
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * دسترسی به موتور Xray (فایل app/libs/libv2ray.aar) بدون وابستگی مستقیم در زمان کامپایل.
 *
 * چون همه‌چیز با reflection صدا زده می‌شود:
 *  - اگر فایل libv2ray.aar داخل پوشه‌ی app/libs نباشد، اپ کاملاً عادی بیلد می‌شود و [available] برابر false است
 *    (دکمه‌ی V2Ray در اپ نشان داده نمی‌شود).
 *  - برای حذف کامل موتور و کم کردن حجم اپ، فقط همان یک فایل را از app/libs پاک کن. هیچ خط کدی را لازم نیست عوض کنی.
 */
object XrayCore {

    private val lib: Class<*>? = try {
        Class.forName("libv2ray.Libv2ray")
    } catch (e: Throwable) {
        null
    }

    /** true یعنی موتور Xray داخل این نسخه‌ی اپ هست. */
    val available: Boolean get() = lib != null

    private var controller: Any? = null
    private var envReady = false

    fun version(): String? = try {
        lib?.getMethod("checkVersionX")?.invoke(null) as? String
    } catch (e: Throwable) {
        null
    }

    /** موتور را با این کانفیگ JSON روشن می‌کند. null یعنی موفق؛ در غیر این صورت متن خطا. */
    @Synchronized
    fun start(context: Context, configJson: String): String? {
        val l = lib ?: return "موتور V2Ray داخل این نسخه‌ی اپ نیست"
        return try {
            stopInternal()
            if (!envReady) {
                envReady = true
                try {
                    l.getMethod("initCoreEnv", String::class.java, String::class.java)
                        .invoke(null, context.applicationContext.filesDir.absolutePath, "")
                } catch (e: Throwable) {
                    // لازم نیست؛ فقط برای فایل‌های جانبی مثل geoip است که ما استفاده نمی‌کنیم
                }
            }
            val handlerCls = Class.forName("libv2ray.CoreCallbackHandler")
            val handler = Proxy.newProxyInstance(handlerCls.classLoader, arrayOf(handlerCls)) { _, m, _ ->
                when (m.returnType) {
                    java.lang.Long.TYPE -> 0L
                    java.lang.Integer.TYPE -> 0
                    java.lang.Boolean.TYPE -> false
                    else -> null
                }
            }
            val ctl = l.getMethod("newCoreController", handlerCls).invoke(null, handler)
                ?: return "ساخت موتور ناموفق بود"
            ctl.javaClass.getMethod("startLoop", String::class.java, Integer.TYPE).invoke(ctl, configJson, 0)
            controller = ctl
            null
        } catch (e: InvocationTargetException) {
            controller = null
            e.targetException?.message ?: e.targetException?.toString() ?: "خطای نامشخص موتور"
        } catch (e: Throwable) {
            controller = null
            e.message ?: e.toString()
        }
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        val c = controller ?: return
        controller = null
        try {
            c.javaClass.getMethod("stopLoop").invoke(c)
        } catch (e: Throwable) {
            // اهمیتی ندارد
        }
    }

    /**
     * یک موتور جدا و مستقل از اتصال اصلی (برای تست هم‌زمان چند کانفیگ). null یعنی روشن نشد.
     * حتماً بعدش [stopDetached] صدا زده شود.
     */
    fun startDetached(context: Context, configJson: String): Any? {
        val l = lib ?: return null
        return try {
            synchronized(this) {
                if (!envReady) {
                    envReady = true
                    try {
                        l.getMethod("initCoreEnv", String::class.java, String::class.java)
                            .invoke(null, context.applicationContext.filesDir.absolutePath, "")
                    } catch (e: Throwable) {
                    }
                }
            }
            val handlerCls = Class.forName("libv2ray.CoreCallbackHandler")
            val handler = Proxy.newProxyInstance(handlerCls.classLoader, arrayOf(handlerCls)) { _, m, _ ->
                when (m.returnType) {
                    java.lang.Long.TYPE -> 0L
                    java.lang.Integer.TYPE -> 0
                    java.lang.Boolean.TYPE -> false
                    else -> null
                }
            }
            val ctl = l.getMethod("newCoreController", handlerCls).invoke(null, handler) ?: return null
            ctl.javaClass.getMethod("startLoop", String::class.java, Integer.TYPE).invoke(ctl, configJson, 0)
            ctl
        } catch (e: Throwable) {
            null
        }
    }

    fun stopDetached(handle: Any?) {
        if (handle == null) return
        try {
            handle.javaClass.getMethod("stopLoop").invoke(handle)
        } catch (e: Throwable) {
        }
    }

    fun isRunning(): Boolean = synchronized(this) { controller != null }
}
