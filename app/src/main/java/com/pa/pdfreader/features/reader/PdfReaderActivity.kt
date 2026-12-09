package com.pa.pdfreader.features.reader

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import com.pa.pdfreader.core.ads.AdManager
import android.view.GestureDetector
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.pa.pdfreader.R
import com.pa.pdfreader.core.constants.AppConstants
import com.pa.pdfreader.core.ui.AttractiveProgressDialog
import com.pa.pdfreader.core.ui.SignatureView
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.repository.PdfRepository
import com.pa.pdfreader.databinding.ActivityPdfReaderBinding
import com.pa.pdfreader.databinding.DialogBookmarksBinding
import com.pa.pdfreader.databinding.DialogOutlineBinding
import com.pa.pdfreader.databinding.DialogPageJumpBinding
import com.pa.pdfreader.databinding.DialogReaderSettingsBinding
import com.pa.pdfreader.databinding.DialogSearchBinding
import com.pa.pdfreader.databinding.DialogSignatureBinding
import com.pa.pdfreader.engine.productivity.PdfProductivityEngine
import com.pa.pdfreader.engine.renderer.PdfOutlineEngine
import com.pa.pdfreader.engine.renderer.PdfRenderEngine
import com.pa.pdfreader.engine.renderer.PdfSearchEngine
import com.pa.pdfreader.features.reader.adapters.BookmarkAdapter
import com.pa.pdfreader.features.reader.adapters.OutlineAdapter
import com.pa.pdfreader.features.reader.adapters.PdfPageAdapter
import com.pa.pdfreader.features.reader.adapters.SearchAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PdfReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfReaderBinding
    private val progressDialog by lazy { AttractiveProgressDialog(this) }
    private lateinit var renderEngine: PdfRenderEngine
    private lateinit var repository: PdfRepository
    private val searchEngine = PdfSearchEngine()
    private val outlineEngine = PdfOutlineEngine()
    private val productivityEngine by lazy { PdfProductivityEngine(this) }

    private var pageAdapter: PdfPageAdapter? = null
    private var layoutManager: LinearLayoutManager? = null
    private var currentScale: Float = 1.0f
    private var pdfFile: File? = null
    private var isReadingNightMode = false
    private var isCurrentPageBookmarked = false
    private var currentPageIndex = 0
    private var isScreenKeptOn = false
    private var activeDrawingPad: SignatureView? = null

    // Hand Zooming & Gesture Detectors
    private lateinit var scaleGestureDetector: ScaleGestureDetector
    private lateinit var gestureDetector: GestureDetector

    companion object {
        fun start(
            context: Context,
            filePath: String?,
            uri: Uri? = null,
            initialPage: Int = 0,
            title: String? = null,
            originalPath: String? = null
        ) {
            val intent = Intent(context, PdfReaderActivity::class.java).apply {
                filePath?.let { putExtra(AppConstants.EXTRA_PDF_PATH, it) }
                uri?.let { putExtra(AppConstants.EXTRA_PDF_URI, it.toString()) }
                putExtra(AppConstants.EXTRA_START_PAGE, initialPage)
                title?.let { putExtra(AppConstants.EXTRA_PDF_TITLE, it) }
                originalPath?.let { putExtra(AppConstants.EXTRA_ORIGINAL_PATH, it) }
            }
            context.startActivity(intent)
        }

        fun start(context: Context, filePath: String, initialPage: Int = 0, title: String? = null) {
            start(context, filePath, null, initialPage, title, null)
        }

        fun start(context: Context, uri: Uri, title: String? = null) {
            start(context, null, uri, 0, title, null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPdfReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Give comfortable spacing at the top so the file name sits nicely below the status bar
        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { v, insets ->
            val statusBarInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            v.setPadding(0, statusBarInsets.top, 0, 0)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)

        renderEngine = PdfRenderEngine(this)
        repository = PdfRepository(this)

        setupZoomGestureDetection()
        setupListeners()
        AdManager.setupBannerAd(binding.readerAdContainer)
        loadPdfDocument()
    }

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDraggingZoom = false
    private var isDraggingSideScroller = false

    private fun applyCurrentScale() {
        if (currentScale <= 1.0f) {
            binding.rvPdfPages.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .translationX(0f)
                .translationY(0f)
                .setDuration(120)
                .start()
            pageAdapter?.setZoomFactor(currentScale)
        } else {
            pageAdapter?.setZoomFactor(1.0f)
            val maxTransX = (binding.rvPdfPages.width * (currentScale - 1f)) / 2f
            val maxTransY = (binding.rvPdfPages.height * (currentScale - 1f)) / 2f
            val clampedX = binding.rvPdfPages.translationX.coerceIn(-maxTransX, maxTransX)
            val clampedY = binding.rvPdfPages.translationY.coerceIn(-maxTransY, maxTransY)
            binding.rvPdfPages.animate()
                .scaleX(currentScale)
                .scaleY(currentScale)
                .translationX(clampedX)
                .translationY(clampedY)
                .setDuration(120)
                .start()
        }
        val percent = (currentScale * 100).toInt()
        binding.tvPageIndicator.text = "$percent%"
        binding.root.postDelayed({ updatePageIndicator(currentPageIndex) }, 800)
    }

    private fun setupZoomGestureDetection() {
        scaleGestureDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                binding.rvPdfPages.pivotX = detector.focusX
                binding.rvPdfPages.pivotY = detector.focusY
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val scaleFactor = detector.scaleFactor
                if (scaleFactor.isNaN() || scaleFactor.isInfinite() || scaleFactor <= 0f) return false

                // Standard PDF Reader Proportional Zoom: 0.40f (overview) up to 3.5f (magnification)
                currentScale = (currentScale * scaleFactor).coerceIn(0.40f, 3.5f)

                if (currentScale <= 1.0f) {
                    binding.rvPdfPages.scaleX = 1.0f
                    binding.rvPdfPages.scaleY = 1.0f
                    binding.rvPdfPages.translationX = 0f
                    binding.rvPdfPages.translationY = 0f
                    pageAdapter?.setZoomFactor(currentScale)
                } else {
                    pageAdapter?.setZoomFactor(1.0f)
                    binding.rvPdfPages.scaleX = currentScale
                    binding.rvPdfPages.scaleY = currentScale

                    val maxTransX = (binding.rvPdfPages.width * (currentScale - 1f)) / 2f
                    val maxTransY = (binding.rvPdfPages.height * (currentScale - 1f)) / 2f
                    binding.rvPdfPages.translationX = binding.rvPdfPages.translationX.coerceIn(-maxTransX, maxTransX)
                    binding.rvPdfPages.translationY = binding.rvPdfPages.translationY.coerceIn(-maxTransY, maxTransY)
                }

                val percent = (currentScale * 100).toInt()
                binding.tvPageIndicator.text = "$percent%"
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                super.onScaleEnd(detector)
                applyCurrentScale()
            }
        })

        // Double Tap: Toggles between 100% (fit width) and 200% (zoomed in)
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (currentScale > 1.05f) {
                    currentScale = 1.0f
                } else {
                    currentScale = 2.0f
                    binding.rvPdfPages.pivotX = e.x
                    binding.rvPdfPages.pivotY = e.y
                }
                applyCurrentScale()
                return true
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(ev)
        gestureDetector.onTouchEvent(ev)

        if (ev.pointerCount >= 2) {
            binding.rvPdfPages.requestDisallowInterceptTouchEvent(true)
            isDraggingZoom = false
            return true
        }

        if (currentScale > 1.05f) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = ev.rawX
                    lastTouchY = ev.rawY
                    isDraggingZoom = true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val newIndex = if (ev.actionIndex == 0) 1 else 0
                    if (newIndex < ev.pointerCount) {
                        lastTouchX = ev.getX(newIndex)
                        lastTouchY = ev.getY(newIndex)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isDraggingZoom && !scaleGestureDetector.isInProgress) {
                        val dx = ev.rawX - lastTouchX
                        val dy = ev.rawY - lastTouchY
                        lastTouchX = ev.rawX
                        lastTouchY = ev.rawY

                        val maxTransX = (binding.rvPdfPages.width * (currentScale - 1f)) / 2f
                        val maxTransY = (binding.rvPdfPages.height * (currentScale - 1f)) / 2f
                        val newTransX = (binding.rvPdfPages.translationX + dx).coerceIn(-maxTransX, maxTransX)
                        val newTransY = (binding.rvPdfPages.translationY + dy).coerceIn(-maxTransY, maxTransY)
                        binding.rvPdfPages.translationX = newTransX
                        binding.rvPdfPages.translationY = newTransY

                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDraggingZoom = false
                }
            }
        } else {
            binding.rvPdfPages.translationX = 0f
            binding.rvPdfPages.translationY = 0f
        }

        return super.dispatchTouchEvent(ev)
    }

        private fun setupListeners() {
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }

        // Top Toolbar Actions
        binding.btnTopShare.setOnClickListener {
            shareCurrentPdf()
        }
        binding.btnTopSettings.setOnClickListener {
            showReadingSettingsDialog()
        }

        // Bottom Bar Zoom Out (Allows zooming down to 40% proportional overview)
        binding.btnZoomOut.setOnClickListener {
            currentScale = (currentScale - 0.15f).coerceIn(0.40f, 3.5f)
            applyCurrentScale()
        }

        // Bottom Bar Zoom In
        binding.btnZoomIn.setOnClickListener {
            currentScale = (currentScale + 0.15f).coerceIn(0.40f, 3.5f)
            applyCurrentScale()
        }

        // Bottom Bar Page Indicator: Clickable to jump to any page
        binding.tvPageIndicator.setOnClickListener {
            showPageJumpDialog()
        }

        // Bottom Bar Reading Options: Share, Settings
        binding.btnReaderShare.setOnClickListener {
            shareCurrentPdf()
        }
        binding.btnReaderSettings.setOnClickListener {
            showReadingSettingsDialog()
        }

        layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        binding.rvPdfPages.layoutManager = layoutManager
        binding.rvPdfPages.setHasFixedSize(true)
        binding.rvPdfPages.setItemViewCacheSize(6)

        // Continuous vertical scroll detection
        binding.rvPdfPages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val lm = layoutManager ?: return
                val firstVisible = lm.findFirstVisibleItemPosition()
                if (firstVisible != RecyclerView.NO_POSITION && firstVisible != currentPageIndex) {
                    currentPageIndex = firstVisible
                    updatePageIndicator(currentPageIndex)
                    checkCurrentPageBookmark(currentPageIndex)

                    // Persist reading progress
                    pdfFile?.let { file ->
                        lifecycleScope.launch {
                            repository.updateReadingProgress(file.absolutePath, currentPageIndex)
                        }
                    }
                }
                updateSideScrollerHandle()
            }
        })
    }

    private fun loadPdfDocument() {
        binding.loadingIndicator.visibility = View.VISIBLE

        lifecycleScope.launch {
            val path = intent.getStringExtra(AppConstants.EXTRA_PDF_PATH)
            val uriStr = intent.getStringExtra(AppConstants.EXTRA_PDF_URI)
            val customTitle = intent.getStringExtra(AppConstants.EXTRA_PDF_TITLE)

            var opened = false
            var fileToRecord: File? = null

            // 1. Try opening via file path
            if (!path.isNullOrEmpty()) {
                val file = File(path)
                val cleanTitle = FileUtils.cleanDisplayName(customTitle ?: file.name)
                binding.toolbar.title = cleanTitle
                if (file.exists() && file.canRead()) {
                    opened = renderEngine.openFile(file)
                    if (opened) fileToRecord = file
                }
            }

            // 2. Fallback to Content Uri (vital for Android 11+ Scoped Storage)
            if (!opened && !uriStr.isNullOrEmpty()) {
                val uri = Uri.parse(uriStr)
                val cleanTitle = FileUtils.cleanDisplayName(customTitle ?: FileUtils.getFileName(this@PdfReaderActivity, uri))
                binding.toolbar.title = cleanTitle
                opened = renderEngine.openUri(this@PdfReaderActivity, uri)
                if (opened) fileToRecord = renderEngine.currentFile
            }

            // 3. Fallback: Copy to app internal cache
            if (!opened && !path.isNullOrEmpty()) {
                try {
                    val file = File(path)
                    val cached = FileUtils.copyFileToCache(this@PdfReaderActivity, file)
                    if (cached != null) {
                        opened = renderEngine.openFile(cached)
                        if (opened) fileToRecord = file
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            binding.loadingIndicator.visibility = View.GONE

            if (!opened || renderEngine.pageCount == 0) {
                Toast.makeText(this@PdfReaderActivity, "Failed to render PDF or empty file.", Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            pdfFile = fileToRecord ?: renderEngine.currentFile

            // Record in Recent Files database (use original document file if converted)
            val originalPath = intent.getStringExtra(AppConstants.EXTRA_ORIGINAL_PATH)
            val fileForRecent = if (!originalPath.isNullOrEmpty() && File(originalPath).exists()) {
                File(originalPath)
            } else {
                pdfFile
            }

            val startPage = intent.getIntExtra(AppConstants.EXTRA_START_PAGE, 0)
                .coerceIn(0, renderEngine.pageCount - 1)
            currentPageIndex = startPage
            fileForRecent?.let { repository.recordOpenedFile(it, renderEngine.pageCount, startPage) }

            // Setup Continuous Vertical Page Adapter
            pageAdapter = PdfPageAdapter(
                renderEngine = renderEngine,
                scope = lifecycleScope,
                isNightMode = isReadingNightMode
            )
            val orig = (originalPath ?: intent.getStringExtra(AppConstants.EXTRA_PDF_TITLE) ?: pdfFile?.name ?: "").lowercase(java.util.Locale.ROOT)
            val isWord = orig.endsWith(".doc") || orig.endsWith(".docx") || orig.contains("word")
            pageAdapter?.isWordDocument = isWord
            binding.rvPdfPages.adapter = pageAdapter

            // Apply plain white theme (or night mode if chosen)
            applyNightModeTheme(isReadingNightMode)

            // Scroll to initial page
            if (startPage > 0) {
                layoutManager?.scrollToPositionWithOffset(startPage, 0)
            }

            updatePageIndicator(currentPageIndex)
            setupSideScrollerDrag()
            checkCurrentPageBookmark(currentPageIndex)
        }
    }

    private suspend fun ensureLocalFile(): File? = withContext(Dispatchers.IO) {
        if (pdfFile != null && pdfFile!!.exists()) {
            return@withContext pdfFile
        }
        val uriStr = intent.getStringExtra(AppConstants.EXTRA_PDF_URI)
        if (uriStr != null) {
            try {
                val uri = Uri.parse(uriStr)
                val cached = FileUtils.copyUriToCache(this@PdfReaderActivity, uri)
                pdfFile = cached
                return@withContext cached
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return@withContext null
    }

    /**
     * Option: Save PDF to device Downloads storage with custom chosen name.
     */
    fun saveCurrentPdfToDevice() {
        lifecycleScope.launch {
            val source = ensureLocalFile()
            if (source == null || !source.exists()) {
                Toast.makeText(this@PdfReaderActivity, "Cannot save: file inaccessible", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val cleanBase = FileUtils.cleanDisplayName(source.name)
            val defaultName = if (cleanBase.endsWith(".pdf", ignoreCase = true)) {
                cleanBase.substring(0, cleanBase.length - 4)
            } else {
                cleanBase
            }

            val container = LinearLayout(this@PdfReaderActivity).apply {
                orientation = LinearLayout.VERTICAL
                val pad = (20 * resources.displayMetrics.density).toInt()
                setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, 0)
            }

            val textInputLayout = com.google.android.material.textfield.TextInputLayout(
                this@PdfReaderActivity, null, com.google.android.material.R.attr.textInputOutlinedStyle
            ).apply {
                hint = "File Name"
                suffixText = ".pdf"
                setBoxCornerRadii(
                    12 * resources.displayMetrics.density,
                    12 * resources.displayMetrics.density,
                    12 * resources.displayMetrics.density,
                    12 * resources.displayMetrics.density
                )
            }

            val editText = com.google.android.material.textfield.TextInputEditText(textInputLayout.context).apply {
                setText(defaultName)
                setSingleLine(true)
                setSelectAllOnFocus(true)
            }
            textInputLayout.addView(editText)
            container.addView(textInputLayout)

            MaterialAlertDialogBuilder(this@PdfReaderActivity)
                .setTitle("Download PDF")
                .setMessage("Save PDF to your phone's Downloads with your custom name:")
                .setView(container)
                .setPositiveButton("Download") { dialog, _ ->
                    val chosen = editText.text?.toString()?.trim()
                    val finalName = if (!chosen.isNullOrBlank()) chosen else defaultName
                    performPdfDownload(source, finalName)
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun performPdfDownload(source: File, finalName: String) {
        progressDialog.show("Downloading PDF", "Saving to Downloads: 0% to 100%")
        lifecycleScope.launch {
            val targetFile = withContext(Dispatchers.IO) {
                FileUtils.saveFileToPublicDownloads(this@PdfReaderActivity, source, finalName)
            }
            if (targetFile != null && targetFile.exists()) {
                progressDialog.completeAndDismiss {
                    Toast.makeText(this@PdfReaderActivity, "Saved to Downloads: ${targetFile.name}", Toast.LENGTH_LONG).show()
                }
            } else {
                progressDialog.dismiss()
                Toast.makeText(this@PdfReaderActivity, "Saved to cache: ${source.name}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Option: Share current PDF via Android system share sheet.
     */
    fun shareCurrentPdf() {
        lifecycleScope.launch {
            val file = ensureLocalFile()
            if (file == null || !file.exists()) {
                Toast.makeText(this@PdfReaderActivity, "Cannot share: file inaccessible", Toast.LENGTH_SHORT).show()
                return@launch
            }
            try {
                val authority = "${packageName}.fileprovider"
                val uri = FileProvider.getUriForFile(this@PdfReaderActivity, authority, file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = AppConstants.MIME_TYPE_PDF
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Share PDF Document"))
            } catch (e: Exception) {
                Toast.makeText(this@PdfReaderActivity, "Could not share file: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Option: Reading Settings dialog (Night mode, Keep screen on, Jump to page).
     */
    private fun showReadingSettingsDialog() {
        val dialog = BottomSheetDialog(this)
        val dialogBinding = DialogReaderSettingsBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.switchNightMode.isChecked = isReadingNightMode
        dialogBinding.switchNightMode.setOnCheckedChangeListener { _, _ ->
            toggleReadingNightMode()
        }

        dialogBinding.switchKeepScreenOn.isChecked = isScreenKeptOn
        dialogBinding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            isScreenKeptOn = isChecked
            if (isChecked) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                Toast.makeText(this, "Screen kept awake", Toast.LENGTH_SHORT).show()
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        dialogBinding.tvCurrentPageInfo.text = "Page ${currentPageIndex + 1} of ${renderEngine.pageCount}"
        dialogBinding.btnSettingJumpPage.setOnClickListener {
            dialog.dismiss()
            showPageJumpDialog()
        }

        dialogBinding.btnCloseSettings.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    /**
     * Option: Digital Signature Dialog.
     */
    private fun showSignatureDialog() {
        val total = renderEngine.pageCount
        if (total <= 0) return

        val dialog = AlertDialog.Builder(this).create()
        val dialogBinding = DialogSignatureBinding.inflate(layoutInflater)
        dialog.setView(dialogBinding.root)

        val signaturePad = SignatureView(this)
        dialogBinding.signaturePadContainer.addView(signaturePad)

        dialogBinding.colorBlack.setOnClickListener {
            signaturePad.setStrokeColor(Color.BLACK)
        }
        dialogBinding.colorBlue.setOnClickListener {
            signaturePad.setStrokeColor(Color.parseColor("#1976D2"))
        }
        dialogBinding.colorRed.setOnClickListener {
            signaturePad.setStrokeColor(ContextCompat.getColor(this, R.color.app_primary))
        }

        dialogBinding.btnClearSignature.setOnClickListener {
            signaturePad.clear()
            dialogBinding.tvSignPlaceholder.visibility = View.VISIBLE
        }

        dialogBinding.btnCancelSignature.setOnClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnApplySignature.setOnClickListener {
            val bmp = signaturePad.exportBitmap()
            if (bmp == null || !signaturePad.hasSignature) {
                Toast.makeText(this, "Please draw a signature first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()
            applySignatureToPage(bmp, currentPageIndex + 1)
        }

        dialog.show()
    }

    private fun applySignatureToPage(signatureBmp: Bitmap, pageNumber: Int) {
        binding.loadingIndicator.visibility = View.VISIBLE
        lifecycleScope.launch {
            val source = ensureLocalFile()
            if (source == null) {
                binding.loadingIndicator.visibility = View.GONE
                Toast.makeText(this@PdfReaderActivity, "Cannot sign: file inaccessible", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val outputFile = FileUtils.createTempPdfFile(this@PdfReaderActivity, "Signed")
            val success = productivityEngine.addSignature(
                sourceFile = source,
                outputFile = outputFile,
                signatureBitmap = signatureBmp,
                targetPageNumber = pageNumber,
                posX = 100f,
                posY = 100f,
                width = 200f,
                height = 100f
            )

            binding.loadingIndicator.visibility = View.GONE
            if (success && outputFile.exists()) {
                pdfFile = outputFile
                renderEngine.openFile(outputFile)
                pageAdapter?.notifyDataSetChanged()
                Toast.makeText(this@PdfReaderActivity, "Signature added to Page $pageNumber!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@PdfReaderActivity, "Failed to apply signature", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Option: Freehand Draw Mode over current page.
     */
    private fun startDrawingMode() {
        if (renderEngine.pageCount <= 0) return

        binding.layoutDrawingOverlay.visibility = View.VISIBLE
        binding.tvDrawingPageTitle.text = "Draw: Page ${currentPageIndex + 1}"

        val drawingPad = SignatureView(this).apply {
            setStrokeWidth(8f)
            setStrokeColor(Color.BLACK)
        }
        activeDrawingPad = drawingPad
        binding.drawingCanvasContainer.removeAllViews()
        binding.drawingCanvasContainer.addView(drawingPad)

        binding.drawColorBlack.setOnClickListener {
            drawingPad.setStrokeColor(Color.BLACK)
            drawingPad.setStrokeWidth(8f)
        }
        binding.drawColorRed.setOnClickListener {
            drawingPad.setStrokeColor(ContextCompat.getColor(this, R.color.app_primary))
            drawingPad.setStrokeWidth(8f)
        }
        binding.drawColorBlue.setOnClickListener {
            drawingPad.setStrokeColor(Color.parseColor("#1976D2"))
            drawingPad.setStrokeWidth(8f)
        }
        binding.drawColorYellow.setOnClickListener {
            // Semi-transparent yellow highlighter
            drawingPad.setStrokeColor(Color.parseColor("#80FDD835"))
            drawingPad.setStrokeWidth(24f)
        }

        binding.btnClearDrawing.setOnClickListener {
            drawingPad.clear()
        }

        binding.btnCancelDrawing.setOnClickListener {
            binding.layoutDrawingOverlay.visibility = View.GONE
            binding.drawingCanvasContainer.removeAllViews()
            activeDrawingPad = null
        }

        binding.btnApplyDrawing.setOnClickListener {
            val bmp = drawingPad.exportBitmap()
            binding.layoutDrawingOverlay.visibility = View.GONE
            binding.drawingCanvasContainer.removeAllViews()
            activeDrawingPad = null

            if (bmp == null || !drawingPad.hasSignature) {
                return@setOnClickListener
            }

            applyDrawingToPage(bmp, currentPageIndex + 1)
        }
    }

    private fun applyDrawingToPage(drawingBmp: Bitmap, pageNumber: Int) {
        binding.loadingIndicator.visibility = View.VISIBLE
        lifecycleScope.launch {
            val source = ensureLocalFile()
            if (source == null) {
                binding.loadingIndicator.visibility = View.GONE
                Toast.makeText(this@PdfReaderActivity, "Cannot draw: file inaccessible", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val outputFile = FileUtils.createTempPdfFile(this@PdfReaderActivity, "Annotated")
            val success = productivityEngine.addDrawingAnnotation(
                sourceFile = source,
                outputFile = outputFile,
                drawingBitmap = drawingBmp,
                targetPageNumber = pageNumber
            )

            binding.loadingIndicator.visibility = View.GONE
            if (success && outputFile.exists()) {
                pdfFile = outputFile
                renderEngine.openFile(outputFile)
                pageAdapter?.notifyDataSetChanged()
                Toast.makeText(this@PdfReaderActivity, "Drawing applied to Page $pageNumber!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@PdfReaderActivity, "Failed to save drawing annotation", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSideScrollerDrag() {
        val container = binding.sideScrollContainer
        val handleBox = binding.sideScrollBox

        var touchDownY = 0f
        var initialHandleY = 0f

        val touchListener = View.OnTouchListener { v, event ->
            val total = renderEngine.pageCount
            if (total <= 1) return@OnTouchListener false

            val containerLocation = IntArray(2)
            container.getLocationOnScreen(containerLocation)
            val containerScreenY = containerLocation[1]
            val containerHeight = container.height - handleBox.height

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDraggingSideScroller = true
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    binding.rvPdfPages.requestDisallowInterceptTouchEvent(true)
                    handleBox.animate().scaleX(1.10f).scaleY(1.10f).setDuration(80).start()

                    touchDownY = event.rawY
                    initialHandleY = handleBox.y

                    if (v == container && containerHeight > 0) {
                        val touchY = (event.rawY - containerScreenY - handleBox.height / 2f).coerceIn(0f, containerHeight.toFloat())
                        handleBox.y = touchY
                        initialHandleY = touchY
                        val progressFraction = touchY / containerHeight.toFloat()
                        val targetPageIndex = (progressFraction * (total - 1)).toInt().coerceIn(0, total - 1)
                        if (targetPageIndex != currentPageIndex) {
                            currentPageIndex = targetPageIndex
                            layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                            updatePageIndicator(currentPageIndex)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    binding.rvPdfPages.requestDisallowInterceptTouchEvent(true)
                    if (containerHeight > 0) {
                        val deltaY = event.rawY - touchDownY
                        val newY = (initialHandleY + deltaY).coerceIn(0f, containerHeight.toFloat())
                        handleBox.y = newY

                        val progressFraction = newY / containerHeight.toFloat()
                        val targetPageIndex = (progressFraction * (total - 1)).toInt().coerceIn(0, total - 1)
                        if (targetPageIndex != currentPageIndex) {
                            currentPageIndex = targetPageIndex
                            layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                            updatePageIndicator(currentPageIndex)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDraggingSideScroller = false
                    handleBox.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start()
                    v.parent.requestDisallowInterceptTouchEvent(false)
                    binding.rvPdfPages.requestDisallowInterceptTouchEvent(false)
                    true
                }
                else -> false
            }
        }

        handleBox.setOnTouchListener(touchListener)
        container.setOnTouchListener(touchListener)
    }

    private fun updateSideScrollerHandle() {
        if (isDraggingSideScroller) return
        val total = renderEngine.pageCount
        if (total <= 1) return

        val container = binding.sideScrollContainer
        val handleBox = binding.sideScrollBox
        val containerHeight = container.height - handleBox.height

        if (containerHeight > 0) {
            val fraction = currentPageIndex.toFloat() / (total - 1).toFloat()
            handleBox.y = fraction * containerHeight
        }
    }

    private fun updatePageIndicator(pageIndex: Int) {
        val total = renderEngine.pageCount
        val display = "${pageIndex + 1} / $total"
        binding.tvPageIndicator.text = display
        binding.tvSidePageNumber.text = display
    }

    private fun checkCurrentPageBookmark(pageIndex: Int) {
        val file = pdfFile ?: return
        lifecycleScope.launch {
            isCurrentPageBookmarked = repository.isBookmarked(file.absolutePath, pageIndex + 1)
            invalidateOptionsMenu()
        }
    }

    private fun toggleBookmark() {
        val file = pdfFile ?: return
        val pageNumber = currentPageIndex + 1
        lifecycleScope.launch {
            val bookmarked = repository.toggleBookmark(
                filePath = file.absolutePath,
                pageNumber = pageNumber,
                title = "Page $pageNumber"
            )
            isCurrentPageBookmarked = bookmarked
            invalidateOptionsMenu()
            val msg = if (bookmarked) "Page $pageNumber Bookmarked" else "Bookmark Removed"
            Toast.makeText(this@PdfReaderActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleReadingNightMode() {
        isReadingNightMode = !isReadingNightMode
        applyNightModeTheme(isReadingNightMode)
        pageAdapter?.updateNightMode(isReadingNightMode)
        invalidateOptionsMenu()
    }

    private fun applyNightModeTheme(isNight: Boolean) {
        val darkBg = Color.parseColor("#121212")
        val darkCardBg = Color.parseColor("#1E293B")
        val textPrimaryColor = ContextCompat.getColor(this, R.color.text_primary)

        if (isNight) {
            binding.readerRoot.setBackgroundColor(darkBg)
            binding.readerContentFrame.setBackgroundColor(darkBg)
            binding.rvPdfPages.setBackgroundColor(darkBg)
            binding.appBarLayout.setBackgroundColor(darkBg)
            binding.toolbar.setBackgroundColor(darkBg)
            binding.toolbar.setTitleTextColor(Color.WHITE)
            binding.toolbar.navigationIcon?.setTint(Color.WHITE)
            binding.btnTopShare.imageTintList = ColorStateList.valueOf(Color.WHITE)
            binding.btnTopSettings.imageTintList = ColorStateList.valueOf(Color.WHITE)
            binding.floatingControlCard.setCardBackgroundColor(darkCardBg)
            binding.floatingControlCard.strokeColor = Color.parseColor("#334155")
        } else {
            // Pristine, minimalist plain white canvas and clean white toolbar
            binding.readerRoot.setBackgroundColor(Color.WHITE)
            binding.readerContentFrame.setBackgroundColor(Color.WHITE)
            binding.rvPdfPages.setBackgroundColor(Color.WHITE)
            binding.appBarLayout.setBackgroundColor(Color.WHITE)
            binding.toolbar.setBackgroundColor(Color.WHITE)
            binding.toolbar.setTitleTextColor(textPrimaryColor)
            binding.toolbar.navigationIcon?.setTint(textPrimaryColor)
            binding.btnTopShare.imageTintList = ColorStateList.valueOf(textPrimaryColor)
            binding.btnTopSettings.imageTintList = ColorStateList.valueOf(textPrimaryColor)
            binding.floatingControlCard.setCardBackgroundColor(Color.WHITE)
            binding.floatingControlCard.strokeColor = ContextCompat.getColor(this, R.color.border_light)
        }
    }

    private fun showPageJumpDialog() {
        val total = renderEngine.pageCount
        if (total <= 1) return

        val dialogBinding = DialogPageJumpBinding.inflate(layoutInflater)
        dialogBinding.tvJumpSubtitle.text = "Enter page number (1 - $total)"
        dialogBinding.etPageNumber.setText("${currentPageIndex + 1}")

        AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setPositiveButton("Go") { _, _ ->
                val input = dialogBinding.etPageNumber.text.toString().trim()
                val target = input.toIntOrNull()
                if (target != null && target in 1..total) {
                    currentPageIndex = target - 1
                    layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                    updatePageIndicator(currentPageIndex)
                } else {
                    Toast.makeText(this, "Please enter a valid page number between 1 and $total", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showOutlineDialog() {
        val file = pdfFile ?: return
        val dialog = BottomSheetDialog(this)
        val dialogBinding = DialogOutlineBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        lifecycleScope.launch {
            val outlines = outlineEngine.extractOutline(file)
            if (outlines.isEmpty()) {
                dialogBinding.tvEmptyOutline.visibility = View.VISIBLE
            } else {
                dialogBinding.tvEmptyOutline.visibility = View.GONE
                dialogBinding.rvOutline.adapter = OutlineAdapter(outlines) { targetPage ->
                    dialog.dismiss()
                    if (targetPage in 1..renderEngine.pageCount) {
                        currentPageIndex = targetPage - 1
                        layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                        updatePageIndicator(currentPageIndex)
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showBookmarksDialog() {
        val file = pdfFile ?: return
        val dialog = BottomSheetDialog(this)
        val dialogBinding = DialogBookmarksBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        val adapter = BookmarkAdapter(
            items = emptyList(),
            onBookmarkClicked = { pageNumber ->
                dialog.dismiss()
                currentPageIndex = pageNumber - 1
                layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                updatePageIndicator(currentPageIndex)
            },
            onDeleteClicked = { bookmark ->
                lifecycleScope.launch {
                    repository.toggleBookmark(file.absolutePath, bookmark.pageNumber, bookmark.title)
                    checkCurrentPageBookmark(currentPageIndex)
                }
            }
        )
        dialogBinding.rvBookmarks.adapter = adapter

        repository.getBookmarks(file.absolutePath).observe(this) { bookmarks ->
            if (bookmarks.isEmpty()) {
                dialogBinding.tvEmptyBookmarks.visibility = View.VISIBLE
            } else {
                dialogBinding.tvEmptyBookmarks.visibility = View.GONE
                adapter.updateList(bookmarks)
            }
        }

        dialog.show()
    }

    private fun showSearchDialog() {
        val file = pdfFile ?: return
        val dialog = BottomSheetDialog(this)
        val dialogBinding = DialogSearchBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.btnDoSearch.setOnClickListener {
            val query = dialogBinding.etSearchQuery.text.toString().trim()
            if (query.isEmpty()) return@setOnClickListener

            dialogBinding.searchProgressBar.visibility = View.VISIBLE
            dialogBinding.tvResultsSummary.visibility = View.GONE

            lifecycleScope.launch {
                val results = searchEngine.searchInPdf(file, query)
                dialogBinding.searchProgressBar.visibility = View.GONE
                dialogBinding.tvResultsSummary.visibility = View.VISIBLE
                dialogBinding.tvResultsSummary.text = "Found ${results.size} matches for \"$query\""

                dialogBinding.rvSearchResults.adapter = SearchAdapter(results) { match ->
                    dialog.dismiss()
                    currentPageIndex = match.pageIndex
                    layoutManager?.scrollToPositionWithOffset(currentPageIndex, 0)
                    updatePageIndicator(currentPageIndex)
                }
            }
        }

        dialog.show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_pdf_reader, menu)
        val bookmarkItem = menu.findItem(R.id.action_bookmark)
        if (isCurrentPageBookmarked) {
            bookmarkItem.setIcon(R.drawable.ic_bookmark)
            bookmarkItem.title = "Bookmarked"
        } else {
            bookmarkItem.setIcon(R.drawable.ic_bookmark_border)
            bookmarkItem.title = "Bookmark Page"
        }

        val nightModeItem = menu.findItem(R.id.action_night_mode)
        if (isReadingNightMode) {
            nightModeItem.setIcon(R.drawable.ic_light_mode)
            nightModeItem.title = "Day Mode"
        } else {
            nightModeItem.setIcon(R.drawable.ic_dark_mode)
            nightModeItem.title = "Night Mode"
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_bookmark -> {
                toggleBookmark()
                true
            }
            R.id.action_night_mode -> {
                toggleReadingNightMode()
                true
            }
            R.id.action_search -> {
                showSearchDialog()
                true
            }
            R.id.action_outline -> {
                showOutlineDialog()
                true
            }
            R.id.action_view_bookmarks -> {
                showBookmarksDialog()
                true
            }
            R.id.action_jump_page -> {
                showPageJumpDialog()
                true
            }
            R.id.action_share -> {
                shareCurrentPdf()
                true
            }
            R.id.action_download -> {
                saveCurrentPdfToDevice()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        renderEngine.clearCache()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        renderEngine.clearCache()
    }

    override fun onDestroy() {
        super.onDestroy()
        renderEngine.close()
    }
}
