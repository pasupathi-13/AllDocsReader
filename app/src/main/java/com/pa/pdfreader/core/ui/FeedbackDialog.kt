package com.pa.pdfreader.core.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.Window
import android.widget.ImageView
import android.widget.Toast
import com.pa.pdfreader.R
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.databinding.DialogFeedbackBinding
import com.pa.pdfreader.features.auth.WelcomeActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object FeedbackDialog {

    fun show(context: Context) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val binding = DialogFeedbackBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.90).toInt(),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )

        var currentRating = 5
        val stars = listOf(binding.star1, binding.star2, binding.star3, binding.star4, binding.star5)

        fun updateStars(rating: Int) {
            currentRating = rating
            for (i in 0 until 5) {
                if (i < rating) {
                    stars[i].setImageResource(R.drawable.ic_star_filled)
                } else {
                    stars[i].setImageResource(R.drawable.ic_star_outline)
                }
            }
            binding.tvRatingLabel.text = when (rating) {
                1 -> "1 - Needs a lot of work 😞"
                2 -> "2 - Could be better 😐"
                3 -> "3 - Good 🙂"
                4 -> "4 - Great! 😊"
                else -> "5 - Excellent! ⭐"
            }
        }

        for (i in 0 until 5) {
            val r = i + 1
            stars[i].setOnClickListener { updateStars(r) }
        }

        binding.btnCancelFeedback.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnSubmitFeedback.setOnClickListener {
            val message = binding.etFeedbackMessage.text?.toString()?.trim().orEmpty()
            if (message.isEmpty()) {
                binding.tilFeedbackMessage.error = "Please enter your message"
                return@setOnClickListener
            } else {
                binding.tilFeedbackMessage.error = null
            }

            val category = when (binding.chipGroupCategory.checkedChipId) {
                R.id.chipFeature -> "Feature Request"
                R.id.chipBug -> "Bug Report"
                R.id.chipUi -> "UI Suggestion"
                else -> "General"
            }

            val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
            val userName = prefs.getString(AppConstants.KEY_USER_NAME, "User") ?: "User"
            val userEmail = prefs.getString(AppConstants.KEY_USER_EMAIL, "-") ?: "-"
            val userPhone = prefs.getString(AppConstants.KEY_USER_PHONE, "-") ?: "-"

            binding.btnSubmitFeedback.isEnabled = false
            binding.btnSubmitFeedback.text = "Sending..."

            // Send to Google Sheet Webhook asynchronously
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val client = OkHttpClient.Builder()
                        .followRedirects(true)
                        .followSslRedirects(true)
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .build()

                    val json = JSONObject().apply {
                        put("action", "feedback")
                        put("rating", currentRating)
                        put("category", category)
                        put("message", message)
                        put("name", userName)
                        put("email", userEmail)
                        put("phone", userPhone)
                        put("timestamp", System.currentTimeMillis())
                    }

                    if (WelcomeActivity.WEBHOOK_URL.isNotBlank()) {
                        val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                        val req = Request.Builder()
                            .url(WelcomeActivity.WEBHOOK_URL)
                            .post(body)
                            .build()
                        client.newCall(req).execute().close()
                    }
                } catch (_: Exception) {}

                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Thank you for your feedback!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
        }

        dialog.show()
    }
}
