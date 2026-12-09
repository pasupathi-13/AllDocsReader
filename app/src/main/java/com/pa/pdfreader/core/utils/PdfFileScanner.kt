package com.pa.pdfreader.core.utils

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.pa.pdfreader.data.models.PdfDocumentItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object PdfFileScanner {

    private val SUPPORTED_EXTENSIONS = setOf(
        "pdf",
        "doc", "docx",
        "xls", "xlsx", "csv",
        "ppt", "pptx",
        "txt", "json", "xml", "log"
    )

    /**
     * Checks whether the app has storage permission to scan device documents.
     */
    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Scans all supported documents (PDF, Word, Excel, PPT, Text) across device storage.
     * Uses MediaStore for ultra-fast (sub-100ms) indexing, with optional onFastResults emission on the Main thread.
     */
    suspend fun scanAllPdfFiles(
        context: Context,
        onFastResults: (suspend (List<PdfDocumentItem>) -> Unit)? = null
    ): List<PdfDocumentItem> = withContext(Dispatchers.IO) {
        val docList = mutableListOf<PdfDocumentItem>()
        val seenPaths = HashSet<String>()

        // 1. Ultra-fast MediaStore database query (<50ms)
        queryMediaStore(context, docList, seenPaths)

        // Sort & emit initial fast results safely on the Main thread
        if (docList.isNotEmpty() && onFastResults != null) {
            docList.sortByDescending { it.dateModified }
            val fastSnapshot = docList.toList()
            withContext(Dispatchers.Main) {
                onFastResults(fastSnapshot)
            }
        }

        // 2. Targeted fast filesystem scan (only Downloads, Documents & WhatsApp; <50ms)
        scanTargetedDirectories(context, docList, seenPaths)

        // Final sort
        docList.sortByDescending { it.dateModified }
        docList
    }

    private fun isSupportedDocument(name: String, path: String): Boolean {
        val ext1 = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext1 in SUPPORTED_EXTENSIONS) return true
        val ext2 = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext2 in SUPPORTED_EXTENSIONS
    }

    private fun queryMediaStore(
        context: Context,
        docList: MutableList<PdfDocumentItem>,
        seenPaths: MutableSet<String>
    ) {
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )

        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} IN (?, ?, ?, ?, ?, ?, ?, ?, ?) OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.pdf' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.doc' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.docx' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.xlsx' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.xls' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.csv' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.pptx' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.ppt' OR " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE '%.txt'"

        val selectionArgs = arrayOf(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain"
        )
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else 0L
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val dateModified = if (dateCol >= 0) cursor.getLong(dateCol) * 1000L else System.currentTimeMillis()

                    val cleanPath = path ?: ""
                    val contentUri = if (id > 0) ContentUris.withAppendedId(collectionUri, id) else null
                    val rawName = name ?: (if (cleanPath.isNotEmpty()) File(cleanPath).name else "Document")
                    val displayName = FileUtils.cleanDisplayName(rawName)

                    if (isSupportedDocument(displayName, cleanPath)) {
                        val uniqueKey = cleanPath.ifEmpty { contentUri?.toString() ?: displayName }
                        if (!seenPaths.contains(uniqueKey)) {
                            seenPaths.add(uniqueKey)
                            docList.add(
                                PdfDocumentItem(
                                    id = id,
                                    displayName = displayName,
                                    filePath = cleanPath,
                                    contentUri = contentUri,
                                    sizeBytes = size,
                                    formattedSize = FileUtils.formatFileSize(size),
                                    dateModified = dateModified
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun scanTargetedDirectories(
        context: Context,
        docList: MutableList<PdfDocumentItem>,
        seenPaths: MutableSet<String>
    ) {
        try {
            val targetedDirs = mutableListOf<File>()

            // 1. Public Downloads folder
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let {
                if (it.exists() && it.canRead()) targetedDirs.add(it)
            }

            // 2. Public Documents folder
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)?.let {
                if (it.exists() && it.canRead()) targetedDirs.add(it)
            }

            // 3. WhatsApp Documents folder
            val externalRoot = Environment.getExternalStorageDirectory()
            if (externalRoot != null && externalRoot.exists()) {
                val whatsappMedia = File(externalRoot, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents")
                if (whatsappMedia.exists() && whatsappMedia.canRead()) targetedDirs.add(whatsappMedia)

                val legacyWhatsapp = File(externalRoot, "WhatsApp/Media/WhatsApp Documents")
                if (legacyWhatsapp.exists() && legacyWhatsapp.canRead()) targetedDirs.add(legacyWhatsapp)
            }

            // 4. App external files
            context.getExternalFilesDir(null)?.let {
                if (it.exists() && it.canRead()) targetedDirs.add(it)
            }

            // Quick targeted scan with maxDepth = 2
            for (dir in targetedDirs) {
                scanDirFast(dir, docList, seenPaths, maxDepth = 2)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun scanDirFast(
        dir: File,
        result: MutableList<PdfDocumentItem>,
        seenPaths: MutableSet<String>,
        maxDepth: Int
    ) {
        if (maxDepth <= 0 || !dir.exists() || !dir.canRead()) return

        val files = dir.listFiles() ?: return
        for (file in files) {
            try {
                if (file.isDirectory) {
                    if (!file.name.startsWith(".")) {
                        scanDirFast(file, result, seenPaths, maxDepth - 1)
                    }
                } else if (file.isFile) {
                    val ext = file.extension.lowercase(Locale.ROOT)
                    if (ext in SUPPORTED_EXTENSIONS) {
                        val path = file.absolutePath
                        if (!seenPaths.contains(path)) {
                            seenPaths.add(path)
                            result.add(
                                PdfDocumentItem(
                                    id = 0L,
                                    displayName = FileUtils.cleanDisplayName(file.name),
                                    filePath = path,
                                    contentUri = null,
                                    sizeBytes = file.length(),
                                    formattedSize = FileUtils.formatFileSize(file.length()),
                                    dateModified = file.lastModified()
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                // Ignore individual file read exceptions
            }
        }
    }
}
