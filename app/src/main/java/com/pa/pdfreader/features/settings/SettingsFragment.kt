package com.pa.pdfreader.features.settings

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pa.pdfreader.R
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.core.theme.ThemeManager
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.databinding.FragmentSettingsBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupThemeSelector()
        setupStorageSection()
        setupProfileSection()
        setupPrivacySection()
    }

    private fun setupThemeSelector() {
        val currentMode = ThemeManager.getThemeMode(requireContext())
        when (currentMode) {
            ThemeManager.MODE_LIGHT -> binding.rbThemeLight.isChecked = true
            ThemeManager.MODE_DARK -> binding.rbThemeDark.isChecked = true
            else -> binding.rbThemeSystem.isChecked = true
        }

        binding.rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val newMode = when (checkedId) {
                R.id.rbThemeLight -> ThemeManager.MODE_LIGHT
                R.id.rbThemeDark -> ThemeManager.MODE_DARK
                else -> ThemeManager.MODE_SYSTEM
            }
            if (newMode != currentMode) {
                ThemeManager.saveThemeMode(requireContext(), newMode)
            }
        }
    }

    private fun setupStorageSection() {
        updateCacheSizeDisplay()

        binding.btnClearCache.setOnClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                val freed = FileUtils.clearCache(requireContext())
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Freed ${FileUtils.formatFileSize(freed)} of temporary space.", Toast.LENGTH_SHORT).show()
                    updateCacheSizeDisplay()
                }
            }
        }
    }

    private fun updateCacheSizeDisplay() {
        lifecycleScope.launch(Dispatchers.IO) {
            val cacheDirs = listOf(
                File(requireContext().cacheDir, "pdf_cache"),
                File(requireContext().cacheDir, "pdf_tools"),
                File(requireContext().cacheDir, "thumbnails")
            )
            var totalBytes = 0L
            cacheDirs.forEach { dir ->
                if (dir.exists()) {
                    dir.listFiles()?.forEach { file ->
                        totalBytes += file.length()
                    }
                }
            }
            withContext(Dispatchers.Main) {
                _binding?.tvCacheSize?.text = "${FileUtils.formatFileSize(totalBytes)} cached"
            }
        }
    }

    private fun setupProfileSection() {
        val prefs = requireContext().getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val userName = prefs.getString("user_name", null)
        val userEmail = prefs.getString("user_email", null)

        if (!userName.isNullOrEmpty()) {
            binding.tvProfileName.text = userName
            binding.tvProfileSubtitle.text = userEmail ?: "Registered user"
            binding.btnAccountAction.text = "Account"
        } else {
            binding.tvProfileName.text = "Guest Mode"
            binding.tvProfileSubtitle.text = "No account required. 100% offline & private."
            binding.btnAccountAction.text = "Sign In"
        }

        binding.btnAccountAction.setOnClickListener {
            showOptionalRegistrationDialog()
        }
    }

    private fun showOptionalRegistrationDialog() {
        val prefs = requireContext().getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val currentName = prefs.getString("user_name", "") ?: ""
        val currentEmail = prefs.getString("user_email", "") ?: ""

        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 40, 60, 20)
        }

        val etName = EditText(requireContext()).apply {
            hint = "Your Name"
            setText(currentName)
        }
        val etEmail = EditText(requireContext()).apply {
            hint = "Email Address"
            setText(currentEmail)
        }

        layout.addView(etName)
        layout.addView(etEmail)

        AlertDialog.Builder(requireContext())
            .setTitle(if (currentName.isEmpty()) "Optional Profile" else "Edit Profile")
            .setMessage("Registration is completely optional. All PDF tools and reader features work offline without an account.")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val name = etName.text.toString().trim()
                val email = etEmail.text.toString().trim()
                prefs.edit()
                    .putString("user_name", name)
                    .putString("user_email", email)
                    .apply()
                setupProfileSection()
                Toast.makeText(requireContext(), "Profile updated", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Continue as Guest") { _, _ ->
                prefs.edit().remove("user_name").remove("user_email").apply()
                setupProfileSection()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupPrivacySection() {
        binding.cardPrivacyPolicy.setOnClickListener {
            com.pa.pdfreader.features.privacy.PrivacyPolicyActivity.start(requireContext())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
