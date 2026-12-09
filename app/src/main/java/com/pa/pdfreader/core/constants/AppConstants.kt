package com.pa.pdfreader.core.constants

object AppConstants {
    const val PREFS_NAME = "pdf_reader_prefs"
    const val KEY_THEME_MODE = "key_theme_mode" // 0: SYSTEM, 1: LIGHT, 2: DARK
    const val KEY_READING_DARK_MODE = "key_reading_dark_mode"
    const val KEY_DEFAULT_VIEW_MODE = "key_default_view_mode" // 0: VERTICAL, 1: HORIZONTAL
    const val KEY_TOTAL_FILES_OPENED = "key_total_files_opened"
    const val KEY_TOTAL_CONVERSIONS = "key_total_conversions"
    const val KEY_TOTAL_MERGES = "key_total_merges"
    const val KEY_TOTAL_SCANS = "key_total_scans"

    const val KEY_USER_REGISTERED = "key_user_registered"
    const val KEY_USER_NAME = "key_user_name"
    const val KEY_USER_PHONE = "key_user_phone"
    const val KEY_USER_EMAIL = "key_user_email"
    const val KEY_EMAIL_VERIFIED = "key_email_verified"

    const val EXTRA_PDF_PATH = "extra_pdf_path"
    const val EXTRA_FILE_PATH = "extra_file_path"
    const val EXTRA_PDF_URI = "extra_pdf_uri"
    const val EXTRA_PDF_TITLE = "extra_pdf_title"
    const val EXTRA_DOC_TITLE = "extra_doc_title"
    const val EXTRA_START_PAGE = "extra_start_page"
    const val EXTRA_TOOL_TYPE = "extra_tool_type"
    const val EXTRA_ORIGINAL_PATH = "extra_original_path"

    const val MIME_TYPE_PDF = "application/pdf"
    const val MIME_TYPE_IMAGE = "image/*"

    // Low-RAM device threshold (in MB)
    const val LOW_RAM_HEAP_LIMIT_MB = 128
    const val MAX_PAGE_CACHE_PERCENT = 0.20 // 20% of max heap
}
