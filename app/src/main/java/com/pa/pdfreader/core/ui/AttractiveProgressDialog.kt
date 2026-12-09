package com.pa.pdfreader.core.ui

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.Window
import android.view.animation.DecelerateInterpolator
import com.pa.pdfreader.databinding.DialogAttractiveLoadingBinding

class AttractiveProgressDialog(private val context: Context) {

    private var dialog: Dialog? = null
    private var binding: DialogAttractiveLoadingBinding? = null
    private var animator: ValueAnimator? = null

    fun show(
        title: String = "Processing Document",
        subtitle: String = "Converting offline on your phone"
    ) {
        dismiss()

        binding = DialogAttractiveLoadingBinding.inflate(LayoutInflater.from(context))
        dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(binding!!.root)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }

        binding?.apply {
            tvLoadingTitle.text = title
            tvLoadingSubtitle.text = subtitle
            tvLoadingPercent.text = "0%"
            linearProgress.progress = 0
            tvLoadingStep.text = "Initializing document..."
        }

        dialog?.show()
        startAutoProgress()
    }

    private fun startAutoProgress() {
        animator?.cancel()
        animator = ValueAnimator.ofInt(0, 92).apply {
            duration = 1800
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                val p = va.animatedValue as Int
                binding?.let { b ->
                    b.linearProgress.progress = p
                    b.tvLoadingPercent.text = "$p%"
                    b.tvLoadingStep.text = when {
                        p < 25 -> "Analyzing pages: $p%..."
                        p < 55 -> "Processing content: $p%..."
                        p < 85 -> "Building output document: $p%..."
                        else -> "Finalizing document: $p%..."
                    }
                }
            }
            start()
        }
    }

    fun setProgress(percent: Int, stepText: String? = null) {
        val clamped = percent.coerceIn(0, 100)
        binding?.let { b ->
            b.linearProgress.progress = clamped
            b.tvLoadingPercent.text = "$clamped%"
            if (stepText != null) {
                b.tvLoadingStep.text = stepText
            } else {
                b.tvLoadingStep.text = "Building document: $clamped%..."
            }
        }
    }

    fun completeAndDismiss(onDismissed: () -> Unit) {
        animator?.cancel()
        binding?.let { b ->
            b.linearProgress.progress = 100
            b.tvLoadingPercent.text = "100%"
            b.tvLoadingStep.text = "Completed 100%!"
            b.root.postDelayed({
                dismiss()
                onDismissed()
            }, 250)
        } ?: run {
            dismiss()
            onDismissed()
        }
    }

    fun dismiss() {
        animator?.cancel()
        animator = null
        try {
            if (dialog?.isShowing == true) {
                dialog?.dismiss()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        dialog = null
        binding = null
    }
}
