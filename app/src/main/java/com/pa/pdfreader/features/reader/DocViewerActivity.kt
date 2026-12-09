package com.pa.pdfreader.features.reader

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.pa.pdfreader.R
import com.pa.pdfreader.core.ads.AdManager
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.core.ui.AttractiveProgressDialog
import com.pa.pdfreader.core.utils.LocalDocConverter
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.models.DocumentType
import com.pa.pdfreader.databinding.ActivityDocViewerBinding
import com.pa.pdfreader.features.reader.adapters.DocParagraphAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import java.util.zip.ZipInputStream
data class PresentationSlide(val title: String, val points: List<String>)
class DocViewerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDocViewerBinding
    private val progressDialog by lazy { AttractiveProgressDialog(this) }
    private var docFilePath: String? = null
    private var docUri: Uri? = null
    private var docFile: File? = null
    private var docTitle: String = "Document"
    private lateinit var paragraphAdapter: DocParagraphAdapter
    private var currentFontSizeSp: Float = 15f
    private var isNightMode: Boolean = false
    // Cached file bytes for multi-pass zip and stream reading

    private var cachedDocumentBytes: ByteArray? = null
    // Excel multi-sheet data

    private var excelSheetNames: List<String> = emptyList()
    private var activeSheetIndex: Int = 1
    private var activeSearchMatchIndex = 0
    private var totalSearchMatches = 0
    companion object {
        fun start(context: Context, filePath: String?, uri: Uri? = null, title: String? = null) {
            val intent = Intent(context, DocViewerActivity::class.java).apply {
                putExtra(AppConstants.EXTRA_FILE_PATH, filePath)
                putExtra("extra_doc_uri", uri?.toString())
                putExtra(AppConstants.EXTRA_DOC_TITLE, title)
            }

            context.startActivity(intent)
        }

        fun start(context: Context, file: File, uri: Uri? = null, title: String? = null) {
            start(context, file.absolutePath, uri, title ?: file.name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDocViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        docFilePath = intent.getStringExtra(AppConstants.EXTRA_FILE_PATH)
        val uriStr = intent.getStringExtra("extra_doc_uri")
        if (!uriStr.isNullOrEmpty()) {
            docUri = Uri.parse(uriStr)
        }

        docTitle = intent.getStringExtra(AppConstants.EXTRA_DOC_TITLE)
            ?: docFilePath?.let { File(it).name }

            ?: "Document"
        if (!docFilePath.isNullOrEmpty()) {
            val f = File(docFilePath!!)
            if (f.exists()) docFile = f
        }

        // Ensure embedded mobile converter engine is alive
        com.pa.pdfreader.core.server.MobileConverterServer.ensureStarted(applicationContext)

        setupRecyclerView()
        setupTopActions()
        setupFloatingControls()
        setupExcelSearchControls()
        setupExcelBottomNavigation()
        val docType = determineDocType()
        binding.toolbar.title = docTitle
        binding.tvDocBadge.text = docType.extensionBadge
        // Format specific styling & Genuine Excel Dark Green Ribbon

        when (docType) {
            DocumentType.PDF -> {
                binding.cardDocBadge.setCardBackgroundColor(Color.parseColor("#FFF1F2"))
                binding.tvDocBadge.setTextColor(Color.parseColor("#DC2626"))
                binding.btnToggleExcelSearch.visibility = View.GONE
            }

            DocumentType.WORD -> {
                binding.cardDocBadge.setCardBackgroundColor(Color.parseColor("#EFF6FF"))
                binding.tvDocBadge.setTextColor(Color.parseColor("#185ABD"))
                binding.btnToggleExcelSearch.visibility = View.GONE
            }

            DocumentType.EXCEL -> {
                applyExcelDarkGreenTheme()
            }

            DocumentType.PPT -> {
                binding.cardDocBadge.setCardBackgroundColor(Color.parseColor("#FFF7ED"))
                binding.tvDocBadge.setTextColor(Color.parseColor("#D24726"))
                binding.btnToggleExcelSearch.visibility = View.GONE
            }

            else -> {
                binding.cardDocBadge.setCardBackgroundColor(Color.parseColor("#F1F5F9"))
                binding.tvDocBadge.setTextColor(Color.parseColor("#475569"))
                binding.btnToggleExcelSearch.visibility = View.GONE
            }

        }

        loadDocumentContent(docType)
        // Banner Ad

        AdManager.setupBannerAd(binding.docAdContainer)
    }

    private fun applyExcelDarkGreenTheme() {
        val excelDarkGreen = Color.parseColor("#107C41")
        val excelDeepGreen = Color.parseColor("#0B5A2F")
        // Top Toolbar & AppBar in genuine Excel Dark Green

        binding.toolbar.setBackgroundColor(excelDarkGreen)
        binding.appBarLayout.setBackgroundColor(excelDarkGreen)
        binding.toolbar.setTitleTextColor(Color.WHITE)
        binding.toolbar.setNavigationIconTint(Color.WHITE)
        binding.toolbar.navigationIcon?.setTint(Color.WHITE)
        binding.btnToggleExcelSearch.visibility = View.VISIBLE
        binding.btnToggleExcelSearch.imageTintList = ColorStateList.valueOf(Color.WHITE)
        binding.btnToggleNightMode.imageTintList = ColorStateList.valueOf(Color.WHITE)
        binding.btnConvertToPdf.imageTintList = ColorStateList.valueOf(Color.WHITE)
        binding.btnOpenExternal.imageTintList = ColorStateList.valueOf(Color.WHITE)
        binding.btnShareDoc.imageTintList = ColorStateList.valueOf(Color.WHITE)
        binding.cardDocBadge.setCardBackgroundColor(excelDeepGreen)
        binding.cardDocBadge.strokeColor = Color.WHITE
        binding.tvDocBadge.setTextColor(Color.WHITE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = excelDeepGreen
        }

    }

    private fun setupRecyclerView() {
        paragraphAdapter = DocParagraphAdapter(emptyList(), currentFontSizeSp, isNightMode)
        binding.rvDocContent.apply {
            layoutManager = LinearLayoutManager(this@DocViewerActivity)
            adapter = paragraphAdapter
        }

    }

    private fun determineDocType(): DocumentType {
        val name = docTitle.lowercase(Locale.ROOT)
        return when {
            name.endsWith(".docx") || name.endsWith(".doc") -> DocumentType.WORD
            name.endsWith(".xlsx") || name.endsWith(".xls") || name.endsWith(".csv") -> DocumentType.EXCEL
            name.endsWith(".pptx") || name.endsWith(".ppt") -> DocumentType.PPT
            name.endsWith(".txt") || name.endsWith(".log") || name.endsWith(".json") ||
                    name.endsWith(".xml") || name.endsWith(".html") || name.endsWith(".md") -> DocumentType.TEXT
            else -> DocumentType.OTHER
        }

    }

    private fun setupTopActions() {
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnConvertToPdf.setOnClickListener {
            convertCurrentDocumentToPdfOnDevice()
        }

        binding.btnToggleExcelSearch.setOnClickListener {
            val visible = binding.cardExcelSearch.visibility == View.VISIBLE
            binding.cardExcelSearch.visibility = if (visible) View.GONE else View.VISIBLE
            if (!visible) {
                binding.etExcelSearch.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(binding.etExcelSearch, InputMethodManager.SHOW_IMPLICIT)
            } else {
                binding.etExcelSearch.setText("")
            }

        }

        binding.btnToggleNightMode.setOnClickListener {
            isNightMode = !isNightMode
            applyNightMode(isNightMode)
        }

        binding.btnOpenExternal.setOnClickListener {
            openInExternalOfficeApp()
        }

        binding.btnShareDoc.setOnClickListener {
            shareDocumentFile()
        }

    }

    private fun setupFloatingControls() {
        binding.btnFontDecrease.setOnClickListener {
            if (currentFontSizeSp > 11f) {
                currentFontSizeSp -= 1f
                updateFontSize()
            }

        }

        binding.btnFontIncrease.setOnClickListener {
            if (currentFontSizeSp < 28f) {
                currentFontSizeSp += 1f
                updateFontSize()
            }

        }

        binding.btnDocNightMode.setOnClickListener {
            isNightMode = !isNightMode
            applyNightMode(isNightMode)
        }

    }

    private fun setupExcelBottomNavigation() {
        // Home Button (Bottom Navigation)

        binding.btnExcelBottomHome.setOnClickListener {
            finish()
        }

        // Share Button (Bottom Navigation)

        binding.btnExcelBottomShare.setOnClickListener {
            shareDocumentFile()
        }

        // Settings Button (Bottom Navigation)

        binding.btnExcelBottomSettings.setOnClickListener {
            showExcelSettingsDialog()
        }

        // Floating Zoom In & Out

        binding.btnExcelZoomIn.setOnClickListener {
            binding.webViewSpreadsheet.evaluateJavascript(
                "if (window.zoomIn) { window.zoomIn(); }", null
            )
        }

        binding.btnExcelZoomOut.setOnClickListener {
            binding.webViewSpreadsheet.evaluateJavascript(
                "if (window.zoomOut) { window.zoomOut(); }", null
            )
        }

    }

    private fun showExcelSettingsDialog() {
        val options = arrayOf(
            if (isNightMode) "Switch to Day Mode" else "Switch to Night Mode",
            "Reset Zoom (100%)",
            "Zoom Out (50%)",
            "Zoom Out (25%)",
            "Open in Microsoft Excel App",
            "Share Spreadsheet File"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Excel Options")
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> {
                        isNightMode = !isNightMode
                        applyNightMode(isNightMode)
                    }

                    1 -> {
                        binding.webViewSpreadsheet.evaluateJavascript(
                            "if (window.resetZoom) { window.resetZoom(); } else { document.body.style.zoom = '1.0'; }", null
                        )
                    }

                    2 -> {
                        binding.webViewSpreadsheet.evaluateJavascript(
                            "if (window.setZoom) { window.setZoom(0.5); } else { document.body.style.zoom = '0.5'; }", null
                        )
                    }

                    3 -> {
                        binding.webViewSpreadsheet.evaluateJavascript(
                            "if (window.setZoom) { window.setZoom(0.25); } else { document.body.style.zoom = '0.25'; }", null
                        )
                    }

                    4 -> openInExternalOfficeApp()
                    5 -> shareDocumentFile()
                }

                dialog.dismiss()
            }

            .setNegativeButton("Close", null)
            .show()
    }

    private fun updateFontSize() {
        binding.tvFontSizeIndicator.text = "${currentFontSizeSp.toInt()}sp"
        paragraphAdapter.setFontSize(currentFontSizeSp)
    }

    private fun applyNightMode(night: Boolean) {
        val docType = determineDocType()
        if (docType == DocumentType.WORD) {
            val script = if (night) {
                "if (document.body) { document.body.classList.add('night-mode'); }"
            } else {
                "if (document.body) { document.body.classList.remove('night-mode'); }"
            }
            binding.webViewDocViewer.evaluateJavascript(script, null)
        }
        if (docType == DocumentType.EXCEL) {
            val bg = if (night) Color.parseColor("#121212") else Color.WHITE
            val navBg = if (night) Color.parseColor("#1E1E1E") else Color.WHITE
            binding.contentFrame.setBackgroundColor(bg)
            binding.layoutExcelBottomNav.setBackgroundColor(navBg)
            binding.webViewSpreadsheet.evaluateJavascript(
                "if (document.body) { document.body.style.background = '${if (night) "#121212" else "#FFFFFF"}'; }", null
            )
            return
        }

        val bgColor = if (night) Color.parseColor("#121212") else Color.WHITE
        val surfaceColor = if (night) Color.parseColor("#1E1E1E") else Color.parseColor("#F8FAFC")
        val textColor = if (night) Color.parseColor("#E0E0E0") else Color.parseColor("#0F172A")
        val iconColor = if (night) Color.parseColor("#94A3B8") else Color.parseColor("#475569")
        binding.docViewerRoot.setBackgroundColor(bgColor)
        binding.appBarLayout.setBackgroundColor(bgColor)
        binding.toolbar.setBackgroundColor(bgColor)
        binding.contentFrame.setBackgroundColor(bgColor)
        binding.toolbar.setTitleTextColor(textColor)
        binding.toolbar.setNavigationIconTint(iconColor)
        binding.toolbar.navigationIcon?.setTint(iconColor)
        binding.btnToggleNightMode.imageTintList = ColorStateList.valueOf(iconColor)
        binding.btnOpenExternal.imageTintList = ColorStateList.valueOf(iconColor)
        binding.btnShareDoc.imageTintList = ColorStateList.valueOf(iconColor)
        binding.floatingDocControlCard.setCardBackgroundColor(surfaceColor)
        binding.tvFontSizeIndicator.setTextColor(textColor)
        paragraphAdapter.setNightMode(night)
    }

    private fun readAllDocumentBytes(): ByteArray? {
        if (cachedDocumentBytes != null) return cachedDocumentBytes
        return try {
            val stream = getStream() ?: return null
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16384)
            var read: Int
            while (stream.read(chunk).also { read = it } != -1) {
                buffer.write(chunk, 0, read)
            }

            stream.close()
            val bytes = buffer.toByteArray()
            cachedDocumentBytes = bytes
            bytes
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }

    }

    private fun getStream(): InputStream? {
        return try {
            if (cachedDocumentBytes != null) {
                return ByteArrayInputStream(cachedDocumentBytes)
            }

            if (docFile != null && docFile!!.exists()) {
                FileInputStream(docFile!!)
            } else if (docUri != null) {
                contentResolver.openInputStream(docUri!!)
            } else if (!docFilePath.isNullOrEmpty()) {
                FileInputStream(File(docFilePath!!))
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }

    }

    private fun sniffOfficeZipType(bytes: ByteArray): String? {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) return null
        return try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name == "word/document.xml" -> return "docx"
                        name == "ppt/presentation.xml" || name.startsWith("ppt/slides/slide") -> return "pptx"
                        name == "xl/workbook.xml" -> return "xlsx"
                    }
                    entry = zip.nextEntry
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun loadDocumentContent(docType: DocumentType) {
        binding.docLoadingIndicator.visibility = View.VISIBLE
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { readAllDocumentBytes() }

            if (bytes == null || bytes.isEmpty()) {
                binding.docLoadingIndicator.visibility = View.GONE
                displayOfficeFallback(docType.title)
                return@launch
            }

            val fileName = docTitle.lowercase(Locale.ROOT)
            val sniffedType = withContext(Dispatchers.IO) { sniffOfficeZipType(bytes) }
            val isWordDoc = fileName.endsWith(".docx") || fileName.endsWith(".doc") || sniffedType == "docx"
            val isPptDoc = fileName.endsWith(".pptx") || fileName.endsWith(".ppt") || sniffedType == "pptx"

            when {
                // 1. Word Documents (.docx, .doc): Convert to faithful PDF on Mobile and open in PDF Reader
                isWordDoc -> {
                    val cleanBaseName = File(docTitle).nameWithoutExtension.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                    val localPdf = File(cacheDir, "${cleanBaseName}_word_${System.currentTimeMillis()}.pdf")
                    val html = withContext(Dispatchers.IO) {
                        if (fileName.endsWith(".docx") || sniffedType == "docx") {
                            LocalDocConverter.convertDocxToHtml(bytes, docTitle)
                        } else {
                            LocalDocConverter.convertLegacyDocToHtml(bytes, docTitle)
                        }
                    }
                    val isWordLandscape = html.contains("size: A4 landscape")
                    val converted = if (html.isNotBlank()) {
                        com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                            this@DocViewerActivity, html, localPdf, isLandscape = isWordLandscape
                        )
                    } else false

                    binding.docLoadingIndicator.visibility = View.GONE
                    if (converted && localPdf.exists() && localPdf.length() > 0) {
                        PdfReaderActivity.start(
                            this@DocViewerActivity,
                            filePath = localPdf.absolutePath,
                            title = docTitle,
                            originalPath = docFile?.absolutePath ?: docFilePath
                        )
                        finish()
                    } else {
                        if (html.isNotBlank()) {
                            displayWordDocument(html)
                        } else {
                            displayOfficeFallback("Word Document (.docx / .doc)")
                        }
                    }
                }

                // 2. PowerPoint Presentations (.pptx, .ppt): Convert to 16:9 visual PDF on Mobile and open in PDF Reader
                isPptDoc -> {
                    val cleanBaseName = File(docTitle).nameWithoutExtension.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                    val localPdf = File(cacheDir, "${cleanBaseName}_ppt_${System.currentTimeMillis()}.pdf")
                    val html = withContext(Dispatchers.IO) {
                        if (fileName.endsWith(".pptx") || sniffedType == "pptx") {
                            LocalDocConverter.convertPptxToHtml(bytes, docTitle)
                        } else {
                            LocalDocConverter.convertLegacyPptToHtml(bytes, docTitle)
                        }
                    }
                    val converted = if (html.isNotBlank()) {
                        com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                            this@DocViewerActivity, html, localPdf, isLandscape = true
                        )
                    } else false

                    binding.docLoadingIndicator.visibility = View.GONE
                    if (converted && localPdf.exists() && localPdf.length() > 0) {
                        PdfReaderActivity.start(
                            this@DocViewerActivity,
                            filePath = localPdf.absolutePath,
                            title = docTitle,
                            originalPath = docFile?.absolutePath ?: docFilePath
                        )
                        finish()
                    } else {
                        if (html.isNotBlank()) {
                            displayWordDocument(html)
                        } else {
                            displayOfficeFallback("PowerPoint Presentation (.pptx / .ppt)")
                        }
                    }
                }

                // 3. Excel Spreadsheets (.xlsx, .xls, .csv): Full Microsoft Excel UI

                fileName.endsWith(".xlsx") || fileName.endsWith(".xls") || fileName.endsWith(".csv") -> {
                    excelSheetNames = withContext(Dispatchers.IO) {
                        if (fileName.endsWith(".xlsx")) discoverXlsxSheets() else listOf("Sheet1")
                    }

                    val initialGrid = withContext(Dispatchers.IO) {
                        when {
                            fileName.endsWith(".xlsx") -> parseXlsxGrid(1)
                            fileName.endsWith(".csv") -> parseCsvGrid()
                            else -> parseLegacyXlsGrid()
                        }

                    }

                    binding.docLoadingIndicator.visibility = View.GONE
                    if (initialGrid.isNotEmpty()) {
                        displayExcelTable(initialGrid)
                    } else {
                        displayOfficeFallback("Excel Spreadsheet (.xlsx / .xls)")
                    }

                }

                // 4. Plain Text and Code Documents (.txt, .log, .json, .xml, .md)

                else -> {
                    val lines = withContext(Dispatchers.IO) { parsePlainText() }

                    binding.docLoadingIndicator.visibility = View.GONE
                    if (lines.isNotEmpty()) {
                        displayPlainText(lines)
                    } else {
                        displayOfficeFallback("Document")
                    }

                }

            }

        }

    }

    // ───────────────────────── Word Document Reader (100% On-Device) ─────────────────────────

    private fun displayWordDocument(html: String) {
        binding.webViewDocViewer.visibility = View.VISIBLE
        binding.rvDocContent.visibility = View.GONE
        binding.layoutExcelViewer.visibility = View.GONE
        binding.layoutPresentationViewer.visibility = View.GONE
        binding.layoutOfficeFallback.visibility = View.GONE
        binding.floatingDocControlCard.visibility = View.GONE
        binding.webViewDocViewer.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }

        binding.webViewDocViewer.setOnTouchListener { v, _ ->
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }

        val styledHtml = if (isNightMode && !html.contains("class=\"night-mode\"")) {
            html.replace("<body", "<body class=\"night-mode\"")
        } else {
            html
        }

        binding.webViewDocViewer.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
    }

    // ───────────────────────── 100% On-Device Local PDF Conversion ─────────────────────────

    private fun convertCurrentDocumentToPdfOnDevice() {
        val cleanBaseName = File(docTitle).nameWithoutExtension.replace("[^a-zA-Z0-9._-]".toRegex(), "_")

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, 0)
        }

        val textInputLayout = com.google.android.material.textfield.TextInputLayout(
            this, null, com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            hint = "PDF File Name"
            suffixText = ".pdf"
            setBoxCornerRadii(
                12 * resources.displayMetrics.density,
                12 * resources.displayMetrics.density,
                12 * resources.displayMetrics.density,
                12 * resources.displayMetrics.density
            )
        }

        val editText = com.google.android.material.textfield.TextInputEditText(textInputLayout.context).apply {
            setText(cleanBaseName)
            setSingleLine(true)
            setSelectAllOnFocus(true)
        }
        textInputLayout.addView(editText)
        container.addView(textInputLayout)

        val helperText = TextView(this).apply {
            text = "Converted PDF will be saved into your phone's Downloads folder."
            textSize = 12f
            setTextColor(Color.GRAY)
            val topPad = (6 * resources.displayMetrics.density).toInt()
            setPadding(4, topPad, 4, 0)
        }
        container.addView(helperText)

        MaterialAlertDialogBuilder(this)
            .setTitle("Convert to PDF")
            .setMessage("Save converted PDF with your custom name:")
            .setView(container)
            .setPositiveButton("Convert & Save") { dialog, _ ->
                val chosen = editText.text?.toString()?.trim()
                val finalName = if (!chosen.isNullOrBlank()) chosen else cleanBaseName
                executeConversionToPdf(finalName)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun executeConversionToPdf(chosenName: String) {
        progressDialog.show("Building PDF Document", "Converting offline with 0% to 100% progress")
        lifecycleScope.launch {
            val fileName = docTitle.lowercase(Locale.ROOT)
            val cleanBaseName = chosenName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
            val outPdf = File(cacheDir, "${cleanBaseName}_converted_${System.currentTimeMillis()}.pdf")
            val bytes = cachedDocumentBytes ?: withContext(Dispatchers.IO) { readAllDocumentBytes() } ?: ByteArray(0)
            val success = try {
                when {
                    fileName.endsWith(".pptx") || fileName.endsWith(".ppt") -> {
                        val html = withContext(Dispatchers.IO) {
                            if (fileName.endsWith(".pptx")) LocalDocConverter.convertPptxToHtml(bytes, docTitle)
                            else LocalDocConverter.convertLegacyPptToHtml(bytes, docTitle)
                        }
                        if (html.isNotBlank()) {
                            com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                                this@DocViewerActivity, html, outPdf, isLandscape = true
                            )
                        } else false
                    }

                    fileName.endsWith(".docx") || fileName.endsWith(".doc") -> {
                        val html = withContext(Dispatchers.IO) {
                            if (fileName.endsWith(".docx")) LocalDocConverter.convertDocxToHtml(bytes, docTitle)
                            else LocalDocConverter.convertLegacyDocToHtml(bytes, docTitle)
                        }
                        if (html.isNotBlank()) {
                            com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                                this@DocViewerActivity, html, outPdf, isLandscape = false
                            )
                        } else false
                    }

                    fileName.endsWith(".xlsx") || fileName.endsWith(".xls") || fileName.endsWith(".csv") -> {
                        val grid = withContext(Dispatchers.IO) {
                            when {
                                fileName.endsWith(".xlsx") -> parseXlsxGrid(activeSheetIndex)
                                fileName.endsWith(".csv") -> parseCsvGrid()
                                else -> parseLegacyXlsGrid()
                            }
                        }
                        val html = LocalDocConverter.convertExcelToHtml(docTitle, grid)
                        com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                            this@DocViewerActivity, html, outPdf, isLandscape = true
                        )
                    }

                    else -> {
                        val lines = withContext(Dispatchers.IO) { parsePlainText() }
                        val html = LocalDocConverter.generateFallbackDocHtml(docTitle, lines)
                        com.pa.pdfreader.core.utils.AndroidHtmlToPdf.convertHtmlToPdf(
                            this@DocViewerActivity, html, outPdf, isLandscape = false
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }

            if (success && outPdf.exists() && outPdf.length() > 0) {
                val savedFile = withContext(Dispatchers.IO) {
                    FileUtils.saveFileToPublicDownloads(this@DocViewerActivity, outPdf, cleanBaseName)
                } ?: outPdf
                progressDialog.completeAndDismiss {
                    Toast.makeText(this@DocViewerActivity, "Saved to Downloads: ${savedFile.name}", Toast.LENGTH_LONG).show()
                    PdfReaderActivity.start(
                        this@DocViewerActivity,
                        filePath = savedFile.absolutePath,
                        title = savedFile.name,
                        originalPath = docFile?.absolutePath
                    )
                }
            } else {
                progressDialog.dismiss()
                Toast.makeText(this@DocViewerActivity, "Could not convert document to PDF on-device", Toast.LENGTH_SHORT).show()
            }

        }

    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()
    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
    private fun displayPlainText(paragraphs: List<String>) {
        binding.rvDocContent.visibility = View.VISIBLE
        binding.webViewDocViewer.visibility = View.GONE
        binding.layoutExcelViewer.visibility = View.GONE
        binding.layoutPresentationViewer.visibility = View.GONE
        binding.layoutOfficeFallback.visibility = View.GONE
        binding.floatingDocControlCard.visibility = View.VISIBLE
        val wordCount = paragraphs.sumOf { p -> p.split(Regex("\\s+")).count { it.isNotBlank() } }

        val readTimeMin = kotlin.math.max(1, wordCount / 200)
        paragraphAdapter.setDocumentMetadata(docTitle, wordCount, readTimeMin)
        paragraphAdapter.updateData(paragraphs)
    }

    // ───────────────────────── Microsoft Excel Authentic UI ─────────────────────────

    private fun displayExcelTable(grid: List<List<String>>) {
        binding.rvDocContent.visibility = View.GONE
        binding.webViewDocViewer.visibility = View.GONE
        binding.layoutExcelViewer.visibility = View.VISIBLE
        binding.layoutPresentationViewer.visibility = View.GONE
        binding.layoutOfficeFallback.visibility = View.GONE
        binding.floatingDocControlCard.visibility = View.GONE
        binding.cardExcelSearch.visibility = View.GONE
        // Setup Sheet Tabs (Positioned above bottom nav bar)

        binding.layoutSheetTabs.removeAllViews()
        if (excelSheetNames.size > 1) {
            binding.scrollSheetTabs.visibility = View.VISIBLE
            excelSheetNames.forEachIndexed { index, sheetName ->
                val sheetNumber = index + 1
                val isSelected = sheetNumber == activeSheetIndex
                val tabCard = MaterialCardView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = 12 }

                    radius = 6f
                    strokeWidth = if (isSelected) 2 else 1
                    strokeColor = if (isSelected) Color.parseColor("#107C41") else Color.parseColor("#D1D5DB")
                    setCardBackgroundColor(if (isSelected) Color.parseColor("#107C41") else Color.parseColor("#F3F4F6"))
                    cardElevation = if (isSelected) 3f else 0f
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (activeSheetIndex != sheetNumber) {
                            activeSheetIndex = sheetNumber
                            switchExcelSheet(sheetNumber)
                        }

                    }

                }

                val tabText = TextView(this).apply {
                    text = sheetName
                    textSize = 12f
                    setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#475569"))
                    setPadding(28, 12, 28, 12)
                }

                tabCard.addView(tabText)
                binding.layoutSheetTabs.addView(tabCard)
            }

        } else {
            binding.scrollSheetTabs.visibility = View.GONE
        }

        // Configure WebView for Fluid Two-Finger Hand Pinch-to-Zoom

        binding.webViewSpreadsheet.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
        }

        // Prevent parent CoordinatorLayout from intercepting two-finger pinch and pan gestures

        binding.webViewSpreadsheet.setOnTouchListener { v, _ ->
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }

        binding.webViewSpreadsheet.addJavascriptInterface(ExcelWebBridge(), "AndroidExcelBridge")
        val htmlContent = buildExcelHtml(grid)
        binding.webViewSpreadsheet.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
    }

    private fun setupExcelSearchControls() {
        binding.etExcelSearch.doAfterTextChanged { text ->
            val query = text?.toString()?.trim() ?: ""
            if (query.isNotEmpty()) {
                binding.btnExcelClearSearch.visibility = View.VISIBLE
                val escapedQuery = escapeJs(query)
                binding.webViewSpreadsheet.evaluateJavascript(
                    "if (window.performExcelSearch) { window.performExcelSearch('$escapedQuery'); }", null
                )
            } else {
                binding.btnExcelClearSearch.visibility = View.GONE
                binding.tvExcelSearchCount.visibility = View.GONE
                binding.webViewSpreadsheet.evaluateJavascript(
                    "if (window.clearExcelSearch) { window.clearExcelSearch(); }", null
                )
            }

        }

        binding.btnExcelNext.setOnClickListener {
            binding.webViewSpreadsheet.evaluateJavascript(
                "if (window.navigateExcelSearch) { window.navigateExcelSearch(1); }", null
            )
        }

        binding.btnExcelPrev.setOnClickListener {
            binding.webViewSpreadsheet.evaluateJavascript(
                "if (window.navigateExcelSearch) { window.navigateExcelSearch(-1); }", null
            )
        }

        binding.btnExcelClearSearch.setOnClickListener {
            binding.etExcelSearch.setText("")
        }

    }

    inner class ExcelWebBridge {
        @JavascriptInterface
        fun onSearchResults(current: Int, total: Int) {
            runOnUiThread {
                activeSearchMatchIndex = current
                totalSearchMatches = total
                if (total > 0) {
                    binding.tvExcelSearchCount.visibility = View.VISIBLE
                    binding.tvExcelSearchCount.text = "$current of $total"
                } else {
                    binding.tvExcelSearchCount.visibility = View.VISIBLE
                    binding.tvExcelSearchCount.text = "0 matches"
                }

            }

        }

        @JavascriptInterface
        fun onCellSelected(coord: String, value: String) {
            runOnUiThread {
                binding.tvExcelCellCoordinate.text = coord.ifEmpty { "A1" }

                binding.tvExcelCellValue.text = value
            }

        }

    }

    private fun switchExcelSheet(sheetNumber: Int) {
        binding.docLoadingIndicator.visibility = View.VISIBLE
        lifecycleScope.launch {
            val grid = withContext(Dispatchers.IO) {
                parseXlsxGrid(sheetNumber)
            }

            binding.docLoadingIndicator.visibility = View.GONE
            if (grid.isNotEmpty()) {
                displayExcelTable(grid)
            }

        }

    }

    private fun buildExcelHtml(grid: List<List<String>>): String {
        val detectedCols = grid.maxOfOrNull { it.size } ?: 0
        val maxCols = maxOf(detectedCols, 15) // Columns A through O
        val totalRows = maxOf(grid.size, 40)   // Rows 1 through 40
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
        // Direct multi-touch pinch-to-zoom viewport with minimum 0.25x and maximum 5x scaling

        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, minimum-scale=0.1, maximum-scale=5.0, user-scalable=yes\">")
        sb.append("<style>")
        sb.append("html, body { margin:0; padding:0; background:#FFFFFF; font-family:'Segoe UI',-apple-system,BlinkMacSystemFont,Roboto,Arial,sans-serif; -webkit-tap-highlight-color:transparent; touch-action: pan-x pan-y pinch-zoom; overflow:auto; }")
        sb.append(".table-wrapper { display:inline-block; min-width:100%; padding-bottom:80px; padding-right:40px; }")
        sb.append("table { border-collapse:collapse; table-layout:auto; font-size:12.5px; }")
        // Authentic Excel Corner, Column & Row Headers

        sb.append("th.corner-cell { position:sticky; top:0; left:0; z-index:30; background:#E1DFDD; border:1px solid #D4D4D4; min-width:44px; width:44px; height:24px; }")
        sb.append("th.col-header { position:sticky; top:0; z-index:20; background:#F3F2F1; color:#333333; font-weight:600; font-size:11px; text-align:center; padding:4px 10px; border:1px solid #D4D4D4; min-width:85px; height:24px; user-select:none; }")
        sb.append("th.col-header.active-header { background:#107C41 !important; color:#FFFFFF !important; font-weight:bold; }")
        sb.append("th.row-num { position:sticky; left:0; z-index:10; background:#F3F2F1; color:#555555; font-weight:600; font-size:11px; text-align:center; padding:3px 8px; border:1px solid #D4D4D4; min-width:44px; width:44px; user-select:none; }")
        sb.append("th.row-num.active-header { background:#107C41 !important; color:#FFFFFF !important; font-weight:bold; }")
        // Classic Excel Grid Cells

        sb.append("td { border:1px solid #D4D4D4; padding:5px 8px; color:#18181B; white-space:nowrap; background:#FFFFFF; min-width:85px; height:22px; vertical-align:middle; cursor:pointer; }")
        sb.append("tr:nth-child(even) td { background:#FFFFFF; }")
        // Active Cell Outline & Selection (Real Microsoft Excel 2.5px Green Border & Fill Handle)

        sb.append("td.selected-cell { outline: 2.5px solid #107C41 !important; outline-offset:-2px; z-index:5; position:relative; background:#F0FDF4 !important; }")
        sb.append("td.selected-cell::after { content:''; position:absolute; right:-3px; bottom:-3px; width:6px; height:6px; background:#107C41; border:1px solid #FFFFFF; z-index:6; }")
        // Search Highlighting

        sb.append("td.search-match { background:#FFF3C4 !important; color:#78350F !important; }")
        sb.append("td.active-search-match { background:#86EFAC !important; outline:2.5px solid #107C41 !important; outline-offset:-2px; color:#064E3B !important; font-weight:bold; }")
        sb.append("</style></head><body>")
        sb.append("<div id=\"tableContainer\" class=\"table-wrapper\">")
        sb.append("<table>")
        // Thead: Column letters (A, B, C...)

        sb.append("<thead><tr>")
        sb.append("<th class=\"corner-cell\"></th>")
        for (c in 0 until maxCols) {
            val colLetter = getColumnLetter(c)
            sb.append("<th class=\"col-header\" data-col=\"$c\">").append(colLetter).append("</th>")
        }

        sb.append("</tr></thead><tbody>")
        // Tbody: Row numbers (1, 2, 3...) and cells

        for (r in 0 until totalRows) {
            val rowNum = r + 1
            sb.append("<tr>")
            sb.append("<th class=\"row-num\" data-row=\"$r\">").append(rowNum).append("</th>")
            val rowCells = if (r < grid.size) grid[r] else emptyList()
            for (c in 0 until maxCols) {
                val cellVal = if (c < rowCells.size) rowCells[c] else ""
                val escaped = escapeHtml(cellVal)
                val coord = "${getColumnLetter(c)}$rowNum"
                sb.append("<td data-col=\"$c\" data-row=\"$r\" data-coord=\"$coord\">").append(escaped).append("</td>")
            }

            sb.append("</tr>")
        }

        sb.append("</tbody></table></div>")
        // In-Sheet Interactive Search, Hand Pinch Zoom & Centering Script

        sb.append("<script>\n")
        sb.append("var searchMatches = [];\n")
        sb.append("var currentMatchIndex = -1;\n")
        sb.append("var selectedCell = null;\n")
        sb.append("var currentZoom = 1.0;\n")
        sb.append("var initialPinchDist = 0;\n")
        sb.append("var initialZoom = 1.0;\n\n")
        sb.append("function setZoom(z) {\n")
        sb.append("    currentZoom = Math.min(Math.max(z, 0.20), 4.0);\n")
        sb.append("    document.body.style.zoom = currentZoom;\n")
        sb.append("    var container = document.getElementById('tableContainer');\n")
        sb.append("    if (container) { container.style.zoom = currentZoom; }\n")
        sb.append("}\n\n")
        sb.append("window.setZoom = setZoom;\n")
        sb.append("window.zoomIn = function() { setZoom(currentZoom + 0.2); };\n")
        sb.append("window.zoomOut = function() { setZoom(currentZoom - 0.2); };\n")
        sb.append("window.resetZoom = function() { setZoom(1.0); };\n\n")
        sb.append("// Hand Pinch-to-Zoom Gesture Detection\n")
        sb.append("document.addEventListener('touchstart', function(e) {\n")
        sb.append("    if (e.touches.length === 2) {\n")
        sb.append("        initialPinchDist = Math.hypot(\n")
        sb.append("            e.touches[0].clientX - e.touches[1].clientX,\n")
        sb.append("            e.touches[0].clientY - e.touches[1].clientY\n")
        sb.append("        );\n")
        sb.append("        initialZoom = currentZoom;\n")
        sb.append("    }\n")
        sb.append("}, { passive: false });\n\n")
        sb.append("document.addEventListener('touchmove', function(e) {\n")
        sb.append("    if (e.touches.length === 2 && initialPinchDist > 0) {\n")
        sb.append("        var dist = Math.hypot(\n")
        sb.append("            e.touches[0].clientX - e.touches[1].clientX,\n")
        sb.append("            e.touches[0].clientY - e.touches[1].clientY\n")
        sb.append("        );\n")
        sb.append("        var factor = dist / initialPinchDist;\n")
        sb.append("        setZoom(initialZoom * factor);\n")
        sb.append("        if (e.cancelable) e.preventDefault();\n")
        sb.append("    }\n")
        sb.append("}, { passive: false });\n\n")
        sb.append("document.addEventListener('touchend', function(e) {\n")
        sb.append("    if (e.touches.length < 2) { initialPinchDist = 0; }\n")
        sb.append("}, { passive: true });\n\n")
        sb.append("function selectCell(td) {\n")
        sb.append("    if (selectedCell) { selectedCell.classList.remove('selected-cell'); }\n")
        sb.append("    var prevCol = document.querySelector('th.col-header.active-header');\n")
        sb.append("    if (prevCol) prevCol.classList.remove('active-header');\n")
        sb.append("    var prevRow = document.querySelector('th.row-num.active-header');\n")
        sb.append("    if (prevRow) prevRow.classList.remove('active-header');\n\n")
        sb.append("    selectedCell = td;\n")
        sb.append("    if (td) {\n")
        sb.append("        td.classList.add('selected-cell');\n")
        sb.append("        var col = td.getAttribute('data-col');\n")
        sb.append("        var row = td.getAttribute('data-row');\n")
        sb.append("        var colHeader = document.querySelector('th.col-header[data-col=\"' + col + '\"]');\n")
        sb.append("        var rowHeader = document.querySelector('th.row-num[data-row=\"' + row + '\"]');\n")
        sb.append("        if (colHeader) colHeader.classList.add('active-header');\n")
        sb.append("        if (rowHeader) rowHeader.classList.add('active-header');\n\n")
        sb.append("        var coord = td.getAttribute('data-coord') || 'A1';\n")
        sb.append("        var val = td.innerText || '';\n")
        sb.append("        if (window.AndroidExcelBridge && window.AndroidExcelBridge.onCellSelected) {\n")
        sb.append("            window.AndroidExcelBridge.onCellSelected(coord, val);\n")
        sb.append("        }\n")
        sb.append("    }\n")
        sb.append("}\n\n")
        sb.append("document.addEventListener('click', function(e) {\n")
        sb.append("    var td = e.target.closest('td');\n")
        sb.append("    if (td) { selectCell(td); }\n")
        sb.append("});\n\n")
        sb.append("window.performExcelSearch = function(query) {\n")
        sb.append("    clearExcelSearch();\n")
        sb.append("    if (!query || query.length === 0) return;\n")
        sb.append("    var q = query.toLowerCase();\n")
        sb.append("    var allCells = document.querySelectorAll('td');\n")
        sb.append("    for (var i = 0; i < allCells.length; i++) {\n")
        sb.append("        var txt = (allCells[i].innerText || '').toLowerCase();\n")
        sb.append("        if (txt.indexOf(q) !== -1) {\n")
        sb.append("            allCells[i].classList.add('search-match');\n")
        sb.append("            searchMatches.push(allCells[i]);\n")
        sb.append("        }\n")
        sb.append("    }\n")
        sb.append("    if (searchMatches.length > 0) {\n")
        sb.append("        currentMatchIndex = 0;\n")
        sb.append("        highlightCurrentMatch(true);\n")
        sb.append("    }\n")
        sb.append("    if (window.AndroidExcelBridge && window.AndroidExcelBridge.onSearchResults) {\n")
        sb.append("        window.AndroidExcelBridge.onSearchResults(searchMatches.length > 0 ? 1 : 0, searchMatches.length);\n")
        sb.append("    }\n")
        sb.append("};\n\n")
        sb.append("window.navigateExcelSearch = function(direction) {\n")
        sb.append("    if (searchMatches.length === 0) return;\n")
        sb.append("    if (currentMatchIndex >= 0 && currentMatchIndex < searchMatches.length) {\n")
        sb.append("        searchMatches[currentMatchIndex].classList.remove('active-search-match');\n")
        sb.append("    }\n")
        sb.append("    currentMatchIndex += direction;\n")
        sb.append("    if (currentMatchIndex >= searchMatches.length) currentMatchIndex = 0;\n")
        sb.append("    if (currentMatchIndex < 0) currentMatchIndex = searchMatches.length - 1;\n")
        sb.append("    highlightCurrentMatch(true);\n")
        sb.append("    if (window.AndroidExcelBridge && window.AndroidExcelBridge.onSearchResults) {\n")
        sb.append("        window.AndroidExcelBridge.onSearchResults(currentMatchIndex + 1, searchMatches.length);\n")
        sb.append("    }\n")
        sb.append("};\n\n")
        sb.append("function highlightCurrentMatch(scrollToCenter) {\n")
        sb.append("    if (currentMatchIndex >= 0 && currentMatchIndex < searchMatches.length) {\n")
        sb.append("        var cell = searchMatches[currentMatchIndex];\n")
        sb.append("        cell.classList.add('active-search-match');\n")
        sb.append("        selectCell(cell);\n\n")
        sb.append("        if (scrollToCenter) {\n")
        sb.append("            try { cell.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'center' }); } catch (e) {}\n")
        sb.append("        }\n")
        sb.append("    }\n")
        sb.append("}\n\n")
        sb.append("window.clearExcelSearch = function() {\n")
        sb.append("    for (var i = 0; i < searchMatches.length; i++) {\n")
        sb.append("        searchMatches[i].classList.remove('search-match');\n")
        sb.append("        searchMatches[i].classList.remove('active-search-match');\n")
        sb.append("    }\n")
        sb.append("    searchMatches = [];\n")
        sb.append("    currentMatchIndex = -1;\n")
        sb.append("};\n")
        sb.append("</script>\n</body></html>")
        return sb.toString()
    }

    private fun getColumnLetter(colIndex: Int): String {
        var col = colIndex
        val sb = StringBuilder()
        while (col >= 0) {
            sb.insert(0, ('A'.code + (col % 26)).toChar())
            col = (col / 26) - 1
        }

        return sb.toString()
    }

    // ───────────────────────── Office Fallback View ─────────────────────────

    private fun displayOfficeFallback(title: String, subtitle: String? = null) {
        binding.rvDocContent.visibility = View.GONE
        binding.webViewDocViewer.visibility = View.GONE
        binding.layoutExcelViewer.visibility = View.GONE
        binding.layoutPresentationViewer.visibility = View.GONE
        binding.layoutOfficeFallback.visibility = View.VISIBLE
        binding.floatingDocControlCard.visibility = View.GONE
        binding.tvFallbackDocName.text = title
        binding.tvFallbackDocSize.text = subtitle ?: "This office format is best viewed with an external office viewer app."
        val docType = determineDocType()
        when (docType) {
            DocumentType.WORD -> {
                binding.ivFallbackDocIcon.setImageResource(R.drawable.ic_doc_word)
                binding.ivFallbackDocIcon.imageTintList = null
                binding.btnFallbackRetryConvert.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#185ABD"))
                binding.btnFallbackRetryConvert.text = "Convert Word to PDF & Read"
                binding.btnFallbackRetryConvert.visibility = View.VISIBLE
            }

            DocumentType.PPT -> {
                binding.ivFallbackDocIcon.setImageResource(R.drawable.ic_doc_ppt)
                binding.ivFallbackDocIcon.imageTintList = null
                binding.btnFallbackRetryConvert.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#D24726"))
                binding.btnFallbackRetryConvert.text = "Convert PPT to PDF & Read"
                binding.btnFallbackRetryConvert.visibility = View.VISIBLE
            }

            DocumentType.EXCEL -> {
                binding.ivFallbackDocIcon.setImageResource(R.drawable.ic_doc_excel)
                binding.ivFallbackDocIcon.imageTintList = null
                binding.btnFallbackRetryConvert.visibility = View.GONE
            }

            DocumentType.PDF -> {
                binding.ivFallbackDocIcon.setImageResource(R.drawable.ic_pdf)
                binding.ivFallbackDocIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
                binding.btnFallbackRetryConvert.visibility = View.GONE
            }

            else -> {
                binding.ivFallbackDocIcon.setImageResource(R.drawable.ic_doc_text)
                binding.ivFallbackDocIcon.imageTintList = null
                binding.btnFallbackRetryConvert.visibility = View.GONE
            }

        }

        binding.btnFallbackRetryConvert.setOnClickListener {
            loadDocumentContent(docType)
            convertCurrentDocumentToPdfOnDevice()
        }

        binding.btnFallbackOpenOffice.setOnClickListener {
            openInExternalOfficeApp()
        }

    }

    private fun escapeHtml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun escapeJs(text: String): String {
        return text.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "")
    }

    // 3. Excel XLSX Multi-Sheet & Shared Strings Parser

    private fun discoverXlsxSheets(): List<String> {
        val sheets = mutableListOf<String>()
        try {
            val stream = getStream() ?: return listOf("Sheet1")
            val zip = ZipInputStream(stream)
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "xl/workbook.xml") {
                    val factory = XmlPullParserFactory.newInstance()
                    factory.isNamespaceAware = false
                    val parser = factory.newPullParser()
                    parser.setInput(zip, "UTF-8")
                    var ev = parser.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        val tag = parser.name?.substringAfter(':') ?: ""
                        if (ev == XmlPullParser.START_TAG && tag == "sheet") {
                            val name = parser.getAttributeValue(null, "name")
                            if (!name.isNullOrBlank()) sheets.add(name)
                        }

                        ev = parser.next()
                    }

                    break
                }

                entry = zip.nextEntry
            }

            zip.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return if (sheets.isNotEmpty()) sheets else listOf("Sheet1")
    }

    private fun parseXlsxGrid(sheetIndex: Int): List<List<String>> {
        return try {
            val sharedStrings = mutableListOf<String>()
            val s1 = getStream()
            if (s1 != null) {
                val zip1 = ZipInputStream(s1)
                var entry = zip1.nextEntry
                while (entry != null) {
                    if (entry.name == "xl/sharedStrings.xml") {
                        val factory = XmlPullParserFactory.newInstance()
                        factory.isNamespaceAware = false
                        val parser = factory.newPullParser()
                        parser.setInput(zip1, "UTF-8")
                        var ev = parser.eventType
                        var isInsideT = false
                        val currentStr = StringBuilder()
                        while (ev != XmlPullParser.END_DOCUMENT) {
                            val tag = parser.name?.substringAfter(':') ?: ""
                            when (ev) {
                                XmlPullParser.START_TAG -> {
                                    if (tag == "t") {
                                        isInsideT = true
                                        currentStr.setLength(0)
                                    }

                                }

                                XmlPullParser.TEXT -> {
                                    if (isInsideT) currentStr.append(parser.text)
                                }

                                XmlPullParser.END_TAG -> {
                                    if (tag == "t") {
                                        isInsideT = false
                                        sharedStrings.add(currentStr.toString())
                                    }

                                }

                            }

                            ev = parser.next()
                        }

                        break
                    }

                    entry = zip1.nextEntry
                }

                zip1.close()
            }

            val targetSheetName = "xl/worksheets/sheet$sheetIndex.xml"
            val grid = mutableListOf<MutableList<String>>()
            val s2 = getStream()
            if (s2 != null) {
                val zip2 = ZipInputStream(s2)
                var entry = zip2.nextEntry
                var foundTarget = false
                while (entry != null) {
                    if (entry.name == targetSheetName || (!foundTarget && entry.name.startsWith("xl/worksheets/sheet"))) {
                        foundTarget = true
                        val factory = XmlPullParserFactory.newInstance()
                        factory.isNamespaceAware = false
                        val parser = factory.newPullParser()
                        parser.setInput(zip2, "UTF-8")
                        var ev = parser.eventType
                        var currentRowMap: MutableMap<Int, String>? = null
                        var currentCellCol = -1
                        var isStringCell = false
                        var isInsideV = false
                        var isInsideT = false
                        val currentVal = StringBuilder()
                        while (ev != XmlPullParser.END_DOCUMENT) {
                            val tag = parser.name?.substringAfter(':') ?: ""
                            when (ev) {
                                XmlPullParser.START_TAG -> {
                                    when (tag) {
                                        "row" -> currentRowMap = mutableMapOf()
                                        "c" -> {
                                            val typeAttr = parser.getAttributeValue(null, "t")
                                            isStringCell = typeAttr == "s"
                                            val cellRef = parser.getAttributeValue(null, "r") ?: ""
                                            currentCellCol = if (cellRef.isNotEmpty()) cellRefToCol(cellRef) else (currentCellCol + 1)
                                        }

                                        "v" -> {
                                            isInsideV = true
                                            currentVal.setLength(0)
                                        }

                                        "t" -> {
                                            isInsideT = true
                                            currentVal.setLength(0)
                                        }

                                    }

                                }

                                XmlPullParser.TEXT -> {
                                    if (isInsideV || isInsideT) currentVal.append(parser.text)
                                }

                                XmlPullParser.END_TAG -> {
                                    when (tag) {
                                        "v", "t" -> {
                                            isInsideV = false
                                            isInsideT = false
                                            val rawVal = currentVal.toString()
                                            val displayVal = if (isStringCell) {
                                                val idx = rawVal.toIntOrNull()
                                                if (idx != null && idx in 0 until sharedStrings.size) {
                                                    sharedStrings[idx]
                                                } else rawVal
                                            } else rawVal
                                            if (currentCellCol >= 0) {
                                                currentRowMap?.put(currentCellCol, displayVal)
                                            }

                                        }

                                        "row" -> {
                                            if (currentRowMap != null) {
                                                val maxCol = currentRowMap.keys.maxOrNull() ?: -1
                                                if (maxCol >= 0) {
                                                    val rowList = MutableList(maxCol + 1) { "" }

                                                    for ((idx, value) in currentRowMap) {
                                                        if (idx in 0..maxCol) rowList[idx] = value
                                                    }

                                                    if (rowList.any { it.isNotBlank() }) {
                                                        grid.add(rowList)
                                                    }

                                                }

                                                currentRowMap = null
                                                currentCellCol = -1
                                            }

                                        }

                                    }

                                }

                            }

                            ev = parser.next()
                        }

                        break
                    }

                    entry = zip2.nextEntry
                }

                zip2.close()
            }

            grid
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }

    }

    private fun cellRefToCol(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else break
        }

        return if (col > 0) col - 1 else 0
    }

    // 4. CSV Spreadsheet Parser

    private fun parseCsvGrid(): List<List<String>> {
        val grid = mutableListOf<List<String>>()
        try {
            val stream = getStream() ?: return emptyList()
            val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
            var line = reader.readLine()
            var count = 0
            while (line != null && count < 1000) {
                if (line.isNotBlank()) {
                    val delimiter = if (line.contains("\t")) "\t" else if (line.contains(";")) ";" else ","
                    val cells = line.split(delimiter).map { it.trim().trim('"', '\'') }

                    grid.add(cells)
                }

                line = reader.readLine()
                count++
            }

            reader.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return grid
    }

    // 5. Legacy Excel (.xls) Record Parser

    private fun parseLegacyXlsGrid(): List<List<String>> {
        val grid = mutableListOf<List<String>>()
        try {
            val bytes = cachedDocumentBytes ?: return emptyList()
            val row = mutableListOf<String>()
            val sb = StringBuilder()
            for (b in bytes) {
                val c = b.toInt().toChar()
                if (c in ' '..'~' || c.code > 127) {
                    sb.append(c)
                } else if (sb.length >= 2) {
                    row.add(sb.toString())
                    sb.setLength(0)
                    if (row.size >= 8) {
                        grid.add(row.toList())
                        row.clear()
                    }

                }

            }

            if (row.isNotEmpty()) grid.add(row)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return grid
    }

    // 6. Plain Text Parser

    private fun parsePlainText(): List<String> {
        return try {
            val stream = getStream() ?: return emptyList()
            val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
            val paragraphs = mutableListOf<String>()
            var line = reader.readLine()
            var count = 0
            while (line != null && count < 2500) {
                if (line.isNotBlank()) {
                    paragraphs.add(line.trim())
                }

                line = reader.readLine()
                count++
            }

            reader.close()
            paragraphs
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }

    }

    // --- Share & External Office Launchers ---

    private fun shareDocumentFile() {
        try {
            val shareUri = getShareableUri() ?: return
            val mime = getMimeTypeForDoc()
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, shareUri)
                putExtra(Intent.EXTRA_SUBJECT, docTitle)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(Intent.createChooser(shareIntent, "Share Document"))
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to share document: ${e.message}", Toast.LENGTH_SHORT).show()
        }

    }

    private fun openInExternalOfficeApp() {
        try {
            val viewUri = getShareableUri() ?: return
            val mime = getMimeTypeForDoc()
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(viewUri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(Intent.createChooser(viewIntent, "Open with Office App"))
        } catch (e: Exception) {
            Toast.makeText(this, "No external app installed for this file format", Toast.LENGTH_SHORT).show()
        }

    }

    private fun getShareableUri(): Uri? {
        val file = docFile
        if (file != null && file.exists()) {
            return try {
                FileProvider.getUriForFile(
                    this,
                    "${applicationContext.packageName}.fileprovider",
                    file
                )
            } catch (e: Exception) {
                Uri.fromFile(file)
            }

        }

        return docUri
    }

    private fun getMimeTypeForDoc(): String {
        val name = docTitle.lowercase(Locale.ROOT)
        return when {
            name.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            name.endsWith(".doc") -> "application/msword"
            name.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            name.endsWith(".xls") -> "application/vnd.ms-excel"
            name.endsWith(".csv") -> "text/csv"
            name.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            name.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
            name.endsWith(".txt") -> "text/plain"
            name.endsWith(".pdf") -> "application/pdf"
            else -> "*/*"
        }

    }


    override fun onDestroy() {
        super.onDestroy()
        cachedDocumentBytes = null
        try {
            binding.webViewSpreadsheet.stopLoading()
            binding.webViewSpreadsheet.destroy()
        } catch (_: Exception) {}
    }
}
