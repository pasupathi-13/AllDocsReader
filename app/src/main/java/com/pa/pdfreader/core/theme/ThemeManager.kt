package com.pa.pdfreader.core.theme

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.pa.pdfreader.core.constants.AppConstants

object ThemeManager {
    const val MODE_SYSTEM = 0
    const val MODE_LIGHT = 1
    const val MODE_DARK = 2

    fun applyTheme(context: Context) {
        val mode = getThemeMode(context)
        setThemeMode(mode)
    }

    fun setThemeMode(mode: Int) {
        when (mode) {
            MODE_LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            MODE_DARK -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO) // Default to clean Light Theme
        }
    }

    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        return try {
            // Default theme for every new app installation/download is Light Mode
            prefs.getInt(AppConstants.KEY_THEME_MODE, MODE_LIGHT)
        } catch (_: Exception) {
            try {
                if (prefs.getBoolean(AppConstants.KEY_THEME_MODE, false)) MODE_DARK else MODE_LIGHT
            } catch (_: Exception) {
                MODE_LIGHT
            }
        }
    }

    fun isDarkMode(context: Context): Boolean {
        return getThemeMode(context) == MODE_DARK
    }

    fun setDarkMode(context: Context, isDark: Boolean) {
        val mode = if (isDark) MODE_DARK else MODE_LIGHT
        saveThemeMode(context, mode)
    }

    fun saveThemeMode(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(AppConstants.KEY_THEME_MODE, mode).apply()
        setThemeMode(mode)
    }
}
