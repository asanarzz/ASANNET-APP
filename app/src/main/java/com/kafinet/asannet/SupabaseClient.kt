package com.kafinet.asannet

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** نتیجه‌ی ثبت‌نام: موفق، شماره‌ی تکراری (قبلاً ثبت‌نام کرده)، شماره‌ی نامعتبر، سقف حساب برای این گوشی، یا خطا. */
enum class RegisterResult {
    SUCCESS, DUPLICATE, INVALID_PHONE, INVALID_EMAIL, EMAIL_TAKEN,
    BAD_CODE, CODE_EXPIRED, CODE_LOCKED, DEVICE_LIMIT, FAILED
}

/** نتیجه‌ی درخواست ارسال ایمیل (کد تأیید یا درخواست ادمین). */
enum class MailResult {
    SENT, INVALID_EMAIL, INVALID_PHONE, EMAIL_TAKEN, TOO_SOON, RATE_LIMITED, BUSY, NOT_CONFIGURED, FAILED
}

object SupabaseClient {

    /**
     * برخلاف optString معمولی، وقتی مقدار تو دیتابیس واقعاً NULL باشه، رشته‌ی
     * تحت‌اللفظی "null" برنمی‌گردونه — بلکه null واقعی کاتلین رو برمی‌گردونه.
     */
    private fun JSONObject.optStringOrNull(key: String): String? {
        if (isNull(key)) return null
        val value = optString(key, "")
        return value.ifBlank { null }
    }

    /**
     * عکس پروفایل را در باکت «profile-photos» آپلود می‌کند و در صورت موفقیت آدرس عمومی آن را برمی‌گرداند.
     */
    suspend fun uploadProfilePhoto(
        context: Context,
        nationalCode: String,
        mimeType: String,
        bytes: ByteArray
    ): String? = withContext(Dispatchers.IO) {
        val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
        val anonKey = context.getString(R.string.supabase_anon_key)

        if (baseUrl.isBlank() || anonKey.isBlank()) {
            throw IllegalStateException(context.getString(R.string.error_backend_not_configured))
        }

        val extension = if (mimeType.contains("png")) "png" else "jpg"
        val path = "${java.util.UUID.randomUUID()}.$extension"

        val uploadUrl = URL("$baseUrl/storage/v1/object/profile-photos/$path")
        val uploadConn = uploadUrl.openConnection() as HttpURLConnection
        uploadConn.requestMethod = "POST"
        uploadConn.doOutput = true
        uploadConn.connectTimeout = 15000
        uploadConn.readTimeout = 15000
        uploadConn.setRequestProperty("apikey", anonKey)
        uploadConn.setRequestProperty("Authorization", "Bearer $anonKey")
        uploadConn.setRequestProperty("Content-Type", mimeType.ifBlank { "image/jpeg" })
        uploadConn.outputStream.use { it.write(bytes) }
        val uploadCode = uploadConn.responseCode
        uploadConn.disconnect()
        if (uploadCode !in 200..299) return@withContext null

        "$baseUrl/storage/v1/object/public/profile-photos/$path"
    }

    /**
     * یک بازدید (باز شدن اپ یا ورود به یک دسته) را در جدول visit_logs ثبت می‌کند.
     * category=null یعنی باز شدن کلی برنامه (نه یک بخش خاص). خطاها بی‌صدا نادیده گرفته می‌شوند
     * چون این فقط برای آمار است و نباید تجربه‌ی کاربر را مختل کند.
     */
    suspend fun logVisit(context: Context, category: String?) = withContext(Dispatchers.IO) {
        try {
            val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
            val anonKey = context.getString(R.string.supabase_anon_key)
            val nationalCode = SessionManager.getNationalCode(context)
            if (baseUrl.isBlank() || anonKey.isBlank() || nationalCode.isNullOrBlank()) return@withContext

            val url = URL("$baseUrl/rest/v1/visit_logs")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.setRequestProperty("apikey", anonKey)
            connection.setRequestProperty("Authorization", "Bearer $anonKey")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Prefer", "return=minimal")

            val body = JSONObject().apply {
                put("national_code", nationalCode)
                put("category", category ?: JSONObject.NULL)
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            connection.responseCode
            connection.disconnect()
        } catch (e: Exception) {
            // ثبت آمار نباید هیچ‌وقت باعث خرابی تجربه‌ی کاربر بشه
        }
    }

    /** نتیجه‌ی ورود: status یکی از ok / bad / locked / error است. */
    data class LoginOutcome(
        val status: String,
        val minutes: Int = 0,
        val attemptsLeft: Int = -1,
        /** true یعنی با رمز موقتِ ادمین وارد شده و باید همین الان رمز جدید بگذارد. */
        val mustChange: Boolean = false
    ) {
        val ok: Boolean get() = status == "ok"
    }

    /** نتیجه‌ی بازیابی رمز با کد ایمیلی: ok / bad_code / code_expired / code_locked / weak / invalid / error. */
    data class ResetOutcome(val status: String) {
        val ok: Boolean get() = status == "ok"
    }

    private fun token(context: Context): String = SessionManager.getToken(context).orEmpty()

    /**
     * یک Edge Function را صدا می‌زند و متن پاسخ را (حتی اگر خطا باشد) برمی‌گرداند.
     * null فقط وقتی که اصلاً به سرور نرسیده (اینترنت قطع است).
     */
    private suspend fun callFunction(context: Context, name: String, params: JSONObject): String? =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
                val anonKey = context.getString(R.string.supabase_anon_key)
                if (baseUrl.isBlank() || anonKey.isBlank()) return@withContext null
                val connection = URL("$baseUrl/functions/v1/$name").openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 10000
                connection.readTimeout = 30000 // ارسال ایمیل چند ثانیه طول می‌کشد
                connection.setRequestProperty("apikey", anonKey)
                connection.setRequestProperty("Authorization", "Bearer $anonKey")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(params.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                text.trim()
            } catch (e: Exception) {
                null
            }
        }

    private fun parseMailResult(text: String?): MailResult {
        if (text == null) return MailResult.FAILED
        return try {
            val obj = JSONObject(text)
            if (obj.optBoolean("ok")) MailResult.SENT
            else when (obj.optString("error")) {
                "invalid_email" -> MailResult.INVALID_EMAIL
                "invalid_phone" -> MailResult.INVALID_PHONE
                "email_taken" -> MailResult.EMAIL_TAKEN
                "too_soon" -> MailResult.TOO_SOON
                "rate_limited" -> MailResult.RATE_LIMITED
                "busy" -> MailResult.BUSY
                "mail_not_configured" -> MailResult.NOT_CONFIGURED
                else -> MailResult.FAILED
            }
        } catch (e: Exception) {
            MailResult.FAILED
        }
    }

    /** یک کد ۶ رقمی به ایمیل می‌فرستد. purpose: "register" (ثبت‌نام) یا "reset" (بازیابی رمز). */
    suspend fun sendEmailCode(context: Context, email: String, purpose: String): MailResult =
        parseMailResult(
            callFunction(
                context, "auth-mail",
                JSONObject().put("action", "code").put("email", email).put("purpose", purpose)
            )
        )

    /** درخواست بازیابی رمز از ادمین (برای کسی که ایمیل ندارد یا به آن دسترسی ندارد). */
    suspend fun requestAdminRecovery(context: Context, phone: String, name: String, note: String): MailResult =
        parseMailResult(
            callFunction(
                context, "auth-mail",
                JSONObject().put("action", "admin_request").put("phone", phone)
                    .put("name", name).put("note", note)
            )
        )

    /** رمز را با کد ایمیلی عوض می‌کند. */
    suspend fun resetPasswordByEmail(context: Context, email: String, code: String, newPassword: String): ResetOutcome {
        val params = JSONObject().apply {
            put("p_email", email)
            put("p_code", code)
            put("p_new_password", newPassword)
        }
        val text = rpc(context, "reset_password_by_email", params) ?: return ResetOutcome("error")
        return try {
            ResetOutcome(JSONObject(text).optString("status", "error"))
        } catch (e: Exception) {
            ResetOutcome("error")
        }
    }

    /** آیا کاربر واردشده ایمیل ثبت‌شده دارد؟ true / false؛ null = نامشخص (اینترنت یا نشست مشکل دارد). */
    suspend fun hasEmail(context: Context): Boolean? {
        val text = rpc(context, "email_status", JSONObject().put("p_token", token(context))) ?: return null
        return try {
            val obj = JSONObject(text)
            if (obj.optString("status") == "ok") obj.optBoolean("has_email") else null
        } catch (e: Exception) {
            null
        }
    }

    /** ایمیل را با کد تأیید به حساب فعلی اضافه می‌کند. نتیجه: ok / bad_code / code_expired / code_locked / email_taken / invalid_email / already / no_session / error. */
    suspend fun addEmail(context: Context, email: String, code: String): String {
        val params = JSONObject().put("p_token", token(context)).put("p_email", email).put("p_code", code)
        val text = rpc(context, "add_email", params) ?: return "error"
        return try {
            JSONObject(text).optString("status", "error")
        } catch (e: Exception) {
            "error"
        }
    }

    /** تغییر رمز با نشستِ فعلی (بعد از ورود با رمز موقتِ ادمین). نتیجه: ok / weak / no_session / error. */
    suspend fun changePassword(context: Context, newPassword: String): String {
        val params = JSONObject().put("p_token", token(context)).put("p_new_password", newPassword)
        val text = rpc(context, "change_password", params) ?: return "error"
        return try {
            JSONObject(text).optString("status", "error")
        } catch (e: Exception) {
            "error"
        }
    }

    /**
     * بررسی می‌کند آیا این شماره‌ی موبایل قبلاً ثبت‌نام کرده یا نه (تابع امن is_registered، بدون
     * دسترسی مستقیم به جدول users). true = ثبت‌شده، false = ثبت‌نشده، null = نامشخص (خطای شبکه).
     */
    suspend fun isPhoneRegistered(context: Context, phone: String): Boolean? {
        val text = rpc(context, "is_registered", JSONObject().put("p_phone", phone)) ?: return null
        return text.trim().lowercase() == "true"
    }

    /**
     * کاربر جدید را ثبت می‌کند. رمز عبور به‌صورت متن به سرور (از مسیر HTTPS) می‌رود و همان‌جا
     * با bcrypt هش می‌شود. بعد از موفقیت، توکن نشست ذخیره می‌شود.
     */
    suspend fun registerUser(
        context: Context,
        firstName: String,
        lastName: String,
        phone: String,
        email: String,
        emailCode: String,
        password: String,
        profilePhotoUrl: String
    ): RegisterResult {
        val params = JSONObject().apply {
            put("p_first_name", firstName)
            put("p_last_name", lastName)
            put("p_phone", phone)
            put("p_email", email)
            put("p_code", emailCode)
            put("p_password", password)
            put("p_photo_url", profilePhotoUrl)
            // برای محدودیت «حداکثر ۳ حساب روی هر گوشی»
            put("p_device_id", LockManager.deviceId(context))
        }
        val text = rpc(context, "register_user", params) ?: return RegisterResult.FAILED
        return try {
            val obj = JSONObject(text)
            when (obj.optString("status")) {
                "ok" -> {
                    SessionManager.saveToken(context, obj.optString("token"))
                    RegisterResult.SUCCESS
                }
                "duplicate" -> RegisterResult.DUPLICATE
                "invalid_phone" -> RegisterResult.INVALID_PHONE
                "invalid_email" -> RegisterResult.INVALID_EMAIL
                "email_taken" -> RegisterResult.EMAIL_TAKEN
                "bad_code" -> RegisterResult.BAD_CODE
                "code_expired" -> RegisterResult.CODE_EXPIRED
                "code_locked" -> RegisterResult.CODE_LOCKED
                "device_limit" -> RegisterResult.DEVICE_LIMIT
                else -> RegisterResult.FAILED
            }
        } catch (e: Exception) {
            RegisterResult.FAILED
        }
    }

    /**
     * یک فایل مدرک را در باکت «documents» آپلود می‌کند و سطر مربوطه را (از طریق تابع امن
     * doc_submit، با توکن کاربر) ثبت می‌کند. در صورت موفقیت کامل true برمی‌گرداند.
     * batchId مشترک برای گروه‌بندی مدارک یک ارسال در پنل مدیریت استفاده می‌شود.
     */
    suspend fun uploadDocument(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        note: String,
        applicantFirstName: String,
        applicantLastName: String,
        applicantNationalCode: String,
        applicantPhoneNumber: String,
        applicantBirthDate: String,
        batchId: String
    ): Boolean = withContext(Dispatchers.IO) {
        val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
        val anonKey = context.getString(R.string.supabase_anon_key)

        if (baseUrl.isBlank() || anonKey.isBlank()) {
            throw IllegalStateException(context.getString(R.string.error_backend_not_configured))
        }

        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]+"), "-").takeLast(80)
        // مسیر با شناسه‌ی تصادفی ساخته می‌شود تا قابل حدس زدن نباشد
        val path = "docs/${java.util.UUID.randomUUID()}-$safeName"

        val uploadUrl = URL("$baseUrl/storage/v1/object/documents/$path")
        val uploadConn = uploadUrl.openConnection() as HttpURLConnection
        uploadConn.requestMethod = "POST"
        uploadConn.doOutput = true
        uploadConn.connectTimeout = 15000
        uploadConn.readTimeout = 15000
        uploadConn.setRequestProperty("apikey", anonKey)
        uploadConn.setRequestProperty("Authorization", "Bearer $anonKey")
        uploadConn.setRequestProperty("Content-Type", mimeType)
        uploadConn.outputStream.use { it.write(bytes) }
        val uploadCode = uploadConn.responseCode
        uploadConn.disconnect()
        if (uploadCode !in 200..299) return@withContext false

        val publicUrl = "$baseUrl/storage/v1/object/public/documents/$path"
        val params = JSONObject().apply {
            put("p_token", token(context))
            put("p_file_url", publicUrl)
            put("p_file_name", fileName)
            put("p_description", note)
            put("p_first", applicantFirstName)
            put("p_last", applicantLastName)
            put("p_applicant_nc", applicantNationalCode)
            put("p_phone", applicantPhoneNumber)
            put("p_birth", applicantBirthDate)
            put("p_batch_id", batchId)
        }
        rpc(context, "doc_submit", params)?.trim()?.lowercase() == "true"
    }

    /**
     * ورود با شماره‌ی موبایل و رمز عبور. بررسی رمز و قفل بعد از ۵ تلاش اشتباه روی سرور است.
     * در صورت موفقیت توکن نشست و نام کاربر ذخیره می‌شود.
     */
    suspend fun loginUser(context: Context, phone: String, password: String): LoginOutcome {
        val params = JSONObject().apply {
            put("p_phone", phone)
            put("p_password", password)
        }
        val text = rpc(context, "login_user", params) ?: return LoginOutcome("error")
        return try {
            val obj = JSONObject(text)
            when (val status = obj.optString("status", "error")) {
                "ok" -> {
                    SessionManager.saveToken(context, obj.optString("token"))
                    SessionManager.saveUserName(context, obj.optString("first_name"), obj.optString("last_name"))
                    LoginOutcome("ok", mustChange = obj.optBoolean("must_change", false))
                }
                else -> LoginOutcome(status, obj.optInt("minutes", 0), obj.optInt("left", -1))
            }
        } catch (e: Exception) {
            LoginOutcome("error")
        }
    }

    /** نام و نام‌خانوادگی کاربر (با توکن نشست) برای نمایش در برنامه. */
    suspend fun fetchUserName(context: Context, nationalCode: String): Pair<String, String>? {
        val text = rpc(context, "my_profile", JSONObject().put("p_token", token(context))) ?: return null
        return try {
            val obj = JSONObject(text)
            val first = obj.optString("first_name", "")
            val last = obj.optString("last_name", "")
            if (first.isBlank() && last.isBlank()) null else Pair(first, last)
        } catch (e: Exception) {
            null
        }
    }

    /** خروج از حساب روی سرور (توکن نشست باطل می‌شود). خطاها بی‌صدا نادیده گرفته می‌شوند. */
    suspend fun logoutSession(context: Context, token: String) {
        if (token.isBlank()) return
        rpc(context, "logout_session", JSONObject().put("p_token", token))
    }

    /**
     * یک پیام جدید (از طرف کاربر) اضافه می‌کند. اگه پیوست هم باشه، اول اون رو آپلود می‌کنه.
     * پارامترهای nationalCode و userName دیگه استفاده نمی‌شن؛ سرور هویت رو از توکن می‌گیره.
     */
    suspend fun sendSupportMessage(
        context: Context,
        nationalCode: String,
        userName: String,
        message: String,
        attachmentBytes: ByteArray? = null,
        attachmentFileName: String? = null,
        attachmentMimeType: String? = null,
        attachmentType: String? = null
    ): Boolean {
        var attachmentUrl: String? = null
        if (attachmentBytes != null && !attachmentFileName.isNullOrBlank()) {
            val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
            val anonKey = context.getString(R.string.supabase_anon_key)
            if (baseUrl.isBlank() || anonKey.isBlank()) return false
            val uploaded = withContext(Dispatchers.IO) {
                try {
                    val safeName = attachmentFileName.replace(Regex("[^a-zA-Z0-9._\\-]+"), "-").takeLast(80)
                    val path = "chat/${java.util.UUID.randomUUID()}-$safeName"
                    val uploadUrl = URL("$baseUrl/storage/v1/object/support-attachments/$path")
                    val uploadConn = uploadUrl.openConnection() as HttpURLConnection
                    uploadConn.requestMethod = "POST"
                    uploadConn.doOutput = true
                    uploadConn.connectTimeout = 20000
                    uploadConn.readTimeout = 20000
                    uploadConn.setRequestProperty("apikey", anonKey)
                    uploadConn.setRequestProperty("Authorization", "Bearer $anonKey")
                    uploadConn.setRequestProperty("Content-Type", attachmentMimeType ?: "application/octet-stream")
                    uploadConn.outputStream.use { it.write(attachmentBytes) }
                    val uploadCode = uploadConn.responseCode
                    uploadConn.disconnect()
                    if (uploadCode in 200..299) "$baseUrl/storage/v1/object/public/support-attachments/$path" else null
                } catch (e: Exception) {
                    null
                }
            } ?: return false
            attachmentUrl = uploaded
        }

        val params = JSONObject().apply {
            put("p_token", token(context))
            put("p_message", message)
            put("p_attachment_url", attachmentUrl ?: JSONObject.NULL)
            put("p_attachment_type", if (attachmentUrl != null) (attachmentType ?: "file") else JSONObject.NULL)
            put("p_attachment_name", if (attachmentUrl != null) (attachmentFileName ?: JSONObject.NULL) else JSONObject.NULL)
        }
        return rpc(context, "support_send", params)?.trim()?.lowercase() == "true"
    }

    /** تمام پیام‌های این کاربر (خودش و جواب‌های پشتیبانی) را به ترتیب زمان برمی‌گرداند. */
    suspend fun fetchSupportMessages(context: Context, nationalCode: String): List<SupportMessage> {
        val text = rpc(context, "support_fetch", JSONObject().put("p_token", token(context)))
            ?: return emptyList()
        return try {
            val array = org.json.JSONArray(text)
            val result = mutableListOf<SupportMessage>()
            for (i in 0 until array.length()) {
                val row = array.getJSONObject(i)
                result.add(
                    SupportMessage(
                        id = row.optLong("id", -1L),
                        sender = row.optString("sender", "user"),
                        operatorName = row.optStringOrNull("operator_name"),
                        message = row.optStringOrNull("message"),
                        attachmentUrl = row.optStringOrNull("attachment_url"),
                        attachmentType = row.optStringOrNull("attachment_type"),
                        attachmentName = row.optStringOrNull("attachment_name"),
                        createdAt = row.optString("created_at", "")
                    )
                )
            }
            result
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** متن یه پیام (فقط پیام‌های خودِ کاربر) رو ویرایش می‌کنه. */
    suspend fun editSupportMessage(context: Context, messageId: Long, newText: String): Boolean {
        val params = JSONObject().apply {
            put("p_token", token(context))
            put("p_id", messageId)
            put("p_text", newText)
        }
        return rpc(context, "support_edit", params)?.trim()?.lowercase() == "true"
    }

    /** یه پیام (فقط پیام‌های خودِ کاربر) رو حذف می‌کنه. */
    suspend fun deleteSupportMessage(context: Context, messageId: Long): Boolean {
        val params = JSONObject().apply {
            put("p_token", token(context))
            put("p_id", messageId)
        }
        return rpc(context, "support_delete", params)?.trim()?.lowercase() == "true"
    }

    // ------------------------------------------------------------------ معرفی دوستان (کد معرف)
        /** کد معرف را برای ارسال یکدست می‌کند: حروف بزرگ، بدون فاصله و خط تیره، و ارقام فارسی به انگلیسی. */
    fun normalizeReferralCode(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw) {
            val c = when (ch) {
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                else -> ch
            }
            if (c.isWhitespace() || c == '-' || c == '_') continue
            sb.append(c)
        }
        return sb.toString().uppercase(java.util.Locale.ROOT)
    }

    /** یک تابع Supabase (RPC) را صدا می‌زند و متن پاسخ را برمی‌گرداند؛ اگر خطا بود null. */
    private suspend fun rpc(context: Context, name: String, params: JSONObject): String? =
        withContext(Dispatchers.IO) {
            try {
                val baseUrl = context.getString(R.string.supabase_url).trimEnd('/')
                val anonKey = context.getString(R.string.supabase_anon_key)
                if (baseUrl.isBlank() || anonKey.isBlank()) return@withContext null
                val connection = URL("$baseUrl/rest/v1/rpc/$name").openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.setRequestProperty("apikey", anonKey)
                connection.setRequestProperty("Authorization", "Bearer $anonKey")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(params.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) null else text.trim()
            } catch (e: Exception) {
                null
            }
        }

    /** آیا این کد معرف وجود دارد؟ (null یعنی اینترنت یا سرور مشکل داشت) */
    suspend fun checkReferralCode(context: Context, code: String): Boolean? {
        val text = rpc(context, "check_referral_code", JSONObject().put("p_code", code)) ?: return null
        return text.trim().lowercase() == "true"
    }

    /** بعد از ثبت‌نام موفق، معرف را ثبت می‌کند. نتیجه: ok / invalid / self / already / ... */
    suspend fun applyReferral(context: Context, nationalCode: String, code: String): String? {
        val text = rpc(
            context, "apply_referral_v2",
            JSONObject().put("p_token", token(context)).put("p_code", code)
        ) ?: return null
        return text.trim().removeSurrounding("\"")
    }

    /** کد اختصاصی کاربر و تعداد دوستانی که با کد او ثبت‌نام کرده‌اند. */
    suspend fun getReferralInfo(context: Context, nationalCode: String): Pair<String, Int>? {
        val text = rpc(context, "get_referral_info_v2", JSONObject().put("p_token", token(context))) ?: return null
        return try {
            val obj = JSONObject(text)
            Pair(obj.getString("code"), obj.optInt("count", 0))
        } catch (e: Exception) {
            null
        }
    }
}
