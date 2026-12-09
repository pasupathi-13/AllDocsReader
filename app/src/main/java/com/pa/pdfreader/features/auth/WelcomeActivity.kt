package com.pa.pdfreader.features.auth

import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.pa.pdfreader.R
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.databinding.ActivityWelcomeBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WelcomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWelcomeBinding

    private var pendingVerificationOtp: String? = null
    private var pendingName: String = ""
    private var pendingPhone: String = ""
    private var pendingEmail: String = ""

    companion object {
        // Connected Google Sheet Webhook URL (Free email dispatch via MailApp / Apps Script)
        var WEBHOOK_URL: String = "https://script.google.com/macros/s/AKfycbzC-xpCDjgUjwM-4jBSNHwlpxrCmupgiesAu1E5MdqwBSF8kFsjyK6ZvApGLVhc_5cyVQ/exec"

        fun start(context: Context) {
            val intent = Intent(context, WelcomeActivity::class.java)
            context.startActivity(intent)
        }
    }

    private val accountPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (!email.isNullOrEmpty()) {
                binding.etEmail.setText(email)
                binding.tilEmail.error = null
                if (binding.etName.text.isNullOrBlank()) {
                    binding.etName.requestFocus()
                    Toast.makeText(this, "Email selected! Please enter your name and phone number", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Selected $email", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWelcomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Clear icon tint so Google colored logo renders naturally
        binding.btnGoogleSignIn.iconTint = null

        checkExistingAccount()
        setupListeners()
    }

    private fun checkExistingAccount() {
        val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val isRegistered = prefs.getBoolean(AppConstants.KEY_USER_REGISTERED, false)
        val isEmailVerified = prefs.getBoolean(AppConstants.KEY_EMAIL_VERIFIED, false)

        if (isRegistered) {
            val name = prefs.getString(AppConstants.KEY_USER_NAME, "") ?: ""
            val phone = prefs.getString(AppConstants.KEY_USER_PHONE, "") ?: ""
            val email = prefs.getString(AppConstants.KEY_USER_EMAIL, "") ?: ""

            binding.tvWelcomeTitle.text = "My Account"
            binding.tvWelcomeSubtitle.text = "Review & update your profile details"
            binding.btnGetStarted.text = "Save & Update Profile"
            binding.btnLogout.visibility = View.VISIBLE

            if (binding.etName.text.isNullOrEmpty()) binding.etName.setText(name)
            if (binding.etPhone.text.isNullOrEmpty()) binding.etPhone.setText(phone)
            if (binding.etEmail.text.isNullOrEmpty()) binding.etEmail.setText(email)

            if (isEmailVerified && email.isNotBlank()) {
                binding.layoutEmailVerifiedBadge.visibility = View.VISIBLE
            } else {
                binding.layoutEmailVerifiedBadge.visibility = View.GONE
            }
        } else {
            binding.btnLogout.visibility = View.GONE
            binding.layoutEmailVerifiedBadge.visibility = View.GONE
        }
    }

    private fun setupListeners() {
        // Google Sign-In Button
        binding.btnGoogleSignIn.setOnClickListener {
            try {
                val intent = AccountManager.newChooseAccountIntent(
                    null,
                    null,
                    arrayOf("com.google"),
                    null,
                    null,
                    null,
                    null
                )
                accountPickerLauncher.launch(intent)
            } catch (e: Exception) {
                // Fallback for devices without Play Services
                Toast.makeText(this, "Please enter your details below", Toast.LENGTH_SHORT).show()
                binding.etName.requestFocus()
            }
        }

        // Log Out Button
        binding.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Log Out")
                .setMessage("Are you sure you want to log out of your account?")
                .setPositiveButton("Log Out") { _, _ ->
                    val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.edit()
                        .putBoolean(AppConstants.KEY_USER_REGISTERED, false)
                        .putBoolean(AppConstants.KEY_EMAIL_VERIFIED, false)
                        .remove(AppConstants.KEY_USER_NAME)
                        .remove(AppConstants.KEY_USER_PHONE)
                        .remove(AppConstants.KEY_USER_EMAIL)
                        .apply()

                    binding.etName.setText("")
                    binding.etPhone.setText("")
                    binding.etEmail.setText("")
                    binding.tvWelcomeTitle.text = "Welcome to All Docs Reader"
                    binding.tvWelcomeSubtitle.text = "Set up your profile once. You won't be asked to sign in again."
                    binding.btnGetStarted.text = "Get Started"
                    binding.btnLogout.visibility = View.GONE
                    binding.layoutEmailVerifiedBadge.visibility = View.GONE

                    Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // Get Started / Update Button
        binding.btnGetStarted.setOnClickListener {
            val name = binding.etName.text?.toString()?.trim().orEmpty()
            val phone = binding.etPhone.text?.toString()?.trim().orEmpty()
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()

            var isValid = true

            // 1. Validate Name
            if (name.length < 2) {
                binding.tilName.error = "Please enter your full name (at least 2 letters)"
                isValid = false
            } else {
                binding.tilName.error = null
            }

            // 2. Validate Mobile Number (Must be 10 digits)
            val cleanPhone = phone.replace("+91", "").replace("-", "").replace(" ", "").trim()
            if (cleanPhone.length != 10 || !cleanPhone.all { it.isDigit() }) {
                binding.tilPhone.error = "Please enter a valid 10-digit mobile number"
                isValid = false
            } else {
                binding.tilPhone.error = null
            }

            // 3. Validate Email Address
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                binding.tilEmail.error = "Please enter a valid email address (e.g. user@gmail.com)"
                isValid = false
            } else {
                binding.tilEmail.error = null
            }

            if (!isValid) return@setOnClickListener

            val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
            val savedEmail = prefs.getString(AppConstants.KEY_USER_EMAIL, "") ?: ""
            val isAlreadyVerified = prefs.getBoolean(AppConstants.KEY_EMAIL_VERIFIED, false) &&
                    email.equals(savedEmail, ignoreCase = true)

            if (isAlreadyVerified) {
                saveUserProfileAndProceed(name, cleanPhone, email)
            } else {
                // Free Email Verification Flow
                showEmailVerificationDialog(name, cleanPhone, email)
            }
        }

        // Privacy Policy & Safety
        binding.tvWelcomePrivacyPolicy.setOnClickListener {
            com.pa.pdfreader.features.privacy.PrivacyPolicyActivity.start(this)
        }
    }

    private fun showEmailVerificationDialog(name: String, phone: String, email: String) {
        pendingName = name
        pendingPhone = phone
        pendingEmail = email

        val otp = (100000..999999).random().toString()
        pendingVerificationOtp = otp

        // Free email dispatch via Google Apps Script Webhook
        sendOtpViaWebhook(email, name, otp)

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_verify_email, null)
        val tvDesc = dialogView.findViewById<TextView>(R.id.tvVerifyEmailDesc)
        val tilOtp = dialogView.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilOtp)
        val etOtp = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etOtpCode)
        val btnResend = dialogView.findViewById<TextView>(R.id.btnResendCode)
        val btnConfirm = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnConfirmVerify)
        val btnCancel = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCancelVerify)

        tvDesc.text = "We sent a 6-digit verification code to:\n$email"
        tilOtp.helperText = null

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        btnConfirm.setOnClickListener {
            val enteredCode = etOtp.text?.toString()?.trim().orEmpty()
            if (enteredCode == pendingVerificationOtp) {
                val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putBoolean(AppConstants.KEY_EMAIL_VERIFIED, true).apply()
                binding.layoutEmailVerifiedBadge.visibility = View.VISIBLE
                dialog.dismiss()
                Toast.makeText(this, "✓ Email verified successfully!", Toast.LENGTH_SHORT).show()
                saveUserProfileAndProceed(pendingName, pendingPhone, pendingEmail)
            } else {
                tilOtp.error = "Incorrect code. Please enter the 6-digit code sent to your email."
            }
        }

        btnResend.setOnClickListener {
            val newOtp = (100000..999999).random().toString()
            pendingVerificationOtp = newOtp
            sendOtpViaWebhook(email, name, newOtp)
            tilOtp.error = null
            tilOtp.helperText = null
            etOtp.setText("")
            Toast.makeText(this, "New verification code sent to your email!", Toast.LENGTH_SHORT).show()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun sendOtpViaWebhook(email: String, name: String, otp: String) {
        if (WEBHOOK_URL.isBlank()) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val client = OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()

                val json = JSONObject().apply {
                    put("action", "send_otp")
                    put("email", email)
                    put("name", name)
                    put("otp", otp)
                    put("app", "All Docs Reader")
                }

                val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(WEBHOOK_URL)
                    .post(body)
                    .build()

                val response = client.newCall(request).execute()
                val respStr = response.body?.string().orEmpty()
                response.close()

                if (respStr.contains("\"status\":\"error\"") && respStr.contains("permission")) {
                    launch(Dispatchers.Main) {
                        Toast.makeText(
                            this@WelcomeActivity,
                            "Google Permission Required: Please click 'Run' once in your Google Apps Script editor to authorize email sending.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else if (respStr.contains("\"status\":\"success\"")) {
                    launch(Dispatchers.Main) {
                        Toast.makeText(
                            this@WelcomeActivity,
                            "Email sent to $email! Please check Inbox or Spam folder.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (_: Exception) {
                // Fail silently so network glitches never crash the app
            }
        }
    }

    private fun saveUserProfileAndProceed(name: String, phone: String, email: String) {
        val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(AppConstants.KEY_USER_REGISTERED, true)
            .putString(AppConstants.KEY_USER_NAME, name)
            .putString(AppConstants.KEY_USER_PHONE, phone)
            .putString(AppConstants.KEY_USER_EMAIL, email)
            .apply()

        // Asynchronously post user info to Google Sheet webhook
        if (WEBHOOK_URL.isNotBlank()) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val client = OkHttpClient.Builder()
                        .followRedirects(true)
                        .followSslRedirects(true)
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .build()

                    val json = JSONObject().apply {
                        put("action", "register")
                        put("name", name)
                        put("phone", phone)
                        put("email", email)
                        put("email_verified", true)
                        put("registered_at", System.currentTimeMillis())
                    }

                    val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                    val request = Request.Builder()
                        .url(WEBHOOK_URL)
                        .post(body)
                        .build()

                    client.newCall(request).execute().close()
                } catch (_: Exception) {
                    // Fail silently so user is never blocked
                }
            }
        }

        Toast.makeText(this, "Profile saved successfully, $name!", Toast.LENGTH_SHORT).show()
        finish()
    }
}
