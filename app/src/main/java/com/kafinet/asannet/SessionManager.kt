package com.kafinet.asannet

import android.content.Context

object SessionManager {
    private const val PREFS_NAME = "kafinet_session"
    private const val KEY_REGISTERED = "is_registered"
    private const val KEY_NATIONAL_CODE = "national_code"
    private const val KEY_FIRST_NAME = "first_name"
    private const val KEY_LAST_NAME = "last_name"
    private const val KEY_TOKEN = "session_token"

    fun isRegistered(context: Context): Boolean {
        // هویت کاربر از این نسخه به بعد «شماره‌ی موبایل» است. نشست‌های قدیمی که کد ملی ۱۰ رقمی
        // ذخیره کرده‌اند معتبر حساب نمی‌شوند و کاربر یک بار باید دوباره وارد شود.
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val identity = prefs.getString(KEY_NATIONAL_CODE, null).orEmpty()
        return prefs.getBoolean(KEY_REGISTERED, false) &&
            !getToken(context).isNullOrBlank() &&
            identity.matches(Regex("^09\\d{9}$"))
    }

    /** توکن نشست که سرور موقع ورود/ثبت‌نام می‌دهد. نسخه‌های قدیمی توکن ندارند و باید دوباره وارد شوند. */
    fun saveToken(context: Context, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOKEN, token).apply()
    }

    fun getToken(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TOKEN, null)
    }

    /** نام کلید برای سازگاری قدیمی «national_code» مانده؛ مقدارش از این نسخه به بعد شماره‌ی موبایل است. */
    fun setRegistered(context: Context, nationalCode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REGISTERED, true)
            .putString(KEY_NATIONAL_CODE, nationalCode)
            .apply()
    }

    /** هویت کاربر (شماره‌ی موبایل). اسم قدیمی getNationalCode برای بخش‌های دیگر برنامه نگه داشته شده. */
    fun getPhone(context: Context): String? = getNationalCode(context)

    fun getNationalCode(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_NATIONAL_CODE, null)
    }

    /** نام و نام‌خانوادگی کاربر را برای نمایش در منوی کشویی روی همین گوشی ذخیره می‌کند. */
    fun saveUserName(context: Context, firstName: String, lastName: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FIRST_NAME, firstName)
            .putString(KEY_LAST_NAME, lastName)
            .apply()
    }

    /** نام کامل ذخیره‌شده (نام + نام‌خانوادگی)، یا null اگر هنوز ذخیره نشده باشد. */
    fun getFullName(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val first = prefs.getString(KEY_FIRST_NAME, null)
        val last = prefs.getString(KEY_LAST_NAME, null)
        val full = listOfNotNull(first, last).joinToString(" ").trim()
        return full.ifBlank { null }
    }

    /** خروج از حساب — فقط اطلاعات محلی این گوشی پاک می‌شود؛ ثبت‌نام در Supabase باقی می‌ماند
     *  و کاربر می‌تواند بعداً دوباره با شماره‌ی موبایل و رمز عبورش وارد شود. */
    fun logout(context: Context) {
        // باطل کردن توکن روی سرور (بهترین تلاش، بدون انتظار)
        val token = getToken(context)
        if (!token.isNullOrBlank()) {
            val appContext = context.applicationContext
            Thread {
                try {
                    kotlinx.coroutines.runBlocking { SupabaseClient.logoutSession(appContext, token) }
                } catch (e: Exception) {
                }
            }.start()
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}
