package com.kafinet.asannet

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.kafinet.asannet.databinding.ActivityRegistrationBinding
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class RegistrationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegistrationBinding
    private var isLoginMode = false
    private var selectedPhotoUri: Uri? = null

    /** ایمیلی که کد تأیید برایش فرستاده شده (null = هنوز کدی نفرستاده‌ایم). */
    private var codeSentTo: String? = null

    /** آدرس عکس پروفایلِ آپلودشده؛ تا اگر کد غلط بود، عکس دوباره آپلود نشود. */
    private var uploadedPhotoUrl: String? = null
    private var uploadedPhotoFor: Uri? = null

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
            Glide.with(this).load(uri).into(binding.imgProfilePreview)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // اگر این گوشی قبلاً ثبت‌نام کرده، مستقیم برو به صفحه‌ی اصلی
        if (SessionManager.isRegistered(this)) {
            goToMain()
            return
        }

        binding = ActivityRegistrationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnRegister.setOnClickListener {
            if (isLoginMode) attemptLogin() else attemptRegister()
        }
        binding.txtToggleMode.setOnClickListener { toggleMode() }
        binding.txtForgotPassword.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }
        binding.btnChoosePhoto.setOnClickListener { pickPhotoLauncher.launch("image/*") }
        binding.txtResend.setOnClickListener { sendCode(resend = true) }

        // اگر ایمیل بعد از ارسال کد عوض شد، مرحله‌ی کد باید دوباره از اول شروع شود
        binding.inEmail.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val now = s?.toString()?.trim()?.lowercase().orEmpty()
                if (codeSentTo != null && now != codeSentTo) resetCodeStage()
            }
        })
    }

    private fun toggleMode() {
        isLoginMode = !isLoginMode
        hideError()
        resetCodeStage()
        if (isLoginMode) {
            binding.extraFieldsGroup.visibility = View.GONE
            binding.extraFieldsEmail.visibility = View.GONE
            binding.extraFieldsGroup3.visibility = View.GONE
            binding.txtForgotPassword.visibility = View.VISIBLE
            binding.btnRegister.text = getString(R.string.btn_login)
            binding.txtToggleMode.text = getString(R.string.toggle_to_register)
        } else {
            binding.extraFieldsGroup.visibility = View.VISIBLE
            binding.extraFieldsEmail.visibility = View.VISIBLE
            binding.extraFieldsGroup3.visibility = View.VISIBLE
            binding.txtForgotPassword.visibility = View.GONE
            binding.btnRegister.text = getString(R.string.btn_register)
            binding.txtToggleMode.text = getString(R.string.toggle_to_login)
        }
    }

    private fun resetCodeStage() {
        codeSentTo = null
        binding.codeGroup.visibility = View.GONE
        binding.inCode.setText("")
        if (!isLoginMode) binding.btnRegister.text = getString(R.string.btn_register)
    }

    // ───────────────────────── ورود ─────────────────────────

    private fun attemptLogin() {
        val phone = PhoneValidator.normalize(binding.inPhone.text.toString())
        val password = binding.inPassword.text.toString()

        if (phone.isBlank() || password.isBlank()) {
            showError(getString(R.string.err_required_fields))
            return
        }
        if (!PhoneValidator.isValid(phone)) {
            showError(getString(R.string.err_invalid_phone))
            return
        }

        hideError()
        setLoading(true)

        lifecycleScope.launch {
            try {
                val outcome = SupabaseClient.loginUser(this@RegistrationActivity, phone, password)
                when {
                    outcome.ok && outcome.mustChange -> showForcedPasswordChange(phone)
                    outcome.ok -> {
                        SessionManager.setRegistered(this@RegistrationActivity, phone)
                        goToMain()
                    }
                    outcome.status == "locked" ->
                        showError(getString(R.string.err_login_locked, outcome.minutes))
                    outcome.status == "bad" ->
                        showError(
                            if (outcome.attemptsLeft in 1..4)
                                getString(R.string.err_invalid_login_left, outcome.attemptsLeft)
                            else getString(R.string.err_invalid_login)
                        )
                    else -> showError(getString(R.string.err_network))
                }
            } catch (e: Exception) {
                showError(e.message ?: getString(R.string.err_network))
            } finally {
                setLoading(false)
            }
        }
    }

    /** بعد از ورود با رمز موقتِ ادمین: تا رمز جدید نگذارد، وارد برنامه نمی‌شود. */
    private fun showForcedPasswordChange(phone: String) {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        fun field(hintRes: Int) = EditText(this).apply {
            hint = getString(hintRes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val p1 = field(R.string.label_new_password)
        val p2 = field(R.string.hint_password_confirm)
        container.addView(p1)
        container.addView(p2)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.title_set_new_password)
            .setMessage(R.string.msg_set_new_password)
            .setView(container)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_reset_password, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val a = p1.text.toString()
                val b = p2.text.toString()
                when {
                    a.length < 6 -> Toast.makeText(this, R.string.err_password_short, Toast.LENGTH_SHORT).show()
                    a != b -> Toast.makeText(this, R.string.err_password_mismatch, Toast.LENGTH_SHORT).show()
                    else -> lifecycleScope.launch {
                        val status = SupabaseClient.changePassword(this@RegistrationActivity, a)
                        if (status == "ok") {
                            dialog.dismiss()
                            SessionManager.setRegistered(this@RegistrationActivity, phone)
                            goToMain()
                        } else {
                            Toast.makeText(this@RegistrationActivity, R.string.err_network, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    // ───────────────────────── ثبت‌نام ─────────────────────────

    private fun attemptRegister() {
        val firstName = binding.inFirstName.text.toString().trim()
        val lastName = binding.inLastName.text.toString().trim()
        val phone = PhoneValidator.normalize(binding.inPhone.text.toString())
        val email = binding.inEmail.text.toString().trim().lowercase()
        val password = binding.inPassword.text.toString()
        val passwordConfirm = binding.inPasswordConfirm.text.toString()
        // کد معرف (اختیاری): حروف کوچک و بزرگ فرقی ندارد
        val referralCode = SupabaseClient.normalizeReferralCode(binding.inReferral.text.toString())

        if (firstName.isBlank() || lastName.isBlank() || phone.isBlank() || email.isBlank() ||
            password.isBlank() || passwordConfirm.isBlank()
        ) {
            showError(getString(R.string.err_required_fields))
            return
        }
        if (selectedPhotoUri == null) {
            showError(getString(R.string.err_photo_required))
            return
        }
        if (!PhoneValidator.isValid(phone)) {
            showError(getString(R.string.err_invalid_phone))
            return
        }
        if (!PhoneValidator.isValidEmail(email)) {
            showError(getString(R.string.err_invalid_email))
            return
        }
        if (password.length < 6) {
            showError(getString(R.string.err_password_short))
            return
        }
        if (password != passwordConfirm) {
            showError(getString(R.string.err_password_mismatch))
            return
        }

        hideError()

        // مرحله‌ی ۱: هنوز کدی برای این ایمیل نفرستاده‌ایم → بفرست
        if (codeSentTo != email) {
            sendCode(resend = false, phone = phone, email = email, referralCode = referralCode)
            return
        }

        // مرحله‌ی ۲: کد را داریم → ثبت‌نام نهایی
        val code = PhoneValidator.digits(binding.inCode.text.toString())
        if (code.length != 6) {
            showError(getString(R.string.err_code_bad))
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            try {
                val photoUrl = ensurePhotoUploaded(phone)
                if (photoUrl == null) {
                    showError(getString(R.string.err_network))
                    return@launch
                }
                val result = SupabaseClient.registerUser(
                    this@RegistrationActivity, firstName, lastName, phone, email, code, password, photoUrl
                )
                when (result) {
                    RegisterResult.SUCCESS -> {
                        SessionManager.setRegistered(this@RegistrationActivity, phone)
                        SessionManager.saveUserName(this@RegistrationActivity, firstName, lastName)
                        if (referralCode.isNotEmpty()) {
                            try {
                                SupabaseClient.applyReferral(this@RegistrationActivity, phone, referralCode)
                            } catch (e: Exception) {
                            }
                        }
                        goToMain()
                    }
                    RegisterResult.DUPLICATE -> showDuplicateAndSwitchToLogin()
                    RegisterResult.INVALID_PHONE -> showError(getString(R.string.err_invalid_phone))
                    RegisterResult.INVALID_EMAIL -> showError(getString(R.string.err_invalid_email))
                    RegisterResult.EMAIL_TAKEN -> showError(getString(R.string.err_email_exists))
                    RegisterResult.BAD_CODE -> showError(getString(R.string.err_code_bad))
                    RegisterResult.CODE_EXPIRED -> showError(getString(R.string.err_code_expired))
                    RegisterResult.CODE_LOCKED -> showError(getString(R.string.err_code_locked))
                    RegisterResult.DEVICE_LIMIT -> showError(getString(R.string.err_device_limit))
                    RegisterResult.FAILED -> showError(getString(R.string.err_network))
                }
            } catch (e: Exception) {
                showError(e.message ?: getString(R.string.err_network))
            } finally {
                setLoading(false)
            }
        }
    }

    /**
     * کد تأیید را به ایمیل می‌فرستد. قبلش چک می‌کند شماره تکراری نباشد و کد معرف (اگر هست) درست باشد
     * تا کاربر بیخودی منتظر ایمیل نماند.
     */
    private fun sendCode(
        resend: Boolean,
        phone: String = PhoneValidator.normalize(binding.inPhone.text.toString()),
        email: String = binding.inEmail.text.toString().trim().lowercase(),
        referralCode: String = SupabaseClient.normalizeReferralCode(binding.inReferral.text.toString())
    ) {
        if (!PhoneValidator.isValid(phone) || !PhoneValidator.isValidEmail(email)) {
            showError(getString(R.string.err_invalid_email))
            return
        }
        hideError()
        setLoading(true)
        lifecycleScope.launch {
            try {
                if (!resend) {
                    if (SupabaseClient.isPhoneRegistered(this@RegistrationActivity, phone) == true) {
                        showDuplicateAndSwitchToLogin()
                        return@launch
                    }
                    if (referralCode.isNotEmpty()) {
                        val valid = SupabaseClient.checkReferralCode(this@RegistrationActivity, referralCode)
                        if (valid == null) {
                            showError(getString(R.string.err_network))
                            return@launch
                        }
                        if (!valid) {
                            showError("کد معرف درست نیست. اگر کد ندارید، این کادر را خالی بگذارید.")
                            return@launch
                        }
                    }
                }
                when (SupabaseClient.sendEmailCode(this@RegistrationActivity, email, "register")) {
                    MailResult.SENT -> {
                        codeSentTo = email
                        binding.codeGroup.visibility = View.VISIBLE
                        binding.btnRegister.text = getString(R.string.btn_confirm_register)
                        binding.inCode.requestFocus()
                        Toast.makeText(this@RegistrationActivity, R.string.msg_code_sent, Toast.LENGTH_LONG).show()
                    }
                    MailResult.INVALID_EMAIL, MailResult.INVALID_PHONE -> showError(getString(R.string.err_invalid_email))
                    MailResult.EMAIL_TAKEN -> showError(getString(R.string.err_email_exists))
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

    /** عکس را فقط یک بار آپلود می‌کند (اگر کاربر کد را غلط زد، دوباره آپلود نشود). */
    private suspend fun ensurePhotoUploaded(phone: String): String? {
        val uri = selectedPhotoUri ?: return null
        if (uploadedPhotoUrl != null && uploadedPhotoFor == uri) return uploadedPhotoUrl
        val bytes = compressPhoto(uri) ?: return null
        val url = SupabaseClient.uploadProfilePhoto(this, phone, "image/jpeg", bytes)
        if (url != null) {
            uploadedPhotoUrl = url
            uploadedPhotoFor = uri
        }
        return url
    }

    /** عکس انتخاب‌شده را برای آپلود سریع‌تر، کوچک و فشرده می‌کند. */
    private fun compressPhoto(uri: Uri): ByteArray? {
        return try {
            val input = contentResolver.openInputStream(uri) ?: return null
            val original = BitmapFactory.decodeStream(input)
            input.close()
            if (original == null) return null

            val maxDimension = 800
            val ratio = minOf(
                maxDimension.toFloat() / original.width,
                maxDimension.toFloat() / original.height,
                1f
            )
            val scaled = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    original, (original.width * ratio).toInt(), (original.height * ratio).toInt(), true
                )
            } else {
                original
            }

            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, output)
            output.toByteArray()
        } catch (e: Exception) {
            null
        }
    }

    /** شماره‌ی تکراری: پیام می‌دهد و صفحه را روی حالت «ورود» می‌گذارد (شماره پر می‌ماند). */
    private fun showDuplicateAndSwitchToLogin() {
        if (!isLoginMode) toggleMode()
        showError(getString(R.string.err_phone_exists))
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnRegister.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.txtError.text = message
        binding.txtError.visibility = View.VISIBLE
    }

    private fun hideError() {
        binding.txtError.visibility = View.GONE
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
