package com.pa.pdfreader.engine.productivity

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class PdfProductivityEngine(private val context: Context) {

    /**
     * Feature 28: Add Signature
     * Stamps a transparent signature bitmap onto a designated PDF page.
     */
    suspend fun addSignature(
        sourceFile: File,
        outputFile: File,
        signatureBitmap: Bitmap,
        targetPageNumber: Int, // 1-indexed
        posX: Float = 100f,
        posY: Float = 100f,
        width: Float = 200f,
        height: Float = 100f
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        var document: PDDocument? = null
        try {
            document = PDDocument.load(sourceFile)
            val pageIndex = (targetPageNumber - 1).coerceIn(0, document.numberOfPages - 1)
            val page = document.getPage(pageIndex)

            val pdImage = LosslessFactory.createFromImage(document, signatureBitmap)
            val contentStream = PDPageContentStream(
                document,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true
            )

            contentStream.drawImage(pdImage, posX, posY, width, height)
            contentStream.close()

            document.save(outputFile)
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { document?.close() } catch (e: Exception) {}
        }
    }

    /**
     * Stamps a freehand drawing annotation bitmap across the entire designated page.
     */
    suspend fun addDrawingAnnotation(
        sourceFile: File,
        outputFile: File,
        drawingBitmap: Bitmap,
        targetPageNumber: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        var document: PDDocument? = null
        try {
            document = PDDocument.load(sourceFile)
            val pageIndex = (targetPageNumber - 1).coerceIn(0, document.numberOfPages - 1)
            val page = document.getPage(pageIndex)

            val pdImage = LosslessFactory.createFromImage(document, drawingBitmap)
            val contentStream = PDPageContentStream(
                document,
                page,
                PDPageContentStream.AppendMode.APPEND,
                true,
                true
            )

            val pageWidth = page.mediaBox.width
            val pageHeight = page.mediaBox.height
            contentStream.drawImage(pdImage, 0f, 0f, pageWidth, pageHeight)
            contentStream.close()

            document.save(outputFile)
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { document?.close() } catch (e: Exception) {}
        }
    }

    /**
     * Feature 29: Add Watermark
     * Stamps diagonal text watermark across pages with custom opacity and font.
     */
    suspend fun addWatermark(
        sourceFile: File,
        outputFile: File,
        watermarkText: String,
        fontSize: Float = 48f,
        opacity: Float = 0.35f,
        rotationDegrees: Float = 45f
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || watermarkText.trim().isEmpty()) return@withContext false
        var document: PDDocument? = null
        try {
            document = PDDocument.load(sourceFile)
            val font = PDType1Font.HELVETICA_BOLD

            val graphicsState = PDExtendedGraphicsState().apply {
                nonStrokingAlphaConstant = opacity
            }

            for (page in document.pages) {
                val mediaBox = page.mediaBox
                val contentStream = PDPageContentStream(
                    document,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                )

                contentStream.setGraphicsStateParameters(graphicsState)
                contentStream.setNonStrokingColor(0.5f, 0.5f, 0.5f) // Subtle grey
                contentStream.beginText()
                contentStream.setFont(font, fontSize)

                // Center position calculation
                val textWidth = (font.getStringWidth(watermarkText) / 1000f) * fontSize
                val centerX = (mediaBox.width - textWidth) / 2f
                val centerY = mediaBox.height / 2f

                val matrix = Matrix.getRotateInstance(Math.toRadians(rotationDegrees.toDouble()), centerX, centerY)
                contentStream.setTextMatrix(matrix)
                contentStream.showText(watermarkText)
                contentStream.endText()
                contentStream.close()
            }

            document.save(outputFile)
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { document?.close() } catch (e: Exception) {}
        }
    }

    /**
     * Feature 30: Add Page Numbers
     * Stamps "Page X of Y" or "X" at bottom center of each page.
     */
    suspend fun addPageNumbers(
        sourceFile: File,
        outputFile: File,
        prefix: String = "Page "
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext false
        var document: PDDocument? = null
        try {
            document = PDDocument.load(sourceFile)
            val font = PDType1Font.HELVETICA
            val fontSize = 10f
            val totalPages = document.numberOfPages

            for (i in 0 until totalPages) {
                val page = document.getPage(i)
                val mediaBox = page.mediaBox
                val pageText = "$prefix${i + 1} of $totalPages"
                val textWidth = (font.getStringWidth(pageText) / 1000f) * fontSize

                val contentStream = PDPageContentStream(
                    document,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                )

                contentStream.beginText()
                contentStream.setFont(font, fontSize)
                contentStream.setNonStrokingColor(0.3f, 0.3f, 0.3f)

                // Centered at bottom with 25pt margin
                val x = (mediaBox.width - textWidth) / 2f
                val y = 25f
                contentStream.newLineAtOffset(x, y)
                contentStream.showText(pageText)
                contentStream.endText()
                contentStream.close()
            }

            document.save(outputFile)
            outputFile.exists() && outputFile.length() > 0
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { document?.close() } catch (e: Exception) {}
        }
    }

    /**
     * Feature 33: Extract Images
     * Extracts all embedded images from the PDF and writes them to the output directory.
     */
    suspend fun extractImages(
        sourceFile: File,
        outputDir: File
    ): List<File> = withContext(Dispatchers.IO) {
        val extractedFiles = mutableListOf<File>()
        if (!sourceFile.exists()) return@withContext extractedFiles
        if (!outputDir.exists()) outputDir.mkdirs()

        var document: PDDocument? = null
        try {
            document = PDDocument.load(sourceFile)
            var imageCount = 1

            for ((pageIndex, page) in document.pages.withIndex()) {
                val resources = page.resources ?: continue
                val xObjects = resources.xObjectNames ?: continue

                for (name in xObjects) {
                    if (resources.isImageXObject(name)) {
                        val imageXObject = resources.getXObject(name) as? PDImageXObject ?: continue
                        val bmp = imageXObject.image ?: continue

                        val imgFile = File(outputDir, "${sourceFile.nameWithoutExtension}_img_${pageIndex + 1}_$imageCount.jpg")
                        FileOutputStream(imgFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        if (imgFile.exists()) {
                            extractedFiles.add(imgFile)
                            imageCount++
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try { document?.close() } catch (e: Exception) {}
        }
        return@withContext extractedFiles
    }
}
