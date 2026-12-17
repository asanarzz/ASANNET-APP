package com.kafinet.asannet

/**
 * یکدست‌سازی و اعتبارسنجی شماره‌ی موبایل ایران. شماره‌ی موبایل «هویت» کاربر در برنامه است
 * (ورود، توکن‌های قفل، پشتیبانی و ...). قوانین دقیقاً با تابع _valid_phone در سرور یکی است؛
 * سرور هم دوباره چک می‌کند، پس دور زدن این بررسی فایده‌ای ندارد.
 */
object PhoneValidator {

    private val persianDigits = "۰۱۲۳۴۵۶۷۸۹"
    private val arabicDigits = "٠١٢٣٤٥٦٧٨٩"

    /** ارقام فارسی/عربی را انگلیسی می‌کند و +98 / 0098 / 98 / بدون صفر اول را به فرم 09xxxxxxxxx می‌برد. */
    fun normalize(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw) {
            val p = persianDigits.indexOf(ch)
            val a = arabicDigits.indexOf(ch)
            when {
                p >= 0 -> sb.append(('0' + p))
                a >= 0 -> sb.append(('0' + a))
                ch.isDigit() && ch in '0'..'9' -> sb.append(ch)
                ch == '+' -> sb.append(ch)
            }
        }
        var d = sb.toString()
        d = when {
            d.startsWith("+98") -> "0" + d.substring(3)
            d.startsWith("0098") -> "0" + d.substring(4)
            Regex("^98\\d{10}$").matches(d) -> "0" + d.substring(2)
            Regex("^9\\d{9}$").matches(d) -> "0$d"
            else -> d
        }
        return d
    }

    /** فقط ارقام را نگه می‌دارد (فارسی/عربی هم انگلیسی می‌شوند). برای کد تأیید ایمیلی. */
    fun digits(raw: String): String = normalize(raw).filter { it in '0'..'9' }

    /** ایمیل: ساختار ساده و محافظه‌کار (سرور دوباره چک می‌کند). */
    fun isValidEmail(email: String): Boolean =
        email.length <= 120 && Regex("^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,24}$").matches(email)

    /** ۱۱ رقم، پیش‌شماره‌ی واقعی اپراتورها، و ردِ شماره‌های واضحاً الکی. */
    fun isValid(phone: String): Boolean {
        // 09 + (۰ تا ۴ یا ۹) + ۸ رقم
        if (!Regex("^09[0-49]\\d{8}$").matches(phone)) return false
        // ۶ رقم یکسان پشت‌سرهم (مثل 09120000000)
        if (Regex("(\\d)\\1{5}").containsMatchIn(phone)) return false
        val tail = phone.substring(4, 11)
        // فقط ۱ یا ۲ رقم متفاوت در ۷ رقم آخر
        if (tail.toSet().size <= 2) return false
        // دنباله‌های صعودی/نزولی
        if (tail in setOf("0123456", "1234567", "2345678", "3456789", "9876543", "8765432", "7654321", "6543210")) return false
        return true
    }
}
