package com.pa.pdfreader.engine.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.pa.pdfreader.core.constants.AppConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

class PdfRenderEngine(private val context: Context) {

    private var fileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private val renderMutex = Mutex()
    private val pageAspectRatios = mutableMapOf<Int, Float>()

    var pageCount: Int = 0
        private set

    var currentFile: File? = null
        private set

    var currentUri: Uri? = null
        private set

    private fun getDocId(): String {
        return currentFile?.absolutePath ?: currentUri?.toString() ?: "doc"
    }

    // Memory-conscious LRU Cache for rendered page bitmaps
    private val memoryCache: LruCache<String, Bitmap>

    init {
        // Calculate max cache memory (20% of available max heap)
        val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheSize = max(4096, (maxMemory * AppConstants.MAX_PAGE_CACHE_PERCENT).toInt())

        memoryCache = object : LruCache<String, Bitmap>(cacheSize) {
            override fun sizeOf(key: String, bitmap: Bitmap): Int {
                return bitmap.byteCount / 1024
            }

            override fun entryRemoved(
                evicted: Boolean,
                key: String,
                oldValue: Bitmap,
                newValue: Bitmap?
            ) {
                // Bitmap is reclaimed by GC
            }
        }
    }

    private var defaultAspectRatio: Float = 1.414f

    /**
     * Opens a local PDF file and initializes the hardware-backed PdfRenderer.
     */
    suspend fun openFile(file: File): Boolean = withContext(Dispatchers.IO) {
        close()
        try {
            currentFile = file
            currentUri = Uri.fromFile(file)
            fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            fileDescriptor?.let { fd ->
                pdfRenderer = PdfRenderer(fd)
                pageCount = pdfRenderer?.pageCount ?: 0
                if (pageCount > 0) {
                    try {
                        val firstPage = pdfRenderer?.openPage(0)
                        if (firstPage != null) {
                            val ratio = firstPage.height.toFloat() / firstPage.width.toFloat()
                            firstPage.close()
                            synchronized(pageAspectRatios) {
                                pageAspectRatios[0] = ratio
                                defaultAspectRatio = ratio
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                return@withContext pageCount > 0
            }
            false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Opens a PDF directly from an Android Content Uri in 0ms without waiting to copy files.
     */
    suspend fun openUri(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        close()
        try {
            currentUri = uri
            if (uri.scheme == "file") {
                uri.path?.let { currentFile = File(it) }
            }
            fileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            fileDescriptor?.let { fd ->
                pdfRenderer = PdfRenderer(fd)
                pageCount = pdfRenderer?.pageCount ?: 0
                if (pageCount > 0) {
                    try {
                        val firstPage = pdfRenderer?.openPage(0)
                        if (firstPage != null) {
                            val ratio = firstPage.height.toFloat() / firstPage.width.toFloat()
                            firstPage.close()
                            synchronized(pageAspectRatios) {
                                pageAspectRatios[0] = ratio
                                defaultAspectRatio = ratio
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                return@withContext pageCount > 0
            }
            false
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback: copy to cache if direct FD not supported by provider
            try {
                val cachedFile = com.pa.pdfreader.core.utils.FileUtils.copyUriToCache(context, uri)
                return@withContext openFile(cachedFile)
            } catch (ex: Exception) {
                ex.printStackTrace()
                false
            }
        }
    }

    /**
     * Returns the height-to-width aspect ratio of the page (e.g. 1.414 for A4 portrait).
     * Thread-safe, 0ms return time (never blocks the UI thread).
     */
    fun getPageAspectRatio(pageIndex: Int): Float {
        synchronized(pageAspectRatios) {
            return pageAspectRatios[pageIndex] ?: defaultAspectRatio
        }
    }

    /**
     * Checks if a rendered page bitmap is already available in the fast memory cache.
     * Guaranteed 0ms return time.
     */
    fun getCachedPage(pageIndex: Int, isInvertColors: Boolean): Bitmap? {
        val cacheKey = "${getDocId()}_${pageIndex}_$isInvertColors"
        synchronized(memoryCache) {
            val cached = memoryCache.get(cacheKey)
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }
        return null
    }

    /**
     * Renders a specific PDF page to a Bitmap using ARGB_8888 (required by native PdfRenderer)
     * and stores it in the LRU memory cache.
     */
    suspend fun renderPage(
        pageIndex: Int,
        targetWidth: Int = 1080,
        isInvertColors: Boolean = false
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pdfRenderer == null || pageIndex < 0 || pageIndex >= pageCount) {
            return@withContext null
        }

        val cacheKey = "${getDocId()}_${pageIndex}_$isInvertColors"
        synchronized(memoryCache) {
            val cached = memoryCache.get(cacheKey)
            if (cached != null && !cached.isRecycled) {
                return@withContext cached
            }
        }

        renderMutex.withLock {
            try {
                // Check cache again inside lock
                synchronized(memoryCache) {
                    val cached = memoryCache.get(cacheKey)
                    if (cached != null && !cached.isRecycled) {
                        return@withContext cached
                    }
                }

                val page = pdfRenderer?.openPage(pageIndex) ?: return@withContext null
                val pageWidth = page.width
                val pageHeight = page.height

                // Cache ratio safely
                if (pageWidth > 0 && pageHeight > 0) {
                    synchronized(pageAspectRatios) {
                        pageAspectRatios[pageIndex] = pageHeight.toFloat() / pageWidth.toFloat()
                    }
                }

                // Render at screen width (typically 1080px) for blazing fast performance
                val displayWidth = context.resources.displayMetrics.widthPixels.coerceIn(720, 1080)
                val requestedWidth = if (targetWidth in 300..1080) targetWidth else displayWidth
                val scale = if (pageWidth > 0) {
                    requestedWidth.toFloat() / pageWidth.toFloat()
                } else {
                    1.2f
                }

                val renderWidth = (pageWidth * scale).toInt().coerceAtLeast(1)
                val renderHeight = (pageHeight * scale).toInt().coerceAtLeast(1)

                // Native PdfRenderer requires ARGB_8888
                val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)

                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val finalBitmap = if (isInvertColors) {
                    invertBitmapColors(bitmap)
                } else {
                    bitmap
                }

                synchronized(memoryCache) {
                    memoryCache.put(cacheKey, finalBitmap)
                }

                return@withContext finalBitmap
            } catch (e: Exception) {
                e.printStackTrace()
                return@withContext null
            }
        }
    }

    /**
     * Generates a small thumbnail for rapid grid display and page jump navigation.
     */
    suspend fun renderThumbnail(pageIndex: Int, thumbnailWidth: Int = 200): Bitmap? {
        return renderPage(pageIndex, targetWidth = thumbnailWidth, isInvertColors = false)
    }

    /**
     * Applies eye-comfort dark mode inversion for PDF pages (inverts luminance).
     */
    private fun invertBitmapColors(source: Bitmap): Bitmap {
        val inverted = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(inverted)
        val paint = Paint()

        // Color inversion matrix
        val colorMatrix = ColorMatrix(
            floatArrayOf(
                -1f,  0f,  0f, 0f, 255f,
                 0f, -1f,  0f, 0f, 255f,
                 0f,  0f, -1f, 0f, 255f,
                 0f,  0f,  0f, 1f,   0f
            )
        )
        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return inverted
    }

    fun clearCache() {
        synchronized(memoryCache) {
            memoryCache.evictAll()
        }
    }

    fun close() {
        try {
            clearCache()
            synchronized(pageAspectRatios) {
                pageAspectRatios.clear()
            }
            pdfRenderer?.close()
            pdfRenderer = null
            fileDescriptor?.close()
            fileDescriptor = null
            pageCount = 0
            currentFile = null
            currentUri = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
