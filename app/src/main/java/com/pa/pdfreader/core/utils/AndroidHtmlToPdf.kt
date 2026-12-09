package com.pa.pdfreader.core.utils

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.print.PdfPrintHelper
import android.print.PrintAttributes
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.ceil

/**
 * 100% On-Device HTML to PDF Converter.
 * Primary engine: Chromium PrintDocumentAdapter (true vector PDF).
 * Fallback engine: High-DPI paginated WebView -> Android PdfDocument canvas renderer
 * so PDF generation never fails or hangs on any Android OEM or ART version.
 */
object AndroidHtmlToPdf {

    suspend fun convertHtmlToPdf(
        context: Context,
        html: String,
        outputFile: File,
        isLandscape: Boolean = false
    ): Boolean = suspendCancellableCoroutine { continuation ->
        val handler = Handler(Looper.getMainLooper())
        handler.post {
            var webView: WebView? = null
            var attachedParent: ViewGroup? = null
            var hasResumed = false
            var timeoutRunnable: Runnable? = null
            var printWatchdogRunnable: Runnable? = null

            fun cleanupWebView() {
                handler.post {
                    try {
                        attachedParent?.let { parent ->
                            webView?.let { wv -> parent.removeView(wv) }
                        }
                    } catch (_: Throwable) {}
                    try {
                        webView?.destroy()
                    } catch (_: Throwable) {}
                    webView = null
                    attachedParent = null
                }
            }

            fun safeResume(result: Boolean) {
                if (!hasResumed) {
                    hasResumed = true
                    timeoutRunnable?.let { handler.removeCallbacks(it) }
                    printWatchdogRunnable?.let { handler.removeCallbacks(it) }
                    cleanupWebView()
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
            }

            continuation.invokeOnCancellation {
                timeoutRunnable?.let { handler.removeCallbacks(it) }
                printWatchdogRunnable?.let { handler.removeCallbacks(it) }
                cleanupWebView()
            }

            try {
                outputFile.parentFile?.mkdirs()

                // Dynamically detect exact slide deck dimensions from HTML @page size rule
                val sizeMatch = Regex("""size:\s*(\d+)px\s+(\d+)px""").find(html)
                val parsedSlideW = sizeMatch?.groupValues?.get(1)?.toIntOrNull()
                val parsedSlideH = sizeMatch?.groupValues?.get(2)?.toIntOrNull()
                val isSlideDeck = html.contains("class=\"slide-card\"") || html.contains("slide-card") || (parsedSlideW != null && parsedSlideH != null)

                val viewW = parsedSlideW ?: if (isLandscape) 1280 else 960
                val viewH = parsedSlideH ?: if (isLandscape) 720 else 1358

                val wv = WebView(context).apply {
                    setBackgroundColor(Color.WHITE)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        setSupportZoom(false)
                    }
                }
                webView = wv

                // Attach off-screen to Activity decorView if available so Chromium compositor always ticks
                val decor = (context as? Activity)?.window?.decorView as? ViewGroup
                if (decor != null) {
                    try {
                        wv.translationX = -30000f
                        wv.layoutParams = ViewGroup.LayoutParams(viewW, viewH)
                        decor.addView(wv)
                        attachedParent = decor
                    } catch (_: Throwable) {
                        attachedParent = null
                    }
                }

                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(viewW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(viewH, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, viewW, viewH)

                val timeout = Runnable {
                    if (!hasResumed) {
                        val currentWv = webView
                        if (currentWv != null) {
                            renderWebViewWithPdfDocument(currentWv, outputFile, isLandscape, viewW) { ok ->
                                safeResume(ok)
                            }
                        } else {
                            safeResume(false)
                        }
                    }
                }
                timeoutRunnable = timeout
                handler.postDelayed(timeout, 15000)

                wv.webViewClient = object : WebViewClient() {
                    private var handledFinish = false

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (handledFinish || hasResumed) return
                        handledFinish = true

                        // Give Chromium 350ms to finish decoding base64 images & computing layout
                        handler.postDelayed({
                            if (hasResumed) return@postDelayed
                            val currentWv = webView ?: return@postDelayed

                            var fallbackTriggered = false
                            fun triggerCanvasFallback() {
                                if (hasResumed || fallbackTriggered) return
                                fallbackTriggered = true
                                printWatchdogRunnable?.let { handler.removeCallbacks(it) }
                                renderWebViewWithPdfDocument(currentWv, outputFile, isLandscape, viewW) { ok ->
                                    safeResume(ok)
                                }
                            }

                            // If PrintDocumentAdapter stalls >5s on an OEM ROM, switch to PdfDocument fallback
                            val watchdog = Runnable { triggerCanvasFallback() }
                            printWatchdogRunnable = watchdog
                            handler.postDelayed(watchdog, 5000)

                            try {
                                val mediaSize = if (isSlideDeck) {
                                    val sw = viewW
                                    val sh = viewH
                                    val wMils = (sw * 1000 / 96).coerceIn(4000, 20000)
                                    val hMils = (sh * 1000 / 96).coerceIn(4000, 20000)
                                    PrintAttributes.MediaSize("PPT_SLIDE_CUSTOM", "Presentation Slide", wMils, hMils)
                                } else if (isLandscape) {
                                    PrintAttributes.MediaSize.ISO_A4.asLandscape()
                                } else {
                                    PrintAttributes.MediaSize.ISO_A4.asPortrait()
                                }

                                val attributes = PrintAttributes.Builder()
                                    .setMediaSize(mediaSize)
                                    .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                    .build()

                                val adapter = currentWv.createPrintDocumentAdapter("ConvertedDoc")
                                PdfPrintHelper.printAdapterToFile(
                                    adapter,
                                    attributes,
                                    outputFile,
                                    object : PdfPrintHelper.Callback {
                                        override fun onSuccess() {
                                            if (!fallbackTriggered) {
                                                safeResume(outputFile.exists() && outputFile.length() > 0)
                                            }
                                        }

                                        override fun onFailure() {
                                            triggerCanvasFallback()
                                        }
                                    }
                                )
                            } catch (t: Throwable) {
                                t.printStackTrace()
                                triggerCanvasFallback()
                            }
                        }, 350)
                    }
                }

                wv.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
            } catch (t: Throwable) {
                t.printStackTrace()
                safeResume(false)
            }
        }
    }

    /**
     * Pure-Android public SDK fallback renderer using android.graphics.pdf.PdfDocument.
     * Queries exact slide cards or clean element break offsets via JS so pages never slice mid-line.
     */
    private fun renderWebViewWithPdfDocument(
        webView: WebView,
        outputFile: File,
        isLandscape: Boolean,
        viewW: Int,
        onComplete: (Boolean) -> Unit
    ) {
        val js = """
            (function() {
                var slides = document.querySelectorAll('.slide-card');
                var docW = Math.max(document.documentElement.scrollWidth, document.body ? document.body.scrollWidth : 0, 1);
                var docH = Math.max(document.documentElement.scrollHeight, document.body ? document.body.scrollHeight : 0, 1);
                if (slides && slides.length > 0) {
                    var arr = [];
                    for (var i = 0; i < slides.length; i++) {
                        var r = slides[i].getBoundingClientRect();
                        arr.push([r.top + window.scrollY, r.height, r.width]);
                    }
                    return JSON.stringify({ mode: 'slides', docW: docW, docH: docH, rects: arr });
                } else {
                    var blocks = document.querySelectorAll('p, tr, h1, h2, h3, h4, h5, h6, li, img, .doc-block-break');
                    var breaks = [];
                    for (var j = 0; j < blocks.length; j++) {
                        var br = blocks[j].getBoundingClientRect();
                        var hasBreak = window.getComputedStyle(blocks[j]).pageBreakBefore === 'always' ||
                                       blocks[j].getAttribute('data-page-break') === '1';
                        breaks.push([br.top + window.scrollY, br.bottom + window.scrollY, hasBreak ? 1 : 0]);
                    }
                    return JSON.stringify({ mode: 'doc', docW: docW, docH: docH, blocks: breaks });
                }
            })();
        """.trimIndent()

        try {
            webView.evaluateJavascript(js) { rawJson ->
                try {
                    val clean = rawJson?.trim()?.let {
                        if (it.startsWith("\"") && it.endsWith("\"") && it.length >= 2) {
                            it.substring(1, it.length - 1)
                                .replace("\\\"", "\"")
                                .replace("\\\\", "\\")
                        } else it
                    }

                    val json = if (!clean.isNullOrBlank() && clean.startsWith("{")) {
                        org.json.JSONObject(clean)
                    } else null

                    val docW = (json?.optDouble("docW", viewW.toDouble()) ?: viewW.toDouble()).coerceAtLeast(1.0)
                    val docH = (json?.optDouble("docH", 1000.0) ?: 1000.0).coerceAtLeast(1.0)
                    val scaleRatio = viewW.toDouble() / docW
                    val totalViewH = ceil(docH * scaleRatio).toInt().coerceAtLeast(100)

                    webView.measure(
                        View.MeasureSpec.makeMeasureSpec(viewW, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(totalViewH, View.MeasureSpec.EXACTLY)
                    )
                    webView.layout(0, 0, viewW, totalViewH)

                    val pdfDocument = PdfDocument()
                    val mode = json?.optString("mode", "doc") ?: "doc"

                    if (mode == "slides") {
                        val rects: JSONArray? = json?.optJSONArray("rects")
                        if (rects != null && rects.length() > 0) {
                            for (i in 0 until rects.length()) {
                                val r = rects.getJSONArray(i)
                                val topPx = (r.getDouble(0) * scaleRatio).toFloat()
                                val heightPx = (r.getDouble(1) * scaleRatio).toFloat().coerceAtLeast(100f)
                                val widthPx = (r.optDouble(2, docW) * scaleRatio).toFloat().coerceAtLeast(100f)

                                // Accurate CSS px to PDF points conversion (72 pt / inch; 96 px / inch = 0.75 pt/px)
                                val pageWidthPt = kotlin.math.round((widthPx * 72.0 / 96.0)).toInt().coerceIn(300, 1400)
                                val pageHeightPt = kotlin.math.round((heightPx * 72.0 / 96.0)).toInt().coerceIn(200, 1000)

                                val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, i + 1).create()
                                val page = pdfDocument.startPage(pageInfo)
                                val canvas = page.canvas
                                canvas.drawColor(Color.WHITE)

                                val pdfScale = pageWidthPt.toFloat() / widthPx
                                canvas.save()
                                canvas.scale(pdfScale, pdfScale)
                                // Clip strictly to slide boundaries so top and bottom edges never bleed
                                canvas.clipRect(0f, 0f, widthPx, heightPx)
                                canvas.translate(0f, -topPx)
                                webView.draw(canvas)
                                canvas.restore()
                                pdfDocument.finishPage(page)
                            }
                        } else {
                            drawUniformPages(pdfDocument, webView, viewW, totalViewH, isLandscape)
                        }
                    } else {
                        val pageWidthPt = if (isLandscape) 842 else 595
                        val pageHeightPt = if (isLandscape) 595 else 842
                        val pageSliceH = viewW.toFloat() * (pageHeightPt.toFloat() / pageWidthPt.toFloat())
                        val blocks = json?.optJSONArray("blocks")

                        val pageStarts = computeCleanPageStarts(totalViewH.toFloat(), pageSliceH, blocks, scaleRatio)
                        val pdfScale = pageWidthPt.toFloat() / viewW.toFloat()

                        for (idx in pageStarts.indices) {
                            val startY = pageStarts[idx]
                            val endY = if (idx + 1 < pageStarts.size) pageStarts[idx + 1] else totalViewH.toFloat()
                            val sliceH = (endY - startY).coerceAtMost(pageSliceH)

                            val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, idx + 1).create()
                            val page = pdfDocument.startPage(pageInfo)
                            val canvas = page.canvas
                            canvas.drawColor(Color.WHITE)
                            canvas.save()
                            canvas.scale(pdfScale, pdfScale)
                            canvas.clipRect(0f, 0f, viewW.toFloat(), sliceH)
                            canvas.translate(0f, -startY)
                            webView.draw(canvas)
                            canvas.restore()
                            pdfDocument.finishPage(page)
                        }
                    }

                    outputFile.parentFile?.mkdirs()
                    FileOutputStream(outputFile).use { fos ->
                        pdfDocument.writeTo(fos)
                    }
                    pdfDocument.close()
                    onComplete(outputFile.exists() && outputFile.length() > 0)
                } catch (t: Throwable) {
                    t.printStackTrace()
                    onComplete(false)
                }
            }
        } catch (t: Throwable) {
            t.printStackTrace()
            onComplete(false)
        }
    }

    private fun drawUniformPages(
        pdfDocument: PdfDocument,
        webView: WebView,
        viewW: Int,
        totalViewH: Int,
        isLandscape: Boolean
    ) {
        val pageWidthPt = if (isLandscape) 842 else 595
        val pageHeightPt = if (isLandscape) 595 else 842
        val pageSliceH = viewW.toFloat() * (pageHeightPt.toFloat() / pageWidthPt.toFloat())
        val pdfScale = pageWidthPt.toFloat() / viewW.toFloat()

        var y = 0f
        var pageNum = 1
        while (y < totalViewH && pageNum <= 150) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum++).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.scale(pdfScale, pdfScale)
            canvas.clipRect(0f, 0f, viewW.toFloat(), pageSliceH)
            canvas.translate(0f, -y)
            webView.draw(canvas)
            canvas.restore()
            pdfDocument.finishPage(page)
            y += pageSliceH
        }
    }

    private fun computeCleanPageStarts(
        totalH: Float,
        pageSliceH: Float,
        blocks: JSONArray?,
        scaleRatio: Double
    ): List<Float> {
        val starts = mutableListOf(0f)
        if (blocks == null || blocks.length() == 0) {
            var y = pageSliceH
            while (y < totalH && starts.size < 150) {
                starts.add(y)
                y += pageSliceH
            }
            return starts
        }

        val blockList = ArrayList<Triple<Float, Float, Boolean>>(blocks.length())
        for (i in 0 until blocks.length()) {
            val b = blocks.getJSONArray(i)
            val top = (b.getDouble(0) * scaleRatio).toFloat()
            val bottom = (b.getDouble(1) * scaleRatio).toFloat()
            val isExplicitBreak = b.optInt(2, 0) == 1
            blockList.add(Triple(top, bottom, isExplicitBreak))
        }

        var currentStart = 0f
        while (currentStart + pageSliceH < totalH && starts.size < 150) {
            val pageEnd = currentStart + pageSliceH
            // First honor explicit page breaks on the current page
            val explicitBreak = blockList.firstOrNull { (top, _, isBreak) ->
                isBreak && top > currentStart + 20f && top < pageEnd
            }
            if (explicitBreak != null) {
                currentStart = explicitBreak.first
                starts.add(currentStart)
                continue
            }

            // Find a block straddling pageEnd; break right above it cleanly
            val straddling = blockList.lastOrNull { (top, bottom, _) ->
                top > currentStart + 40f && top < pageEnd && bottom > pageEnd
            }
            currentStart = straddling?.first ?: pageEnd
            starts.add(currentStart)
        }
        return starts
    }
}
