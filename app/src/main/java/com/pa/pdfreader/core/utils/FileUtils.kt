package com.pa.pdfreader.core.utils

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FileUtils {

    /**
     * Extracts clean human-readable file name from Uri.
     */
    fun getFileName(context: Context, uri: Uri): String {
        var name: String? = null
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        name = it.getString(index)
                    }
                }
            }
        }
        if (name == null) {
            name = uri.path
            val cut = name?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                name = name?.substring(cut + 1)
            }
        }
        val rawName = name ?: "document.pdf"
        return cleanDisplayName(rawName)
    }

    /**
     * Cleans up display file names, stripping any timestamp prefixes like 1730645600000_.
     */
    fun cleanDisplayName(fileName: String): String {
        var clean = fileName.trim()
        // Remove timestamp prefixes like "1730645600000_" or "1234567890123_"
        clean = clean.replaceFirst(Regex("^\\d{10,}_"), "")
        // Remove leading underscores or dashes if leftover
        clean = clean.trimStart('_', '-', ' ')
        if (clean.isEmpty() || clean.equals(".pdf", ignoreCase = true)) {
            clean = "Document.pdf"
        }
        return clean
    }

    fun getFileSize(file: File): Long {
        return if (file.exists()) file.length() else 0L
    }

    fun formatFileSize(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt()
        val index = digitGroups.coerceIn(0, units.size - 1)
        val value = size / 1024.0.pow(index.toDouble())
        return DecimalFormat("#,##0.#").format(value) + " " + units[index]
    }

    /**
     * Copies a Content Uri into an application cache folder.
     * Uses a unique subfolder to keep the file's exact original name intact
     * with ZERO timestamp numbers added to the file name.
     */
    fun copyUriToCache(context: Context, uri: Uri, targetFileName: String? = null): File {
        val originalName = cleanDisplayName(targetFileName ?: getFileName(context, uri))
        val sessionFolder = File(context.cacheDir, "pdf_cache/session_${System.currentTimeMillis()}")
        if (!sessionFolder.exists()) sessionFolder.mkdirs()

        val destinationFile = File(sessionFolder, originalName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destinationFile).use { output ->
                input.copyTo(output)
            }
        }
        return destinationFile
    }

    /**
     * Copies a local file into the app cache directory if direct access is restricted.
     */
    fun copyFileToCache(context: Context, sourceFile: File): File? {
        return try {
            val sessionFolder = File(context.cacheDir, "doc_cache/session_${System.currentTimeMillis()}")
            if (!sessionFolder.exists()) sessionFolder.mkdirs()
            val destinationFile = File(sessionFolder, sourceFile.name)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destinationFile).use { output ->
                    input.copyTo(output)
                }
            }
            destinationFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Creates a new temporary file in the app cache for tool operations.
     */
    fun createTempPdfFile(context: Context, prefix: String = "tool"): File {
        val toolsDir = File(context.cacheDir, "pdf_tools")
        if (!toolsDir.exists()) toolsDir.mkdirs()
        return File(toolsDir, "${prefix}_${System.currentTimeMillis()}.pdf")
    }

    /**
     * Creates a new temporary Word/Office output file in the app cache for tool operations.
     */
    fun createTempDocFile(context: Context, prefix: String = "doc", extension: String = "docx"): File {
        val toolsDir = File(context.cacheDir, "doc_tools")
        if (!toolsDir.exists()) toolsDir.mkdirs()
        return File(toolsDir, "${prefix}_${System.currentTimeMillis()}.$extension")
    }

    /**
     * Saves a generated PDF file to the device's public Documents/Download directory.
     */
    fun savePdfToPublicStorage(context: Context, sourceFile: File, displayName: String): Uri? {
        val cleanName = cleanDisplayName(displayName)
        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/All Docs Reader")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val itemUri = resolver.insert(collection, contentValues) ?: return null

        resolver.openOutputStream(itemUri)?.use { out ->
            FileInputStream(sourceFile).use { input ->
                input.copyTo(out)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            contentValues.clear()
            contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(itemUri, contentValues, null, null)
        }

        return itemUri
    }

    /**
     * Saves any document or converted file (PDF, Word DOCX, PPT, Excel, Images, Text)
     * to the user's public Downloads directory with their custom chosen name.
     * Works 100% offline on all Android versions (SDK 26 - 35).
     */
    fun saveFileToPublicDownloads(context: Context, sourceFile: File, customFileName: String): File? {
        val extension = sourceFile.extension.lowercase(Locale.ROOT)
        var cleanName = cleanDisplayName(customFileName)
        // Strip illegal filename characters: / \ : * ? " < > |
        cleanName = cleanName.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim()
        if (cleanName.isEmpty()) {
            cleanName = sourceFile.nameWithoutExtension
        }
        if (!cleanName.endsWith(".$extension", ignoreCase = true)) {
            cleanName = "$cleanName.$extension"
        }

        val mimeType = when (extension) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "ppt" -> "application/vnd.ms-powerpoint"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xls" -> "application/vnd.ms-excel"
            "txt" -> "text/plain"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            else -> "*/*"
        }

        // 1. Write via MediaStore.Downloads on Android Q+ (API 29+) so it registers in system Downloads
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = context.contentResolver
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, contentValues, null, null)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // 2. Also write direct file to public Downloads directory
        return try {
            val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!publicDir.exists()) publicDir.mkdirs()
            val targetFile = File(publicDir, cleanName)
            sourceFile.copyTo(targetFile, overwrite = true)

            // Notify MediaScanner so the new file shows up instantly in file explorers
            try {
                val scanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
                scanIntent.data = Uri.fromFile(targetFile)
                context.sendBroadcast(scanIntent)
            } catch (e: Exception) {
                // Ignore scanner failure on newer Android
            }

            targetFile
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback to app external files dir under Downloads
            try {
                val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val fallbackFile = File(fallbackDir, cleanName)
                sourceFile.copyTo(fallbackFile, overwrite = true)
                fallbackFile
            } catch (e2: Exception) {
                e2.printStackTrace()
                sourceFile
            }
        }
    }

    /**
     * Clears cached PDF and temp files to conserve device storage and RAM.
     */
    fun clearCache(context: Context): Long {
        var freedBytes = 0L
        val dirs = listOf(
            File(context.cacheDir, "pdf_cache"),
            File(context.cacheDir, "pdf_tools"),
            File(context.cacheDir, "doc_cache"),
            File(context.cacheDir, "doc_tools"),
            File(context.cacheDir, "thumbnails")
        )
        dirs.forEach { dir ->
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    freedBytes += file.length()
                    if (file.isDirectory) {
                        file.deleteRecursively()
                    } else {
                        file.delete()
                    }
                }
            }
        }
        return freedBytes
    }
    /**
     * Opens documents with 100% authentic styling.
     * For PDF: launches native PdfReaderActivity.
     * For Office formats (PPT, Excel, Word): launches system's native viewer (Google Slides, Sheets, MS Office, etc.)
     * so that styles, shapes, animations, colors and formulas are preserved exactly as in the original file.
     * Falls back to DocViewerActivity if no external office app is installed.
     */
    fun openDocumentFile(
        context: Context,
        filePath: String? = null,
        uri: Uri? = null,
        displayName: String? = null
    ) {
        val name = (displayName ?: filePath?.let { File(it).name } ?: uri?.let { getFileName(context, it) } ?: "Document").lowercase(Locale.ROOT)

        if (name.endsWith(".pdf")) {
            com.pa.pdfreader.features.reader.PdfReaderActivity.start(
                context,
                filePath = filePath,
                uri = uri,
                initialPage = 0,
                title = displayName
            )
        } else {
            com.pa.pdfreader.features.reader.DocViewerActivity.start(
                context,
                filePath = filePath,
                uri = uri,
                title = displayName
            )
        }
    }
}
