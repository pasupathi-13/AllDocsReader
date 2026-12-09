package com.pa.pdfreader.data.models

import com.pa.pdfreader.R

object PdfToolsRegistry {

    const val TOOL_OPEN_PDF = "tool_open_pdf"
    const val TOOL_MERGE = "tool_merge"
    const val TOOL_SPLIT = "tool_split"
    const val TOOL_COMPRESS = "tool_compress"
    const val TOOL_ORGANIZE = "tool_organize"
    const val TOOL_ROTATE = "tool_rotate"
    const val TOOL_DELETE_PAGES = "tool_delete_pages"
    const val TOOL_PROTECT = "tool_protect"

    const val TOOL_IMAGE_TO_PDF = "tool_image_to_pdf"
    const val TOOL_PDF_TO_IMAGE = "tool_pdf_to_image"
    const val TOOL_TEXT_TO_PDF = "tool_text_to_pdf"
    const val TOOL_PDF_TO_TEXT = "tool_pdf_to_text"
    const val TOOL_WORD_TO_PDF = "tool_word_to_pdf"
    const val TOOL_PDF_TO_WORD = "tool_pdf_to_word"
    const val TOOL_PPT_TO_WORD = "tool_ppt_to_word"
    const val TOOL_EXCEL_TO_PDF = "tool_excel_to_pdf"
    const val TOOL_PPT_TO_PDF = "tool_ppt_to_pdf"

    const val TOOL_SCANNER = "tool_scanner"

    const val TOOL_SIGNATURE = "tool_signature"
    const val TOOL_SIGN = TOOL_SIGNATURE
    const val TOOL_WATERMARK = "tool_watermark"
    const val TOOL_PAGE_NUMBERS = "tool_page_numbers"
    const val TOOL_EXTRACT_IMAGES = "tool_extract_images"
    const val TOOL_ANNOTATIONS = "tool_annotations"

    val allTools: List<PdfToolItem> = listOf(
        // PDF Management
        PdfToolItem(
            id = TOOL_MERGE,
            category = ToolCategory.MANAGEMENT,
            title = "Merge PDF",
            description = "Combine multiple PDF documents into one single file",
            iconRes = R.drawable.ic_tool_merge_color,
            badge = "Popular"
        ),
        PdfToolItem(
            id = TOOL_SPLIT,
            category = ToolCategory.MANAGEMENT,
            title = "Split PDF",
            description = "Extract pages or split into separate documents",
            iconRes = R.drawable.ic_tool_split_color
        ),
        PdfToolItem(
            id = TOOL_COMPRESS,
            category = ToolCategory.MANAGEMENT,
            title = "Compress PDF",
            description = "Reduce document file size with optimized compression",
            iconRes = R.drawable.ic_tool_compress_color,
            badge = "Fast"
        ),
        PdfToolItem(
            id = TOOL_ORGANIZE,
            category = ToolCategory.MANAGEMENT,
            title = "Organize Pages",
            description = "Rearrange and reorder page positions with drag & drop",
            iconRes = R.drawable.ic_toc
        ),
        PdfToolItem(
            id = TOOL_ROTATE,
            category = ToolCategory.MANAGEMENT,
            title = "Rotate Pages",
            description = "Rotate portrait or landscape pages by 90°, 180°, 270°",
            iconRes = R.drawable.ic_history
        ),
        PdfToolItem(
            id = TOOL_DELETE_PAGES,
            category = ToolCategory.MANAGEMENT,
            title = "Delete Pages",
            description = "Select and remove unwanted pages from any PDF",
            iconRes = R.drawable.ic_delete
        ),
        PdfToolItem(
            id = TOOL_PROTECT,
            category = ToolCategory.MANAGEMENT,
            title = "Protect PDF",
            description = "Encrypt with secure user passwords",
            iconRes = R.drawable.ic_tool_protect_color
        ),

        // PDF Conversion
        PdfToolItem(
            id = TOOL_IMAGE_TO_PDF,
            category = ToolCategory.CONVERSION,
            title = "Image to PDF",
            description = "Convert JPG, PNG and JPEG photos to clean PDF",
            iconRes = R.drawable.ic_tool_image_color,
            badge = "Popular"
        ),
        PdfToolItem(
            id = TOOL_PDF_TO_IMAGE,
            category = ToolCategory.CONVERSION,
            title = "PDF to Image",
            description = "Extract high-resolution image files from PDF pages",
            iconRes = R.drawable.ic_tool_image_color
        ),
        PdfToolItem(
            id = TOOL_TEXT_TO_PDF,
            category = ToolCategory.CONVERSION,
            title = "Text to PDF",
            description = "Convert raw text files and notes to formatted PDF",
            iconRes = R.drawable.ic_pdf
        ),
        PdfToolItem(
            id = TOOL_PDF_TO_TEXT,
            category = ToolCategory.CONVERSION,
            title = "PDF to Text",
            description = "Extract selectable plain text from document",
            iconRes = R.drawable.ic_search
        ),
        PdfToolItem(
            id = TOOL_WORD_TO_PDF,
            category = ToolCategory.CONVERSION,
            title = "Word to PDF",
            description = "Convert DOC & DOCX to clean PDF 100% offline",
            iconRes = R.drawable.ic_doc_word,
            badge = "Offline"
        ),
        PdfToolItem(
            id = TOOL_PDF_TO_WORD,
            category = ToolCategory.CONVERSION,
            title = "PDF to Word",
            description = "Convert PDF to editable Word DOCX offline",
            iconRes = R.drawable.ic_doc_word,
            badge = "Offline"
        ),
        PdfToolItem(
            id = TOOL_PPT_TO_WORD,
            category = ToolCategory.CONVERSION,
            title = "PPT to Word",
            description = "Extract PowerPoint slides to editable Word DOCX",
            iconRes = R.drawable.ic_doc_ppt,
            badge = "Offline"
        ),
        PdfToolItem(
            id = TOOL_EXCEL_TO_PDF,
            category = ToolCategory.CONVERSION,
            title = "Excel to PDF",
            description = "Convert XLS & XLSX spreadsheets locally",
            iconRes = R.drawable.ic_doc_excel
        ),
        PdfToolItem(
            id = TOOL_PPT_TO_PDF,
            category = ToolCategory.CONVERSION,
            title = "PowerPoint to PDF",
            description = "Convert PPT & PPTX slide presentations offline",
            iconRes = R.drawable.ic_doc_ppt,
            badge = "Offline"
        ),

        // Document Scanner
        PdfToolItem(
            id = TOOL_SCANNER,
            category = ToolCategory.SCANNER,
            title = "Document Scanner",
            description = "Auto-detect edges, enhance filters, multi-page scan to PDF",
            iconRes = R.drawable.ic_tool_scanner_color,
            badge = "AI Scan"
        ),
    )

    fun getQuickTools(): List<PdfToolItem> {
        val targetIds = listOf(TOOL_WORD_TO_PDF, TOOL_PDF_TO_WORD, TOOL_PPT_TO_WORD, TOOL_SPLIT, TOOL_SCANNER)
        return targetIds.mapNotNull { id -> allTools.find { it.id == id } }
    }
}
