package com.pa.pdfreader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.core.theme.ThemeManager
import com.pa.pdfreader.core.ui.AppUpdateManager
import com.pa.pdfreader.core.ui.FeedbackDialog
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.models.PdfToolsRegistry
import com.pa.pdfreader.databinding.ActivityMainBinding
import com.pa.pdfreader.features.auth.WelcomeActivity
import com.pa.pdfreader.features.home.HomeFragment
import com.pa.pdfreader.features.reader.DocViewerActivity
import com.pa.pdfreader.features.reader.PdfReaderActivity
import com.pa.pdfreader.features.tools.ToolHostActivity
import com.pa.pdfreader.features.tools.ToolsFragment
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private lateinit var homeFragment: HomeFragment
    private lateinit var toolsFragment: ToolsFragment
    private var activeFragment: Fragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Safely apply saved Dark Mode preference via ThemeManager
        ThemeManager.applyTheme(this)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        setupFragments(savedInstanceState)
        setupSideDrawer()
        handleIncomingPdfIntent(intent)

        val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val isRegistered = prefs.getBoolean(AppConstants.KEY_USER_REGISTERED, false)
        if (!isRegistered && savedInstanceState == null) {
            WelcomeActivity.start(this)
        }

        // Silently check for app updates in background
        AppUpdateManager.checkForUpdates(this, isManualCheck = false)
    }

    private fun setupFragments(savedInstanceState: Bundle?) {
        val fm = supportFragmentManager
        if (savedInstanceState == null) {
            homeFragment = HomeFragment()
            toolsFragment = ToolsFragment()

            fm.beginTransaction()
                .add(R.id.navHostContainer, toolsFragment, "TAG_TOOLS")
                .hide(toolsFragment)
                .add(R.id.navHostContainer, homeFragment, "TAG_HOME")
                .commit()

            activeFragment = homeFragment
        } else {
            homeFragment = fm.findFragmentByTag("TAG_HOME") as? HomeFragment ?: HomeFragment()
            toolsFragment = fm.findFragmentByTag("TAG_TOOLS") as? ToolsFragment ?: ToolsFragment()
            activeFragment = if (toolsFragment.isVisible) toolsFragment else homeFragment
        }
    }

    private fun setupSideDrawer() {
        val drawer = binding.layoutSideDrawer

        // 1. Thumbs Up
        drawer.btnDrawerThumbUp.setOnClickListener {
            Toast.makeText(this, "Thank you for using All Docs Reader!", Toast.LENGTH_SHORT).show()
        }

        // 2. User Account Card & Account Menu Item
        updateDrawerAccountProfile()
        drawer.cardDrawerAccount.setOnClickListener {
            closeDrawer()
            WelcomeActivity.start(this)
        }
        drawer.btnDrawerAccount.setOnClickListener {
            closeDrawer()
            WelcomeActivity.start(this)
        }

        // 3. Import files
        drawer.btnDrawerImportFiles.setOnClickListener {
            closeDrawer()
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Select file using device file manager", Toast.LENGTH_SHORT).show()
            }
        }

        // 4. Feedback
        drawer.btnDrawerFeedback.setOnClickListener {
            closeDrawer()
            FeedbackDialog.show(this)
        }

        // 5. Dark Mode Toggle
        val isDark = ThemeManager.isDarkMode(this)
        drawer.switchDrawerDarkMode.setOnCheckedChangeListener(null)
        drawer.switchDrawerDarkMode.isChecked = isDark
        drawer.switchDrawerDarkMode.setOnCheckedChangeListener { _, isChecked ->
            ThemeManager.setDarkMode(this, isChecked)
        }

        // 6. Keep screen on Switch
        drawer.switchDrawerKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                Toast.makeText(this, "Screen will stay awake while reading", Toast.LENGTH_SHORT).show()
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        // 7. Scan settings
        drawer.btnDrawerScanSettings.setOnClickListener {
            closeDrawer()
            ToolHostActivity.start(this, PdfToolsRegistry.TOOL_SCANNER)
        }

        // 8. Text to PDF
        drawer.btnDrawerTextToPdf.setOnClickListener {
            closeDrawer()
            ToolHostActivity.start(this, PdfToolsRegistry.TOOL_TEXT_TO_PDF)
        }

        // 9. Check for updates
        drawer.tvDrawerVersion.text = "Version " + AppUpdateManager.getVersionName(this)
        drawer.btnDrawerCheckUpdate.setOnClickListener {
            closeDrawer()
            AppUpdateManager.checkForUpdates(this, isManualCheck = true)
        }

        // 10. Privacy Policy & Safety
        drawer.btnDrawerPrivacyPolicy.setOnClickListener {
            closeDrawer()
            com.pa.pdfreader.features.privacy.PrivacyPolicyActivity.start(this)
        }

        // 11. Log out
        drawer.btnDrawerLogout.setOnClickListener {
            closeDrawer()
            showLogoutConfirmationDialog()
        }
    }

    private fun showLogoutConfirmationDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Log Out")
            .setMessage("Are you sure you want to log out of your account?")
            .setPositiveButton("Log Out") { _, _ ->
                val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit()
                    .putBoolean(AppConstants.KEY_USER_REGISTERED, false)
                    .remove(AppConstants.KEY_USER_NAME)
                    .remove(AppConstants.KEY_USER_EMAIL)
                    .remove(AppConstants.KEY_USER_PHONE)
                    .apply()
                updateDrawerAccountProfile()
                Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show()
                WelcomeActivity.start(this)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateDrawerAccountProfile() {
        val drawer = binding.layoutSideDrawer
        val prefs = getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        val isRegistered = prefs.getBoolean(AppConstants.KEY_USER_REGISTERED, false)
        val name = prefs.getString(AppConstants.KEY_USER_NAME, "") ?: ""
        val email = prefs.getString(AppConstants.KEY_USER_EMAIL, "") ?: ""
        val phone = prefs.getString(AppConstants.KEY_USER_PHONE, "") ?: ""

        if (isRegistered && name.isNotBlank()) {
            drawer.tvDrawerUserName.text = name
            val contactInfo = if (email.isNotBlank()) email else phone
            drawer.tvDrawerUserEmail.text = contactInfo.ifBlank { "Active Account" }
        } else {
            drawer.tvDrawerUserName.text = "My Account"
            drawer.tvDrawerUserEmail.text = "Tap to sign in / manage profile"
        }
    }

    override fun onResume() {
        super.onResume()
        updateDrawerAccountProfile()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri: Uri? = intent.data
            if (uri != null) {
                val fileName = FileUtils.getFileName(this, uri)
                FileUtils.openDocumentFile(this, null, uri, fileName)
            }
        }
    }

    fun openDrawer() {
        binding.mainDrawerLayout.openDrawer(GravityCompat.START)
    }

    fun closeDrawer() {
        binding.mainDrawerLayout.closeDrawer(GravityCompat.START)
    }

    fun openHome() {
        showFragment(homeFragment)
        homeFragment.switchToAllFilesTab()
    }

    fun openRecent() {
        showFragment(homeFragment)
        homeFragment.switchToRecentTab()
    }

    fun openFavorite() {
        showFragment(homeFragment)
        homeFragment.switchToFavoritesTab()
    }

    fun openTools() {
        showFragment(toolsFragment)
    }

    private fun showFragment(target: Fragment) {
        if (activeFragment == target) return

        val transaction = supportFragmentManager.beginTransaction()
        activeFragment?.let { transaction.hide(it) }
        transaction.show(target).commitAllowingStateLoss()
        activeFragment = target
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            FileUtils.clearCache(applicationContext)
        } catch (_: Exception) {}
    }
}
