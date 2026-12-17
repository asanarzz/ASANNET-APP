package com.kafinet.asannet

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kafinet.asannet.databinding.ActivityForgotPasswordBinding
import kotlinx.coroutines.launch

/**
 * بازیابی رمز عبور. پیش‌فرض: کد ۶ رقمی از طریق ایمیل.
 * اگر کاربر ایمیل ندارد یا به آن دسترسی ندارد، «درخواست از ادمین» را انتخاب می‌کند؛
 * درخواست در پنل مدیریت می‌نشیند و ادمین (با خبر ایمیلی) یک رمز موقت می‌دهد.
 */
class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding

    /** ایمیلی که کد برایش فرستاده شده (مرحله‌ی دوم). */
    private var emailForCode: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        showStep(Step.EMAIL)

        binding.btnSendCode.setOnClickListener { sendCode() }
        binding.txtResend.setOnClickListener { sendCode() }
        binding.btnReset.setOnClickListener { resetPassword() }

        binding.txtNoEmail.setOnClickListener { showStep(Step.ADMIN) }
        binding.txtUseEmail.setOnClickListener { showStep(if (emailForCode != null) Step.CODE else Step.EMAIL) }
        binding.btnRequestAdmin.setOnClickListener { requestAdmin() }
        binding.btnContact.setOnClickListener {
            startActivity(Intent(this, ContactActivity::class.java))
        }
    }

    private enum class Step { EMAIL, CODE, ADMIN }

    private fun showStep(step: Step) {
        hideError()
        binding.groupEmail.visibility = if (step == Step.EMAIL) View.VISIBLE else View.GONE
        binding.groupCode.visibility = if (step == Step.CODE) View.VISIBLE else View.GONE
        binding.groupAdmin.visibility = if (step == Step.ADMIN) View.VISIBLE else View.GONE
    }

    // ───────── مسیر ایمیل ─────────

    private fun sendCode() {
        val email = (if (binding.groupEmail.visibility == View.VISIBLE)
            binding.inEmail.text.toString() else emailForCode.orEmpty()).trim().lowercase()
        if (!PhoneValidator.isValidEmail(email)) {
            showError(getString(R.string.err_invalid_email))
            return
        }
        hideError()
        setLoading(true)
        lifecycleScope.launch {
            try {
                when (SupabaseClient.sendEmailCode(this@ForgotPasswordActivity, email, "reset")) {
                    MailResult.SENT -> {
                        // برای امنیت، اگر این ایمیل ثبت نشده باشد هم همین پیام نشان داده می‌شود
                        emailForCode = email
                        binding.txtCodeSentTo.text = getString(R.string.msg_reset_code_sent, email)
                        showStep(Step.CODE)
                    }
                    MailResult.INVALID_EMAIL, MailResult.INVALID_PHONE, MailResult.EMAIL_TAKEN ->
                        showError(getString(R.string.err_invalid_email))
                    MailResult.TOO_SOON -> showError(getString(R.string.err_mail_too_soon))
                    MailResult.RATE_LIMITED -> showError(getString(R.string.err_mail_rate))
                    MailResult.BUSY -> showError(getString(R.string.err_mail_busy))
                    MailResult.NOT_CONFIGURED -> showError(getString(R.string.err_mail_not_configured))
                    MailResult.FAILED -> showError(getString(R.string.err_mail_failed))
                }
            } catch (e: Exception) {
                showError(e.message ?: getString(R.string.err_network))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun resetPassword() {
        val email = emailForCode ?: return
        val code = PhoneValidator.digits(binding.inCode.text.toString())
        val pass = binding.inNewPassword.text.toString()
        val confirm = binding.inNewPasswordConfirm.text.toString()

        if (code.length != 6) {
            showError(getString(R.string.err_code_bad))
            return
        }
        if (pass.length < 6) {
            showError(getString(R.string.err_password_short))
            return
        }
        if (pass != confirm) {
            showError(getString(R.string.err_password_mismatch))
            return
        }

        hideError()
        setLoading(true)
        lifecycleScope.launch {
            try {
                val outcome = SupabaseClient.resetPasswordByEmail(this@ForgotPasswordActivity, email, code, pass)
                when (outcome.status) {
                    "ok" -> {
                        Toast.makeText(this@ForgotPasswordActivity, R.string.forgot_password_success, Toast.LENGTH_LONG).show()
                        finish()
                    }
                    "bad_code" -> showError(getString(R.string.err_code_bad))
                    "code_expired" -> showError(getString(R.string.err_code_expired))
                    "code_locked" -> showError(getString(R.string.err_code_locked))
                    "weak" -> showError(getString(R.string.err_password_short))
                    else -> showError(getString(R.string.err_network))
                }
            } catch (e: Exception) {
                showError(e.message ?: getString(R.string.err_network))
            } finally {
                setLoading(false)
            }
        }
    }

    // ───────── مسیر ادمین ─────────

    private fun requestAdmin() {
        val phone = PhoneValidator.normalize(binding.inPhone.text.toString())
        val name = binding.inName.text.toString().trim()
        val note = binding.inNote.text.toString().trim()
        if (!PhoneValidator.isValid(phone)) {
            showError(getString(R.string.err_invalid_phone))
            return
        }
        hideError()
        setLoading(true)
        lifecycleScope.launch {
            try {
                when (SupabaseClient.requestAdminRecovery(this@ForgotPasswordActivity, phone, name, note)) {
                    MailResult.SENT -> {
                        Toast.makeText(this@ForgotPasswordActivity, R.string.msg_admin_request_sent, Toast.LENGTH_LONG).show()
                        finish()
                    }
                    MailResult.INVALID_PHONE, MailResult.INVALID_EMAIL ->
                        showError(getString(R.string.err_invalid_phone))
                    MailResult.BUSY -> showError(getString(R.string.err_mail_busy))
                    else -> showError(getString(R.string.err_network))
                }
            } catch (e: Exception) {
                showError(e.message ?: getString(R.string.err_network))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnSendCode.isEnabled = !loading
        binding.btnReset.isEnabled = !loading
        binding.btnRequestAdmin.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.txtError.text = message
        binding.txtError.visibility = View.VISIBLE
    }

    private fun hideError() {
        binding.txtError.visibility = View.GONE
    }
}
