package com.pa.pdfreader.engine.conversion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class PdfConversionEngine(private val context: Context) {

    // Standard A4 dimensions in PDF points (72 points per inch)
    companion object {
        const val A4_WIDTH = 595
        const val A4_HEIGHT = 842
    }

    /**
     * Feature 16: Image to PDF
     * Converts a list of image files (JPG, PNG, JPEG, WEBP) into a single PDF document.
     */
    suspend fun imagesToPdf(
        imageFiles: List<File>,
        outputFile: File,
        fitToA4: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (imageFiles.isEmpty()) return@withContext false
        val document = PdfDocument()

        try {
            imageFiles.forEachIndexed { index, imgFile ->
                if (!imgFile.exists()) return@forEachIndexed

                // Decode bitmap bounds first to avoid OOM
                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeFile(imgFile.absolutePath, options)
                val imgWidth = options.outWidth
                val imgHeight = options.outHeight

                if (imgWidth <= 0 || imgHeight <= 0) return@forEachIndexed

                // Determine target page dimensions
                val (pageWidth, pageHeight) = if (fitToA4) {
                    Pair(A4_WIDTH, A4_HEIGHT)
                } else {
                    Pair(imgWidth, imgHeight)
                }

                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                // Fill white background
                canvas.drawColor(Color.WHITE)

                // Decode actual bitmap with downsampling if image is very large
                val sampleOptions = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(imgWidth, imgHeight, pageWidth * 2, pageHeight * 2)
                }
                val bitmap = BitmapFactory.decodeFile(imgFile.absolutePath, sampleOptions)

                if (bitmap != null) {
                    if (fitToA4) {
                        // Calculate aspect-ratio fit inside A4 margins (20pt margin)
                        val margin = 20f
                        val availW = pageWidth - (margin * 2)
                        val availH = pageHeight - (margin * 2)
                        val scale = minOf(availW / bitmap.width, availH / bitmap.height)
                        val drawW = bitmap.width * scale
                        val drawH = bitmap.height * scale
                        val left = margin + (availW - drawW) / 2f
                        val top = margin + (availH - drawH) / 2f

                        val destRect = Rect(left.toInt(), top.toInt(), (left + drawW).toInt(), (top + drawH).toInt())
                        canvas.drawBitmap(bitmap, null, destRect, null)
                    } else {
                        canvas.drawBitmap(bitmap, 0f, 0f, null)
                    }
                    bitmap.recycle()
                }

                document.finishPage(page)
            }

            FileOutputStream(outputFile).use { out ->
                document.writeTo(out)
            }
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            document.close()
        }
    }

    /**
     * Feature 17: PDF to Images
     * Renders each page of a PDF document to a JPEG or PNG file.
     */
    suspend fun pdfToImages(
        pdfFile: File,
        outputDir: File,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        quality: Int = 90
    ): List<File> = withContext(Dispatchers.IO) {
        val resultImages = mutableListOf<File>()
        if (!pdfFile.exists()) return@withContext resultImages
        if (!outputDir.exists()) outputDir.mkdirs()

        var fd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            fd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(fd)

            val extension = if (format == Bitmap.CompressFormat.PNG) "png" else "jpg"

            for (i in 0 until renderer.pageCount) {
                val page = renderer.openPage(i)
                val width = (page.width * 1.5f).toInt()
                val height = (page.height * 1.5f).toInt()

                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val imageFile = File(outputDir, "${pdfFile.nameWithoutExtension}_page_${i + 1}.$extension")
                FileOutputStream(imageFile).use { out ->
                    bitmap.compress(format, quality, out)
                }
                bitmap.recycle()

                if (imageFile.exists()) {
                    resultImages.add(imageFile)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try { renderer?.close() } catch (e: Exception) {}
            try { fd?.close() } catch (e: Exception) {}
        }
        return@withContext resultImages
    }

    /**
     * Feature 21: Text to PDF
     * Converts plain text into formatted A4 pages with line wrapping and margins.
     */
    suspend fun textToPdf(
        text: String,
        outputFile: File,
        fontSizeSp: Float = 12f
    ): Boolean = withContext(Dispatchers.IO) {
        if (text.isEmpty()) return@withContext false
        val document = PdfDocument()

        try {
            val margin = 36f // 0.5 inch margin
            val contentWidth = (A4_WIDTH - (margin * 2)).toInt()
            val contentHeight = (A4_HEIGHT - (margin * 2)).toInt()

            val textPaint = TextPaint().apply {
                color = Color.BLACK
                textSize = fontSizeSp
                isAntiAlias = true
            }

            val staticLayout = StaticLayout.Builder
                .obtain(text, 0, text.length, textPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .setIncludePad(true)
                .build()

            val totalHeight = staticLayout.height
            var pageIndex = 1
            var yOffset = 0

            while (yOffset < totalHeight) {
                val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageIndex).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                canvas.save()
                canvas.translate(margin, margin - yOffset)
                staticLayout.draw(canvas)
                canvas.restore()

                // Draw simple footer page number
                val footerPaint = Paint().apply {
                    color = Color.DKGRAY
                    textSize = 10f
                    isAntiAlias = true
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText(
                    "Page $pageIndex",
                    A4_WIDTH - margin,
                    A4_HEIGHT - (margin / 2f),
                    footerPaint
                )

                document.finishPage(page)
                pageIndex++
                yOffset += contentHeight
            }

            FileOutputStream(outputFile).use { out ->
                document.writeTo(out)
            }
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            document.close()
        }
    }

    /**
     * Feature 22: PDF to Text
     * Extracts all selectable text from the PDF document.
     */
    suspend fun pdfToText(pdfFile: File): String = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext ""
        var doc: PDDocument? = null
        try {
            doc = PDDocument.load(pdfFile)
            val stripper = PDFTextStripper()
            stripper.getText(doc)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        } finally {
            try { doc?.close() } catch (e: Exception) {}
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}
