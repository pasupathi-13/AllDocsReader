package com.pa.pdfreader

import android.app.Application
import com.pa.pdfreader.core.server.MobileConverterServer
import com.pa.pdfreader.core.theme.ThemeManager
import com.pa.pdfreader.core.utils.FileUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlin.concurrent.thread

class PdfApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Enable full-document offscreen drawing for high-DPI WebView-to-PDF rendering
        try {
            android.webkit.WebView.enableSlowWholeDocumentDraw()
        } catch (_: Throwable) {}

        // Initialize PDFBox for offline document processing
        PDFBoxResourceLoader.init(applicationContext)

        // Apply saved user theme mode (System/Light/Dark)
        ThemeManager.applyTheme(applicationContext)

        // Start 100% On-Device Embedded Mobile Converter Server on localhost
        MobileConverterServer.start(applicationContext)

        // Purge any temporary session files on startup to keep storage minimal
        thread(priority = Thread.MIN_PRIORITY) {
            try {
                FileUtils.clearCache(applicationContext)
            } catch (_: Exception) {}
        }
    }
}
