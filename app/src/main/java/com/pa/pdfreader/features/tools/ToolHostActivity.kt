package com.pa.pdfreader.features.tools







import android.animation.ValueAnimator



import android.content.ClipData



import android.content.ClipboardManager



import android.content.Context



import android.content.Intent



import android.graphics.Color



import android.net.Uri



import android.os.Bundle



import android.view.Gravity



import android.view.View



import android.view.animation.DecelerateInterpolator



import android.graphics.Typeface



import android.widget.ImageView



import androidx.core.content.ContextCompat







import android.widget.CheckBox







import android.widget.EditText







import android.widget.LinearLayout







import android.widget.TextView







import android.widget.Toast







import androidx.activity.result.contract.ActivityResultContracts







import androidx.appcompat.app.AppCompatActivity







import androidx.core.content.FileProvider







import androidx.lifecycle.lifecycleScope







import com.google.android.material.button.MaterialButton



import com.google.android.material.dialog.MaterialAlertDialogBuilder



import java.util.Locale







import com.google.android.material.slider.Slider







import com.pa.pdfreader.R







import com.pa.pdfreader.core.constants.AppConstants







import com.pa.pdfreader.core.ui.SignatureView







import com.pa.pdfreader.core.utils.FileUtils







import com.pa.pdfreader.core.utils.LocalDocConverter







import java.io.FileInputStream







import com.pa.pdfreader.data.models.PdfToolsRegistry







import com.pa.pdfreader.databinding.ActivityToolHostBinding







import com.pa.pdfreader.engine.conversion.PdfConversionEngine







import com.pa.pdfreader.engine.management.PdfManagementEngine







import com.pa.pdfreader.engine.productivity.PdfProductivityEngine







import com.pa.pdfreader.engine.scanner.DocumentScannerEngine







import com.pa.pdfreader.features.reader.PdfReaderActivity



import com.pa.pdfreader.features.reader.DocViewerActivity







import kotlinx.coroutines.Dispatchers







import kotlinx.coroutines.launch







import kotlinx.coroutines.withContext







import java.io.File







class ToolHostActivity : AppCompatActivity() {







    private lateinit var binding: ActivityToolHostBinding







    private lateinit var managementEngine: PdfManagementEngine







    private lateinit var conversionEngine: PdfConversionEngine







    private lateinit var productivityEngine: PdfProductivityEngine







    private var scannerEngine: DocumentScannerEngine? = null







    private var toolId: String = ""







    private var selectedFiles = mutableListOf<File>()







    private var lastResultFile: File? = null







    // Dynamic UI References







    private var etStartPage: EditText? = null







    private var etEndPage: EditText? = null







    private var etPassword: EditText? = null







    private var etWatermark: EditText? = null







    private var etRawText: EditText? = null







    private var sliderQuality: Slider? = null







    private var signaturePad: SignatureView? = null







    private var cbFitA4: CheckBox? = null







    private val pickSinglePdfLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->







        uri?.let {







            lifecycleScope.launch(Dispatchers.IO) {







                val cached = FileUtils.copyUriToCache(this@ToolHostActivity, it)







                selectedFiles.clear()







                selectedFiles.add(cached)







                withContext(Dispatchers.Main) {







                    onSinglePdfSelected(cached)







                }







            }







        }







    }







    private val pickMultiplePdfsLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->







        if (uris.isNotEmpty()) {







            lifecycleScope.launch(Dispatchers.IO) {







                selectedFiles.clear()







                uris.forEach { uri ->







                    selectedFiles.add(FileUtils.copyUriToCache(this@ToolHostActivity, uri))







                }







                withContext(Dispatchers.Main) {







                    onMultiplePdfsSelected(selectedFiles)







                }







            }







        }







    }







    private val pickMultipleImagesLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->







        if (uris.isNotEmpty()) {







            lifecycleScope.launch(Dispatchers.IO) {







                selectedFiles.clear()







                uris.forEach { uri ->







                    selectedFiles.add(FileUtils.copyUriToCache(this@ToolHostActivity, uri))







                }







                withContext(Dispatchers.Main) {







                    onMultipleImagesSelected(selectedFiles)







                }







            }







        }







    }







    private val scannerLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->







        val scanningResult = scannerEngine?.parseResult(result.resultCode, result.data)







        if (scanningResult != null) {







            val pdfUri = scanningResult.pdf?.uri







            if (pdfUri != null) {







                lifecycleScope.launch(Dispatchers.IO) {







                    val localPdf = FileUtils.copyUriToCache(this@ToolHostActivity, pdfUri, "Scanned_Doc.pdf")







                    withContext(Dispatchers.Main) {







                        showSuccessResult(localPdf, "Document Scanned Successfully", "${scanningResult.pages?.size ?: 1} pages scanned to PDF.")







                    }







                }







            } else {







                Toast.makeText(this, "Scan completed with no PDF generated.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    companion object {







        fun start(context: Context, toolId: String) {







            val intent = Intent(context, ToolHostActivity::class.java).apply {







                putExtra(AppConstants.EXTRA_TOOL_TYPE, toolId)







            }







            context.startActivity(intent)







        }







    }







    override fun onCreate(savedInstanceState: Bundle?) {







        super.onCreate(savedInstanceState)







        binding = ActivityToolHostBinding.inflate(layoutInflater)







        setContentView(binding.root)







        toolId = intent.getStringExtra(AppConstants.EXTRA_TOOL_TYPE) ?: PdfToolsRegistry.TOOL_MERGE







        managementEngine = PdfManagementEngine(this)







        conversionEngine = PdfConversionEngine(this)







        productivityEngine = PdfProductivityEngine(this)







        scannerEngine = DocumentScannerEngine(this)







        setupToolbar()







        configureToolUi()







    }







    private fun setupToolbar() {







        binding.toolToolbar.setNavigationOnClickListener { finish() }







        binding.btnDownloadResult.setOnClickListener {



            lastResultFile?.let { file ->



                promptDownloadWithCustomName(file)



            }



        }







        binding.btnOpenResult.setOnClickListener {



            lastResultFile?.let { file ->



                if (file.name.endsWith(".docx", ignoreCase = true) || file.name.endsWith(".doc", ignoreCase = true)) {



                    DocViewerActivity.start(this, file.absolutePath, null, title = file.name)



                } else {



                    PdfReaderActivity.start(this, file.absolutePath)



                }



            }



        }







        binding.btnShareResult.setOnClickListener {







            lastResultFile?.let { shareFile(it) }







        }







    }







        private fun configureToolUi() {



        val tool = PdfToolsRegistry.allTools.find { it.id == toolId }



        binding.toolToolbar.title = tool?.title ?: "PDF Tool"



        binding.tvToolHeaderTitle.text = tool?.title ?: "Tool"



        binding.tvToolHeaderDesc.text = tool?.description ?: ""







        binding.layoutDynamicInputs.removeAllViews()







        when (toolId) {



            PdfToolsRegistry.TOOL_MERGE -> setupMergeUi()



            PdfToolsRegistry.TOOL_SPLIT -> setupSplitUi()



            PdfToolsRegistry.TOOL_COMPRESS -> setupCompressUi()



            PdfToolsRegistry.TOOL_ROTATE -> setupRotateUi()



            PdfToolsRegistry.TOOL_PROTECT -> setupProtectUi()



            PdfToolsRegistry.TOOL_IMAGE_TO_PDF -> setupImageToPdfUi()



            PdfToolsRegistry.TOOL_PDF_TO_IMAGE -> setupPdfToImageUi()



            PdfToolsRegistry.TOOL_TEXT_TO_PDF -> setupTextToPdfUi()



            PdfToolsRegistry.TOOL_PDF_TO_TEXT -> setupPdfToTextUi()



            PdfToolsRegistry.TOOL_SCANNER -> setupScannerUi()



            PdfToolsRegistry.TOOL_SIGNATURE -> setupSignatureUi()



            PdfToolsRegistry.TOOL_WATERMARK -> setupWatermarkUi()



            PdfToolsRegistry.TOOL_PAGE_NUMBERS -> setupPageNumbersUi()



            PdfToolsRegistry.TOOL_EXTRACT_IMAGES -> setupExtractImagesUi()



            PdfToolsRegistry.TOOL_WORD_TO_PDF -> setupWordToPdfUi()



            PdfToolsRegistry.TOOL_PDF_TO_WORD -> setupPdfToWordUi()



            PdfToolsRegistry.TOOL_PPT_TO_WORD -> setupPptToWordUi()



            PdfToolsRegistry.TOOL_PPT_TO_PDF -> setupPptToPdfUi()



            PdfToolsRegistry.TOOL_EXCEL_TO_PDF -> setupExcelToPdfUi()



            else -> setupGenericToolUi()



        }



    }







    private val mergeFileList = mutableListOf<File>()







    private fun setupMergeUi() {



        mergeFileList.clear()



        binding.tvToolHeaderTitle.text = "Merge PDF"



        binding.tvToolHeaderDesc.text = "Combine multiple PDF documents into one single file"



        renderMergeUi()



    }







    private fun renderMergeUi() {



        binding.layoutDynamicInputs.removeAllViews()







        if (mergeFileList.isEmpty()) {



            val emptyTv = TextView(this).apply {



                text = "Select 2 or more PDF documents from your phone storage to combine into one."



                setPadding(0, 0, 0, 16)



                setTextColor(com.google.android.material.color.MaterialColors.getColor(this@ToolHostActivity, android.R.attr.textColorSecondary, Color.GRAY))



            }



            binding.layoutDynamicInputs.addView(emptyTv)







            binding.btnExecuteTool.text = "Select PDFs to Merge"



            binding.btnExecuteTool.setOnClickListener {



                pickMultiplePdfsLauncher.launch("application/pdf")



            }



        } else {



            val headerTv = TextView(this).apply {



                text = "Selected ${mergeFileList.size} PDF document(s):"



                textSize = 15f



                setTypeface(null, Typeface.BOLD)



                setPadding(0, 0, 0, 12)



            }



            binding.layoutDynamicInputs.addView(headerTv)







            for ((index, file) in mergeFileList.withIndex()) {



                val row = LinearLayout(this).apply {



                    orientation = LinearLayout.HORIZONTAL



                    gravity = Gravity.CENTER_VERTICAL



                    setPadding(16, 12, 16, 12)



                    val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {



                        bottomMargin = 8



                    }



                    layoutParams = params



                }







                val titleTv = TextView(this).apply {



                    text = "${index + 1}. ${file.name} (${FileUtils.formatFileSize(file.length())})"



                    textSize = 13f



                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)



                }







                val removeBtn = ImageView(this).apply {



                    setImageResource(android.R.drawable.ic_menu_close_clear_cancel)



                    setColorFilter(Color.parseColor("#EF4444"))



                    setPadding(8, 8, 8, 8)



                    setOnClickListener {



                        mergeFileList.removeAt(index)



                        renderMergeUi()



                    }



                }







                row.addView(titleTv)



                row.addView(removeBtn)



                binding.layoutDynamicInputs.addView(row)



            }







            val addMoreBtn = MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {



                text = "+ Add More PDF Files"



                setOnClickListener {



                    pickMultiplePdfsLauncher.launch("application/pdf")



                }



            }



            binding.layoutDynamicInputs.addView(addMoreBtn)







            if (mergeFileList.size >= 2) {



                binding.btnExecuteTool.text = "Merge ${mergeFileList.size} PDFs Now"



                binding.btnExecuteTool.setOnClickListener {



                    executeMerge()



                }



            } else {



                binding.btnExecuteTool.text = "Select 1 More PDF to Merge"



                binding.btnExecuteTool.setOnClickListener {



                    pickMultiplePdfsLauncher.launch("application/pdf")



                }



            }



        }



    }







    private fun onMultiplePdfsSelected(files: List<File>) {



        for (f in files) {



            if (mergeFileList.none { it.absolutePath == f.absolutePath }) {



                mergeFileList.add(f)



            }



        }



        renderMergeUi()



    }







    private fun executeMerge() {



        if (mergeFileList.size < 2) {



            Toast.makeText(this, "Please select at least 2 PDF files to merge.", Toast.LENGTH_SHORT).show()



            return



        }







        showProcessing("Merging documents...")



        lifecycleScope.launch {



            val outputFile = FileUtils.createTempPdfFile(this@ToolHostActivity, "Merged")



            val success = managementEngine.mergePdfs(mergeFileList, outputFile)



            hideProcessing()



            if (success) {



                showSuccessResult(outputFile, "Merge Successful!", "Combined ${mergeFileList.size} PDF files (${FileUtils.formatFileSize(outputFile.length())}).")



            } else {



                Toast.makeText(this@ToolHostActivity, "Failed to merge selected files.", Toast.LENGTH_SHORT).show()



            }



        }



    }







    private fun setupSplitUi() {







        binding.btnExecuteTool.text = "Select PDF to Split"







        binding.btnExecuteTool.setOnClickListener {







            pickSinglePdfLauncher.launch("application/pdf")







        }







    }







    private fun onSinglePdfSelected(file: File) {







        binding.layoutDynamicInputs.removeAllViews()







        val fileInfo = TextView(this).apply {







            text = "Selected: ${file.name} (${FileUtils.formatFileSize(file.length())})"







            setPadding(0, 0, 0, 16)







            setTextColor(com.google.android.material.color.MaterialColors.getColor(this@ToolHostActivity, com.google.android.material.R.attr.colorPrimary, Color.BLUE))







        }







        binding.layoutDynamicInputs.addView(fileInfo)







        when (toolId) {







            PdfToolsRegistry.TOOL_SPLIT -> {







                val layout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }







                etStartPage = EditText(this).apply {







                    hint = "Start Page (e.g. 1)"







                    inputType = android.text.InputType.TYPE_CLASS_NUMBER







                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)







                }







                etEndPage = EditText(this).apply {







                    hint = "End Page (e.g. 5)"







                    inputType = android.text.InputType.TYPE_CLASS_NUMBER







                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)







                }







                layout.addView(etStartPage)







                layout.addView(etEndPage)







                binding.layoutDynamicInputs.addView(layout)







                binding.btnExecuteTool.text = "Split and Save PDF"







                binding.btnExecuteTool.setOnClickListener {







                    executeSplit(file)







                }







            }







            PdfToolsRegistry.TOOL_COMPRESS -> {







                val label = TextView(this).apply { text = "Compression Quality: 50%" }







                sliderQuality = Slider(this).apply {







                    valueFrom = 10f







                    valueTo = 90f







                    value = 50f







                    stepSize = 5f







                    addOnChangeListener { _, value, _ ->







                        label.text = "Compression Quality: ${value.toInt()}%"







                    }







                }







                binding.layoutDynamicInputs.addView(label)







                binding.layoutDynamicInputs.addView(sliderQuality)







                binding.btnExecuteTool.text = "Compress PDF File"







                binding.btnExecuteTool.setOnClickListener {







                    executeCompress(file)







                }







            }







            PdfToolsRegistry.TOOL_ROTATE -> {







                binding.btnExecuteTool.text = "Rotate 90° Clockwise"







                binding.btnExecuteTool.setOnClickListener {







                    executeRotate(file, 90)







                }







            }







            PdfToolsRegistry.TOOL_PROTECT -> {







                etPassword = EditText(this).apply {







                    hint = "Enter Password to Encrypt"







                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD







                }







                binding.layoutDynamicInputs.addView(etPassword)







                binding.btnExecuteTool.text = "Protect PDF with Password"







                binding.btnExecuteTool.setOnClickListener {







                    executeProtect(file)







                }







            }







            PdfToolsRegistry.TOOL_WATERMARK -> {







                etWatermark = EditText(this).apply {







                    hint = "Watermark Text (e.g. CONFIDENTIAL)"







                    setText("CONFIDENTIAL")







                }







                binding.layoutDynamicInputs.addView(etWatermark)







                binding.btnExecuteTool.text = "Apply Watermark"







                binding.btnExecuteTool.setOnClickListener {







                    executeWatermark(file)







                }







            }







            PdfToolsRegistry.TOOL_PAGE_NUMBERS -> {







                binding.btnExecuteTool.text = "Add Page Numbers"







                binding.btnExecuteTool.setOnClickListener {







                    executePageNumbers(file)







                }







            }







            PdfToolsRegistry.TOOL_PDF_TO_IMAGE -> {







                binding.btnExecuteTool.text = "Convert Pages to JPEG Images"







                binding.btnExecuteTool.setOnClickListener {







                    executePdfToImage(file)







                }







            }







            PdfToolsRegistry.TOOL_PDF_TO_TEXT -> {







                binding.btnExecuteTool.text = "Extract Selectable Text"







                binding.btnExecuteTool.setOnClickListener {







                    executePdfToText(file)







                }







            }







            PdfToolsRegistry.TOOL_EXTRACT_IMAGES -> {







                binding.btnExecuteTool.text = "Extract All Embedded Images"







                binding.btnExecuteTool.setOnClickListener {







                    executeExtractImages(file)







                }







            }







            PdfToolsRegistry.TOOL_SIGNATURE -> {







                setupSignaturePadForFile(file)







            }







                        PdfToolsRegistry.TOOL_WORD_TO_PDF -> {



                binding.btnExecuteTool.text = "Convert Word to PDF Now"



                binding.btnExecuteTool.setOnClickListener {



                    executeWordToPdf(file)



                }



            }



            PdfToolsRegistry.TOOL_PDF_TO_WORD -> {



                binding.btnExecuteTool.text = "Convert PDF to Word DOCX"



                binding.btnExecuteTool.setOnClickListener {



                    executePdfToWord(file)



                }



            }



            PdfToolsRegistry.TOOL_PPT_TO_WORD -> {



                binding.btnExecuteTool.text = "Convert Presentation to Word DOCX"



                binding.btnExecuteTool.setOnClickListener {



                    executePptToWord(file)



                }



            }



            PdfToolsRegistry.TOOL_PPT_TO_PDF -> {



                binding.btnExecuteTool.text = "Convert PPT to PDF Now"



                binding.btnExecuteTool.setOnClickListener {



                    executePptToPdf(file)



                }



            }



            PdfToolsRegistry.TOOL_EXCEL_TO_PDF -> {



                binding.btnExecuteTool.text = "Convert Excel to PDF Now"



                binding.btnExecuteTool.setOnClickListener {



                    executeExcelToPdf(file)



                }



            }



            else -> {}



        }



    }







    private fun executeSplit(file: File) {







        val start = etStartPage?.text?.toString()?.toIntOrNull() ?: 1







        val end = etEndPage?.text?.toString()?.toIntOrNull() ?: start







        showProcessing("Splitting pages $start to $end...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Split")







            val success = managementEngine.splitPdf(file, output, start, end)







            hideProcessing()







            if (success) {







                showSuccessResult(output, "PDF Split Successfully", "Pages $start to $end saved into a new file (${FileUtils.formatFileSize(output.length())}).")







            } else {







                Toast.makeText(this@ToolHostActivity, "Failed to split PDF. Please check page numbers.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executeCompress(file: File) {







        val quality = sliderQuality?.value?.toInt() ?: 50







        showProcessing("Optimizing & compressing PDF...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Compressed")







            val originalSize = file.length()







            val success = managementEngine.compressPdf(file, output, quality)







            hideProcessing()







            if (success) {







                val newSize = output.length()







                val diffPercent = if (originalSize > 0) ((originalSize - newSize) * 100 / originalSize).coerceAtLeast(0) else 0







                showSuccessResult(







                    output,







                    "Compression Completed!",







                    "Reduced from ${FileUtils.formatFileSize(originalSize)} to ${FileUtils.formatFileSize(newSize)} ($diffPercent% space saved)."







                )







            } else {







                Toast.makeText(this@ToolHostActivity, "Compression failed.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executeRotate(file: File, angle: Int) {







        showProcessing("Rotating PDF pages by $angle°...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Rotated")







            val success = managementEngine.rotatePages(file, output, angle)







            hideProcessing()







            if (success) {







                showSuccessResult(output, "Rotation Complete", "All pages rotated by $angle°.")







            } else {







                Toast.makeText(this@ToolHostActivity, "Rotation failed.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executeProtect(file: File) {







        val pwd = etPassword?.text?.toString()?.trim() ?: ""







        if (pwd.isEmpty()) {







            Toast.makeText(this, "Please enter a non-empty password.", Toast.LENGTH_SHORT).show()







            return







        }







        showProcessing("Encrypting PDF document...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Protected")







            val success = managementEngine.protectPdf(file, output, pwd)







            hideProcessing()







            if (success) {







                showSuccessResult(output, "PDF Protected", "Document encrypted with 128-bit security.")







            } else {







                Toast.makeText(this@ToolHostActivity, "Encryption failed.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executeWatermark(file: File) {







        val text = etWatermark?.text?.toString()?.trim() ?: "CONFIDENTIAL"







        showProcessing("Stamping watermark '$text'...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Watermarked")







            val success = productivityEngine.addWatermark(file, output, text)







            hideProcessing()







            if (success) {







                showSuccessResult(output, "Watermark Added", "Watermark stamped across all pages.")







            } else {







                Toast.makeText(this@ToolHostActivity, "Failed to apply watermark.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executePageNumbers(file: File) {







        showProcessing("Adding page numbers...")







        lifecycleScope.launch {







            val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Numbered")







            val success = productivityEngine.addPageNumbers(file, output)







            hideProcessing()







            if (success) {







                showSuccessResult(output, "Page Numbers Added", "Page numbers added to footer of all pages.")







            } else {







                Toast.makeText(this@ToolHostActivity, "Failed to add page numbers.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executePdfToImage(file: File) {







        showProcessing("Extracting pages as images...")







        lifecycleScope.launch {







            val dir = File(cacheDir, "pdf_images_${System.currentTimeMillis()}")







            val images = conversionEngine.pdfToImages(file, dir)







            hideProcessing()







            if (images.isNotEmpty()) {







                val details = "Extracted ${images.size} image pages to ${dir.name}.\nFirst image: ${images.first().name}"







                showSuccessResult(images.first(), "Conversion Complete", details)







            } else {







                Toast.makeText(this@ToolHostActivity, "No images extracted.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun executePdfToText(file: File) {







        showProcessing("Extracting text from PDF...")







        lifecycleScope.launch {







            val text = conversionEngine.pdfToText(file)







            hideProcessing()







            if (text.isNotEmpty()) {







                showTextResultDialog(text)







            } else {







                Toast.makeText(this@ToolHostActivity, "No selectable text found in this PDF (might be a scanned image).", Toast.LENGTH_LONG).show()







            }







        }







    }







    private fun executeExtractImages(file: File) {







        showProcessing("Extracting embedded pictures...")







        lifecycleScope.launch {







            val dir = File(cacheDir, "extracted_photos_${System.currentTimeMillis()}")







            val images = productivityEngine.extractImages(file, dir)







            hideProcessing()







            if (images.isNotEmpty()) {







                showSuccessResult(images.first(), "Images Extracted!", "Extracted ${images.size} embedded images from document.")







            } else {







                Toast.makeText(this@ToolHostActivity, "No embedded raster images found in PDF.", Toast.LENGTH_SHORT).show()







            }







        }







    }







    private fun setupImageToPdfUi() {







        cbFitA4 = CheckBox(this).apply {







            text = "Fit and scale images inside standard A4 pages"







            isChecked = true







        }







        binding.layoutDynamicInputs.addView(cbFitA4)







        binding.btnExecuteTool.text = "Select Images (JPG / PNG)"







        binding.btnExecuteTool.setOnClickListener {







            pickMultipleImagesLauncher.launch("image/*")







        }







    }







    private fun onMultipleImagesSelected(files: List<File>) {







        val summary = TextView(this).apply {







            text = "Selected ${files.size} images ready for PDF conversion."







            setPadding(0, 0, 0, 16)







        }







        binding.layoutDynamicInputs.addView(summary)







        binding.btnExecuteTool.text = "Convert ${files.size} Images to PDF"







        binding.btnExecuteTool.setOnClickListener {







            showProcessing("Generating PDF from images...")







            lifecycleScope.launch {







                val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Photos")







                val fit = cbFitA4?.isChecked ?: true







                val success = conversionEngine.imagesToPdf(files, output, fit)







                hideProcessing()







                if (success) {







                    showSuccessResult(output, "PDF Created Successfully", "Generated PDF with ${files.size} pages (${FileUtils.formatFileSize(output.length())}).")







                } else {







                    Toast.makeText(this@ToolHostActivity, "Failed to convert images to PDF.", Toast.LENGTH_SHORT).show()







                }







            }







        }







    }







    private fun setupTextToPdfUi() {







        etRawText = EditText(this).apply {







            hint = "Type or paste your text here..."







            minLines = 6







            maxLines = 15







            gravity = android.view.Gravity.TOP







            setBackgroundResource(android.R.drawable.edit_text)







        }







        binding.layoutDynamicInputs.addView(etRawText)







        binding.btnExecuteTool.text = "Generate PDF Document"







        binding.btnExecuteTool.setOnClickListener {







            val text = etRawText?.text?.toString()?.trim() ?: ""







            if (text.isEmpty()) {







                Toast.makeText(this, "Please enter some text to generate a PDF.", Toast.LENGTH_SHORT).show()







                return@setOnClickListener







            }







            showProcessing("Formatting and generating PDF...")







            lifecycleScope.launch {







                val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Document")







                val success = conversionEngine.textToPdf(text, output)







                hideProcessing()







                if (success) {







                    showSuccessResult(output, "PDF Created", "Your text has been converted to an A4 PDF document (${FileUtils.formatFileSize(output.length())}).")







                } else {







                    Toast.makeText(this@ToolHostActivity, "Failed to generate PDF.", Toast.LENGTH_SHORT).show()







                }







            }







        }







    }







    private fun setupScannerUi() {







        binding.btnExecuteTool.text = "Start Document Camera Scanner"







        binding.btnExecuteTool.setOnClickListener {







            scannerEngine?.startScan(







                onScannerReady = { request ->







                    scannerLauncher.launch(request)







                },







                onError = { err ->







                    Toast.makeText(this, "ML Kit Scanner not ready: ${err.message}. Opening image picker instead.", Toast.LENGTH_SHORT).show()







                    pickMultipleImagesLauncher.launch("image/*")







                }







            )







        }







    }







    private fun setupSignaturePadForFile(file: File) {







        val info = TextView(this).apply {







            text = "Draw your signature below using your finger, then tap Apply Signature:"







            setPadding(0, 0, 0, 10)







        }







        signaturePad = SignatureView(this).apply {







            layoutParams = LinearLayout.LayoutParams(







                LinearLayout.LayoutParams.MATCH_PARENT,







                400







            )







            setBackgroundColor(Color.parseColor("#F0F0F0"))







        }







        val btnClear = MaterialButton(this).apply {







            text = "Clear Signature Pad"







            setOnClickListener { signaturePad?.clear() }







        }







        binding.layoutDynamicInputs.addView(info)







        binding.layoutDynamicInputs.addView(signaturePad)







        binding.layoutDynamicInputs.addView(btnClear)







        binding.btnExecuteTool.text = "Apply Signature to Page 1"







        binding.btnExecuteTool.setOnClickListener {







            val bmp = signaturePad?.exportBitmap()







            if (bmp == null) {







                Toast.makeText(this, "Please draw a signature first.", Toast.LENGTH_SHORT).show()







                return@setOnClickListener







            }







            showProcessing("Stamping signature onto PDF...")







            lifecycleScope.launch {







                val output = FileUtils.createTempPdfFile(this@ToolHostActivity, "Signed")







                val success = productivityEngine.addSignature(file, output, bmp, 1)







                hideProcessing()







                if (success) {







                    showSuccessResult(output, "Signature Applied!", "Signed PDF document is ready.")







                } else {







                    Toast.makeText(this@ToolHostActivity, "Failed to apply signature.", Toast.LENGTH_SHORT).show()







                }







            }







        }







    }







    private fun setupOfficeDocUi(docType: String) {







        val disclosure = TextView(this).apply {







            text = "Offline Format Limitation Notice (Rule #3 Category C):\n\n" +







                    "To strictly protect your privacy, this application operates 100% offline and never uploads documents to third-party online converters.\n\n" +







                    "Converting rich proprietary Microsoft Office formats ($docType) offline without LibreOffice/cloud servers will extract pure text and layout structures. Tap below to pick an Office file for local text extraction to PDF."







            setPadding(0, 0, 0, 20)







            setTextColor(com.google.android.material.color.MaterialColors.getColor(this@ToolHostActivity, com.google.android.material.R.attr.colorPrimary, Color.BLUE))







        }







        binding.layoutDynamicInputs.addView(disclosure)







        binding.btnExecuteTool.text = "Select $docType Document"







        binding.btnExecuteTool.setOnClickListener {







            pickSinglePdfLauncher.launch("*/*")







        }







    }







    private fun setupCompressUi() {



        binding.btnExecuteTool.text = "Select PDF to Compress"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupRotateUi() {



        binding.btnExecuteTool.text = "Select PDF to Rotate"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupProtectUi() {



        binding.btnExecuteTool.text = "Select PDF to Protect"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupWatermarkUi() {



        binding.btnExecuteTool.text = "Select PDF to Watermark"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupPageNumbersUi() {



        binding.btnExecuteTool.text = "Select PDF Document"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupPdfToImageUi() {



        binding.btnExecuteTool.text = "Select PDF to Convert to Images"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupPdfToTextUi() {



        binding.btnExecuteTool.text = "Select PDF to Extract Text"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupExtractImagesUi() {



        binding.btnExecuteTool.text = "Select PDF to Extract Images"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupSignatureUi() {



        binding.btnExecuteTool.text = "Select PDF to Sign"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupGenericToolUi() {



        binding.btnExecuteTool.text = "Select Document"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("*/*")



        }



    }







    



    



    



    



    



    



    private fun setupWordToPdfUi() {



        binding.btnExecuteTool.text = "Select Word Document (.docx / .doc)"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("*/*")



        }



    }







    private fun setupPdfToWordUi() {



        binding.btnExecuteTool.text = "Select PDF Document to Convert to Word"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("application/pdf")



        }



    }







    private fun setupPptToWordUi() {



        binding.btnExecuteTool.text = "Select PowerPoint Presentation (.pptx / .ppt)"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("*/*")



        }



    }







    private fun setupExcelToPdfUi() {

        binding.tvToolHeaderTitle.text = "Excel to PDF"

        binding.tvToolHeaderDesc.text = "Convert spreadsheets (.xlsx, .xls, .csv) into clean PDF documents"

        binding.btnExecuteTool.text = "Select Spreadsheet (.xlsx / .xls / .csv)"

        binding.btnExecuteTool.setOnClickListener {

            pickSinglePdfLauncher.launch("*/*")

        }

    }



    private fun setupPptToPdfUi() {



        binding.btnExecuteTool.text = "Select PowerPoint Presentation (.pptx / .ppt)"



        binding.btnExecuteTool.setOnClickListener {



            pickSinglePdfLauncher.launch("*/*")



        }



    }







    private fun executePdfToWord(file: File) {
        showProcessing("Converting PDF to Word DOCX...")
        lifecycleScope.launch {
            val outputFile = FileUtils.createTempDocFile(this@ToolHostActivity, "Word_${file.nameWithoutExtension}", "docx")
            val success = withContext(Dispatchers.IO) {
                try {
                    com.pa.pdfreader.core.server.MobileConverterServer.convertPdfToWord(file, outputFile)
                } catch (e: Exception) {
                    e.printStackTrace()
                    false
                }
            }
            hideProcessing()







            if (success && outputFile.exists() && outputFile.length() > 0) {



                showSuccessResult(



                    outputFile,



                    "PDF Converted to Word DOCX Successfully!",



                    "Saved as ${outputFile.name} (${FileUtils.formatFileSize(outputFile.length())}). Tap below to open or share."



                )



            } else {



                Toast.makeText(this@ToolHostActivity, "Failed to convert PDF to Word document.", Toast.LENGTH_SHORT).show()



            }



        }



    }







    private fun executePptToWord(file: File) {



        showProcessing("Extracting PowerPoint slides to Word DOCX offline...")



        lifecycleScope.launch {



            val outputFile = FileUtils.createTempDocFile(this@ToolHostActivity, "PPT_${file.nameWithoutExtension}", "docx")



            val success = withContext(Dispatchers.IO) {



                try {



                    LocalDocConverter.convertPptToWord(file, outputFile)



                } catch (e: Exception) {



                    e.printStackTrace()



                    false



                }



            }



            hideProcessing()







            if (success && outputFile.exists() && outputFile.length() > 0) {



                showSuccessResult(



                    outputFile,



                    "PowerPoint Exported to Word DOCX Successfully!",



                    "Saved as ${outputFile.name} (${FileUtils.formatFileSize(outputFile.length())}). Tap below to open or share."



                )



            } else {



                Toast.makeText(this@ToolHostActivity, "Failed to export presentation to Word.", Toast.LENGTH_SHORT).show()



            }



        }



    }







    private fun executeWordToPdf(file: File) {
        showProcessing("Converting Word document to PDF...")
        lifecycleScope.launch {
            val outputFile = FileUtils.createTempPdfFile(this@ToolHostActivity, "Word_${file.nameWithoutExtension}")
            val success = try {
                com.pa.pdfreader.core.server.MobileConverterServer.convertWordToPdf(this@ToolHostActivity, file, outputFile)
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            hideProcessing()

            if (success && outputFile.exists() && outputFile.length() > 0) {
                showSuccessResult(outputFile, "Word Converted to PDF Successfully!", "Saved as ${outputFile.name} (${FileUtils.formatFileSize(outputFile.length())}).")
            } else {
                Toast.makeText(this@ToolHostActivity, "Failed to convert Word document.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun executePptToPdf(file: File) {
        showProcessing("Converting PowerPoint presentation to PDF...")
        lifecycleScope.launch {
            val outputFile = FileUtils.createTempPdfFile(this@ToolHostActivity, "PPT_${file.nameWithoutExtension}")
            val success = try {
                com.pa.pdfreader.core.server.MobileConverterServer.convertPptToPdf(this@ToolHostActivity, file, outputFile)
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            hideProcessing()

            if (success && outputFile.exists() && outputFile.length() > 0) {
                showSuccessResult(outputFile, "PowerPoint Converted to PDF Successfully!", "Saved as ${outputFile.name} (${FileUtils.formatFileSize(outputFile.length())}).")
            } else {
                Toast.makeText(this@ToolHostActivity, "Failed to convert PowerPoint presentation.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var progressAnimator: ValueAnimator? = null

    private fun executeExcelToPdf(file: File) {
        showProcessing("Converting Spreadsheet to PDF...")
        lifecycleScope.launch {
            val outputFile = FileUtils.createTempPdfFile(this@ToolHostActivity, "Excel_${file.nameWithoutExtension}")
            val success = try {
                com.pa.pdfreader.core.server.MobileConverterServer.convertExcelToPdf(this@ToolHostActivity, file, outputFile)
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            hideProcessing()

            if (success && outputFile.exists() && outputFile.length() > 0) {
                showSuccessResult(outputFile, "Spreadsheet Converted to PDF Successfully!", "Saved as ${outputFile.name} (${FileUtils.formatFileSize(outputFile.length())}).")
            } else {
                Toast.makeText(this@ToolHostActivity, "Failed to convert Spreadsheet to PDF.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showProcessing(message: String) {



        binding.cardProcessing.visibility = View.VISIBLE



        binding.cardResult.visibility = View.GONE



        binding.btnExecuteTool.isEnabled = false



        binding.tvToolProgressStatus.text = message



        binding.tvToolProgressPercent.text = "0%"



        binding.pbToolProgress.progress = 0







        progressAnimator?.cancel()



        progressAnimator = ValueAnimator.ofInt(0, 95).apply {



            duration = 1600



            interpolator = DecelerateInterpolator()



            addUpdateListener { va ->



                val p = va.animatedValue as Int



                binding.pbToolProgress.progress = p



                binding.tvToolProgressPercent.text = "$p%"



                binding.tvToolProgressStatus.text = "$message ($p%)"



            }



            start()



        }



    }







    private fun hideProcessing() {



        progressAnimator?.cancel()



        progressAnimator = null



        binding.pbToolProgress.progress = 100



        binding.tvToolProgressPercent.text = "100%"



        binding.cardProcessing.visibility = View.GONE



        binding.btnExecuteTool.isEnabled = true



    }







    private fun showSuccessResult(file: File, title: String, details: String) {



        lastResultFile = file



        binding.cardResult.visibility = View.VISIBLE



        binding.tvResultTitle.text = title



        binding.tvResultDetails.text = details







        val ext = file.extension.lowercase(Locale.ROOT)



        binding.btnOpenResult.text = when (ext) {



            "docx", "doc" -> "Open Word"



            "pptx", "ppt" -> "Open PPT"



            "xlsx", "xls" -> "Open Excel"



            "txt" -> "Open Text"



            else -> "Open PDF"



        }







        promptDownloadWithCustomName(file)



    }







    private fun promptDownloadWithCustomName(file: File) {



        val extension = file.extension.lowercase(Locale.ROOT)



        val defaultName = file.nameWithoutExtension







        val container = LinearLayout(this).apply {



            orientation = LinearLayout.VERTICAL



            val pad = (20 * resources.displayMetrics.density).toInt()



            setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, 0)



        }







        val textInputLayout = com.google.android.material.textfield.TextInputLayout(



            this, null, com.google.android.material.R.attr.textInputOutlinedStyle



        ).apply {



            hint = "Custom File Name"



            suffixText = ".$extension"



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







        val helperText = TextView(this).apply {



            text = "Downloaded file will be saved in your phone's Downloads folder."



            textSize = 12f



            setTextColor(Color.GRAY)



            val topPad = (6 * resources.displayMetrics.density).toInt()



            setPadding(4, topPad, 4, 0)



        }



        container.addView(helperText)







        MaterialAlertDialogBuilder(this)



            .setTitle("Download Converted File")



            .setMessage("Save to your phone with your own chosen name:")



            .setView(container)



            .setPositiveButton("Download") { dialog, _ ->



                val chosen = editText.text?.toString()?.trim()



                val finalName = if (!chosen.isNullOrBlank()) chosen else defaultName



                saveFileWithUserChosenName(file, finalName)



                dialog.dismiss()



            }



            .setNegativeButton("Later", null)



            .show()



    }







    private fun saveFileWithUserChosenName(sourceFile: File, chosenName: String) {



        lifecycleScope.launch {



            val savedFile = withContext(Dispatchers.IO) {



                FileUtils.saveFileToPublicDownloads(this@ToolHostActivity, sourceFile, chosenName)



            }



            if (savedFile != null && savedFile.exists()) {



                lastResultFile = savedFile



                binding.tvResultDetails.text = "Downloaded as ${savedFile.name} (${FileUtils.formatFileSize(savedFile.length())}) into Downloads"



                Toast.makeText(this@ToolHostActivity, "Downloaded to Downloads: ${savedFile.name}", Toast.LENGTH_LONG).show()



            } else {



                Toast.makeText(this@ToolHostActivity, "File saved: ${sourceFile.name}", Toast.LENGTH_SHORT).show()



            }



        }



    }







    private fun showTextResultDialog(extractedText: String) {







        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)







            .setTitle("Extracted Text")







            .setMessage(extractedText.take(2000) + if (extractedText.length > 2000) "\n\n...[truncated for preview]..." else "")







            .setPositiveButton("Copy to Clipboard") { _, _ ->







                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager







                val clip = ClipData.newPlainText("PDF Extracted Text", extractedText)







                clipboard.setPrimaryClip(clip)







                Toast.makeText(this, "Text copied to clipboard!", Toast.LENGTH_SHORT).show()







            }







            .setNegativeButton("Close", null)







            .create()







        dialog.show()







    }







    private fun shareFile(file: File) {



        try {



            val authority = "${packageName}.fileprovider"



            val uri = FileProvider.getUriForFile(this, authority, file)



            val mimeType = when (file.extension.lowercase(java.util.Locale.ROOT)) {



                "pdf" -> AppConstants.MIME_TYPE_PDF



                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"



                "doc" -> "application/msword"



                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"



                "ppt" -> "application/vnd.ms-powerpoint"



                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"



                "txt" -> "text/plain"



                "jpg", "jpeg" -> "image/jpeg"



                "png" -> "image/png"



                else -> "*/*"



            }



            val intent = Intent(Intent.ACTION_SEND).apply {



                type = mimeType



                putExtra(Intent.EXTRA_STREAM, uri)



                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)



            }



            startActivity(Intent.createChooser(intent, "Share Document"))



        } catch (e: Exception) {



            e.printStackTrace()



            Toast.makeText(this, "Failed to share document.", Toast.LENGTH_SHORT).show()



        }



    }







    override fun onDestroy() {



        super.onDestroy()



        lifecycleScope.launch(Dispatchers.IO) {



            try {



                FileUtils.clearCache(applicationContext)



            } catch (_: Exception) {}



        }



    }



}