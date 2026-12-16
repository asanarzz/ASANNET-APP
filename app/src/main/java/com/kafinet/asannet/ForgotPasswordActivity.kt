package com.kafinet.asannet

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.kafinet.asannet.databinding.ActivityForgotPasswordBinding

/**
 * بازیابی رمز عبور — نسخه‌ی موقت (مرحله ۱).
 * تأیید هویت با تاریخ تولد و سریال شناسنامه حذف شده؛ بازیابی با کد ایمیلی در مرحله‌ی بعد
 * اضافه می‌شود. تا آن موقع کاربر به صفحه‌ی «تماس با ما» هدایت می‌شود تا ادمین کمک کند.
 */
class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnContact.setOnClickListener {
            startActivity(Intent(this, ContactActivity::class.java))
        }
    }
}
