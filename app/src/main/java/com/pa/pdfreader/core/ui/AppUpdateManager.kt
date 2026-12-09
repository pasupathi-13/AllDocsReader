package com.pa.pdfreader.core.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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

object AppUpdateManager {

    private var hasAutoCheckedInSession = false

    fun getVersionName(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    fun getVersionCode(context: Context): Long {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        } catch (_: Exception) {
            1L
        }
    }

    fun checkForUpdates(context: Context, isManualCheck: Boolean = false) {
        if (!isManualCheck && hasAutoCheckedInSession) {
            return
        }

        val currentVersionCode = getVersionCode(context)
        val currentVersionName = getVersionName(context)

        if (WelcomeActivity.WEBHOOK_URL.isBlank()) {
            if (isManualCheck) {
                Toast.makeText(
                    context,
                    "App is up to date (v$currentVersionName)",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()

                val json = JSONObject().apply {
                    put("action", "check_update")
                    put("current_version_code", currentVersionCode)
                    put("current_version_name", currentVersionName)
                }

                val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url(WelcomeActivity.WEBHOOK_URL)
                    .post(body)
                    .build()

                val response = client.newCall(request).execute()
                val responseStr = response.body?.string().orEmpty()
                response.close()

                if (responseStr.isNotBlank()) {
                    val respJson = JSONObject(responseStr)
                    val latestVersionCode = respJson.optLong("latest_version_code", currentVersionCode)
                    val latestVersionName = respJson.optString("latest_version_name", currentVersionName)
                    val updateUrl = respJson.optString("download_url", "")
                    val changelog = respJson.optString("changelog", "Bug fixes and performance improvements.")

                    withContext(Dispatchers.Main) {
                        hasAutoCheckedInSession = true
                        if (latestVersionCode > currentVersionCode && updateUrl.isNotBlank()) {
                            showUpdateDialog(context, latestVersionName, changelog, updateUrl)
                        } else if (isManualCheck) {
                            Toast.makeText(
                                context,
                                "You are on the latest version (v$currentVersionName)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            } catch (_: Exception) {
                if (isManualCheck) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            "You are on the latest version (v$currentVersionName)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun showUpdateDialog(context: Context, versionName: String, changelog: String, downloadUrl: String) {
        MaterialAlertDialogBuilder(context)
            .setTitle("🚀 Update Available (v$versionName)")
            .setMessage("A newer version of All Docs Reader is available!\n\nWhat's new:\n$changelog")
            .setPositiveButton("Update Now") { _, _ ->
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(context, "Could not open download link", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Later", null)
            .setCancelable(true)
            .show()
    }
}
