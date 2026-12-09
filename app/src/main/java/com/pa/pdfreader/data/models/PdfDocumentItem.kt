package com.pa.pdfreader.data.models

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DocumentType(val title: String, val extensionBadge: String) {
    ALL("All Docs", "ALL"),
    PDF("PDF", "PDF"),
    WORD("Word", "DOC"),
    EXCEL("Excel", "XLS"),
    PPT("PowerPoint", "PPT"),
    TEXT("Text", "TXT"),
    OTHER("Document", "DOC")
}

data class PdfDocumentItem(
    val id: Long = 0L,
    val displayName: String,
    val filePath: String,
    val contentUri: Uri? = null,
    val sizeBytes: Long = 0L,
    val formattedSize: String = "",
    val dateModified: Long = 0L,
    val isFavorite: Boolean = false
) {
    val formattedDate: String
        get() {
            if (dateModified <= 0) return ""
            val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
            return sdf.format(Date(dateModified))
        }

    val docType: DocumentType
        get() {
            val name = displayName.lowercase(Locale.ROOT)
            val path = filePath.lowercase(Locale.ROOT)
            return when {
                name.endsWith(".pdf") || path.endsWith(".pdf") -> DocumentType.PDF
                name.endsWith(".docx") || name.endsWith(".doc") || path.endsWith(".docx") || path.endsWith(".doc") -> DocumentType.WORD
                name.endsWith(".xlsx") || name.endsWith(".xls") || name.endsWith(".csv") || path.endsWith(".xlsx") || path.endsWith(".xls") || path.endsWith(".csv") -> DocumentType.EXCEL
                name.endsWith(".pptx") || name.endsWith(".ppt") || path.endsWith(".pptx") || path.endsWith(".ppt") -> DocumentType.PPT
                name.endsWith(".txt") || path.endsWith(".txt") -> DocumentType.TEXT
                else -> DocumentType.OTHER
            }
        }
}
