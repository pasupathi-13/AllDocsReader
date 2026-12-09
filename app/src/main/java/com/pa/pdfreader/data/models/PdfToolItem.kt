package com.pa.pdfreader.data.models

enum class ToolCategory(val title: String) {
    READER("PDF Reader"),
    MANAGEMENT("PDF Management"),
    CONVERSION("PDF Conversion"),
    SCANNER("Document Scanner"),
    PRODUCTIVITY("Editing & Productivity")
}

data class PdfToolItem(
    val id: String,
    val category: ToolCategory,
    val title: String,
    val description: String,
    val iconRes: Int,
    val badge: String? = null
)
