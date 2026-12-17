package com.kafinet.asannet

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * از کاربری که وارد شده ولی ایمیل ثبت‌شده ندارد (کاربران قدیمی) می‌خواهد ایمیلش را اضافه و با کد تأیید کند،
 * تا بعداً بتواند خودش رمزش را با ایمیل بازیابی کند. اگر «بعداً» بزند، ۳ روز دوباره نمی‌پرسد.
 */
object EmailPrompt {
    private const val PREFS = "kafinet_email_prompt"
    private const val KEY_SNOOZE = "snooze_until"
    private const val SNOOZE_MS = 3L * 24 * 60 * 60 * 1000
    private var busy = false

    fun maybeAsk(activity: AppCompatActivity) {
        if (busy) return
        if (!SessionManager.isRegistered(activity)) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() < prefs.getLong(KEY_SNOOZE, 0L)) return
        busy = true
        activity.lifecycleScope.launch {
            val has = SupabaseClient.hasEmail(activity)
            if (has != false || activity.isFinishing || activity.isDestroyed) {
                busy = false
                return@launch
            }
            show(activity)
        }
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun show(activity: AppCompatActivity) {
        val ctx = activity
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(ctx, 22), dp(ctx, 8), dp(ctx, 22), 0)
        }
        val info = TextView(ctx).apply {
            text = "برای اینکه بتوانی رمزت را خودت با ایمیل بازیابی کنی، ایمیلت را اضافه کن. یک کد ۶ رقمی به آن می‌فرستیم."
            textSize = 14f
            gravity = Gravity.START
        }
        val inEmail = EditText(ctx).apply {
            hint = "ایمیل (مثلاً name@gmail.com)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setSingleLine()
        }
        val inCode = EditText(ctx).apply {
            hint = "کد ۶ رقمی ایمیل"
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            filters = arrayOf(android.text.InputFilter.LengthFilter(10))
            setSingleLine()
            visibility = View.GONE
        }
        val err = TextView(ctx).apply {
            setTextColor(0xFFDC2626.toInt())
            textSize = 13f
            visibility = View.GONE
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(ctx, 10)
        box.addView(info)
        box.addView(inEmail, lp)
        box.addView(inCode, lp)
        box.addView(err, lp)

        val dialog = AlertDialog.Builder(ctx)
            .setTitle("افزودن ایمیل")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("ارسال کد", null)
            .setNeutralButton("تغییر ایمیل", null)
            .setNegativeButton("بعداً", null)
            .create()

        var stage = 0 // 0 = گرفتن ایمیل، 1 = گرفتن کد
        fun showError(msg: String?) {
            err.text = msg.orEmpty()
            err.visibility = if (msg.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        fun setStage(n: Int) {
            stage = n
            val pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val neu = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            inEmail.isEnabled = n == 0
            inCode.visibility = if (n == 1) View.VISIBLE else View.GONE
            neu.visibility = if (n == 1) View.VISIBLE else View.GONE
            pos.text = if (n == 1) "تأیید" else "ارسال کد"
        }

        dialog.setOnDismissListener { busy = false }
        dialog.show()
        setStage(0)

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_SNOOZE, System.currentTimeMillis() + SNOOZE_MS).apply()
            dialog.dismiss()
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            inCode.setText("")
            showError(null)
            setStage(0)
        }
        val pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        pos.setOnClickListener {
            showError(null)
            val email = inEmail.text.toString().trim()
            if (stage == 0) {
                if (!PhoneValidator.isValidEmail(email)) {
                    showError("ایمیل را درست وارد کن.")
                    return@setOnClickListener
                }
                pos.isEnabled = false
                ctx.lifecycleScope.launch {
                    val r = SupabaseClient.sendEmailCode(ctx, email, "register")
                    pos.isEnabled = true
                    when (r) {
                        MailResult.SENT -> {
                            setStage(1)
                            showError("کد به ایمیلت ارسال شد (پوشهٔ اسپم را هم نگاه کن).")
                        }
                        MailResult.INVALID_EMAIL -> showError("ایمیل را درست وارد کن.")
                        MailResult.EMAIL_TAKEN -> showError("این ایمیل برای حساب دیگری ثبت شده است.")
                        MailResult.TOO_SOON -> showError("چند ثانیه صبر کن و دوباره امتحان کن.")
                        MailResult.RATE_LIMITED -> showError("تعداد درخواست‌ها زیاد بود؛ کمی بعد دوباره امتحان کن.")
                        MailResult.BUSY -> showError("سرویس ارسال ایمیل الان شلوغ است؛ بعداً امتحان کن.")
                        else -> showError("ارسال ایمیل انجام نشد. اینترنت را بررسی کن و دوباره امتحان کن.")
                    }
                }
            } else {
                val code = PhoneValidator.digits(inCode.text.toString())
                if (code.length != 6) {
                    showError("کد ۶ رقمی را کامل وارد کن.")
                    return@setOnClickListener
                }
                pos.isEnabled = false
                ctx.lifecycleScope.launch {
                    val r = SupabaseClient.addEmail(ctx, email, code)
                    pos.isEnabled = true
                    when (r) {
                        "ok", "already" -> {
                            Toast.makeText(ctx, "ایمیل با موفقیت ثبت شد ✅", Toast.LENGTH_LONG).show()
                            dialog.dismiss()
                        }
                        "bad_code" -> showError("کد اشتباه است.")
                        "code_expired", "code_locked" -> {
                            inCode.setText("")
                            setStage(0)
                            showError("کد منقضی یا قفل شد؛ دوباره «ارسال کد» را بزن.")
                        }
                        "email_taken" -> {
                            inCode.setText("")
                            setStage(0)
                            showError("این ایمیل برای حساب دیگری ثبت شده است.")
                        }
                        "no_session" -> {
                            dialog.dismiss()
                            Toast.makeText(ctx, "نشست تمام شده؛ دوباره وارد شو.", Toast.LENGTH_LONG).show()
                        }
                        else -> showError("ثبت انجام نشد. اینترنت را بررسی کن و دوباره امتحان کن.")
                    }
                }
            }
        }
    }
}
