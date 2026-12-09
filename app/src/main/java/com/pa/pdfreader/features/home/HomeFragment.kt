package com.pa.pdfreader.features.home



import android.Manifest

import android.content.Intent

import android.content.res.ColorStateList

import android.graphics.Color

import android.graphics.Typeface

import android.net.Uri

import android.os.Build

import android.os.Bundle

import android.provider.Settings

import android.text.Editable

import android.text.TextWatcher

import android.view.LayoutInflater

import android.view.View

import android.view.ViewGroup

import android.widget.Toast

import androidx.activity.result.contract.ActivityResultContracts

import androidx.core.content.ContextCompat

import androidx.fragment.app.Fragment

import androidx.lifecycle.lifecycleScope

import com.pa.pdfreader.MainActivity

import com.pa.pdfreader.R

import com.pa.pdfreader.core.ads.AdManager

import com.pa.pdfreader.core.utils.FileUtils

import com.pa.pdfreader.core.utils.PdfFileScanner

import com.pa.pdfreader.data.models.DocumentType

import com.pa.pdfreader.data.models.PdfDocumentItem

import com.pa.pdfreader.data.models.PdfToolsRegistry

import com.pa.pdfreader.features.tools.ToolHostActivity

import com.pa.pdfreader.data.repository.PdfRepository

import com.pa.pdfreader.databinding.FragmentHomeBinding

import com.pa.pdfreader.features.home.adapters.AllFilesAdapter

import com.pa.pdfreader.features.reader.DocViewerActivity

import com.pa.pdfreader.features.reader.PdfReaderActivity

import kotlinx.coroutines.launch

import java.io.File

import java.util.Locale



class HomeFragment : Fragment() {



    private var _binding: FragmentHomeBinding? = null

    private val binding get() = _binding!!



    private lateinit var allFilesAdapter: AllFilesAdapter

    private lateinit var repository: PdfRepository



    private var allFilesList = listOf<PdfDocumentItem>()

    private var recentFilesList = listOf<PdfDocumentItem>()

    private var currentSearchQuery = ""

    private var isRecentTabSelected = false

    private var isFavoritesTabSelected = false

    private var currentFilterType: DocumentType = DocumentType.ALL

    private var isScanning = false



    // File picker for any document

    private val openDocumentLauncher =

        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->

            val ctx = context ?: return@registerForActivityResult

            uri?.let { pickedUri ->

                val fileName = FileUtils.getFileName(ctx, pickedUri)

                FileUtils.openDocumentFile(ctx, null, pickedUri, fileName)

            }

        }



    // Android 11+ (API 30+) All Files Access settings launcher

    private val manageStorageLauncher = registerForActivityResult(

        ActivityResultContracts.StartActivityForResult()

    ) {

        val ctx = context ?: return@registerForActivityResult

        updatePermissionBanner(PdfFileScanner.hasStoragePermission(ctx))

        loadDevicePdfFiles()

    }



    // Android 6 - 10 (API 23 - 29) storage permission launcher

    private val storagePermissionLauncher = registerForActivityResult(

        ActivityResultContracts.RequestPermission()

    ) { isGranted ->

        updatePermissionBanner(isGranted)

        loadDevicePdfFiles()

        if (!isGranted) {

            context?.let {

                Toast.makeText(it, "Storage permission is needed to scan all files", Toast.LENGTH_SHORT).show()

            }

        }

    }



    override fun onCreateView(

        inflater: LayoutInflater,

        container: ViewGroup?,

        savedInstanceState: Bundle?

    ): View {

        _binding = FragmentHomeBinding.inflate(inflater, container, false)

        return binding.root

    }



    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {

        super.onViewCreated(view, savedInstanceState)

        repository = PdfRepository(requireContext())



        setupSearch()

        setupFilterChips()

        setupFilesList()

        setupBottomNavBar()

        setupActions()

        observeRecentFiles()

        AdManager.setupBannerAd(binding.bannerAdContainer, binding.cardAdPlaceholder)



        checkPermissionsAndLoadFiles()

    }



    override fun onResume() {

        super.onResume()

        val ctx = context ?: return

        updatePermissionBanner(PdfFileScanner.hasStoragePermission(ctx))

        if (allFilesList.isEmpty()) loadDevicePdfFiles()

    }



    // ───────────────────────── Search ─────────────────────────



    private fun setupSearch() {

        binding.etSearch.addTextChangedListener(object : TextWatcher {

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {

                currentSearchQuery = s?.toString()?.trim() ?: ""

                binding.btnClearSearch.visibility =

                    if (currentSearchQuery.isNotEmpty()) View.VISIBLE else View.GONE

                filterFilesList()

            }

            override fun afterTextChanged(s: Editable?) {}

        })



        binding.btnClearSearch.setOnClickListener { binding.etSearch.setText("") }

    }



    // ───────────────────────── Filter chips ─────────────────────────



    private fun setupFilterChips() {

        binding.chipFilterAll.setOnClickListener { selectFilter(DocumentType.ALL) }

        binding.chipFilterPdf.setOnClickListener { selectFilter(DocumentType.PDF) }

        binding.chipFilterWord.setOnClickListener { selectFilter(DocumentType.WORD) }   // NEW

        binding.chipFilterExcel.setOnClickListener { selectFilter(DocumentType.EXCEL) }

        binding.chipFilterPpt.setOnClickListener { selectFilter(DocumentType.PPT) }

        binding.chipFilterText.setOnClickListener { selectFilter(DocumentType.TEXT) }

    }



    private fun selectFilter(type: DocumentType) {

        currentFilterType = type

        val ctx = context ?: return



        val chips = listOf(

            Triple(binding.chipFilterAll, binding.tvFilterAll, DocumentType.ALL),

            Triple(binding.chipFilterPdf, binding.tvFilterPdf, DocumentType.PDF),

            Triple(binding.chipFilterWord, binding.tvFilterWord, DocumentType.WORD),    // NEW

            Triple(binding.chipFilterExcel, binding.tvFilterExcel, DocumentType.EXCEL),

            Triple(binding.chipFilterPpt, binding.tvFilterPpt, DocumentType.PPT),

            Triple(binding.chipFilterText, binding.tvFilterText, DocumentType.TEXT)

        )



        val primaryColor = ContextCompat.getColor(ctx, R.color.app_primary)

        val textPrimaryColor = ContextCompat.getColor(ctx, R.color.text_primary)

        val borderColor = ContextCompat.getColor(ctx, R.color.border_light)



        chips.forEach { (card, text, chipType) ->

            if (chipType == currentFilterType) {

                val chipBg = when (chipType) {

                    DocumentType.ALL -> primaryColor

                    DocumentType.PDF -> Color.parseColor("#DC2626") // PDF Red

                    DocumentType.WORD -> Color.parseColor("#185ABD") // Word Blue

                    DocumentType.EXCEL -> Color.parseColor("#107C41") // Excel Green

                    DocumentType.PPT -> Color.parseColor("#D24726") // PPT Orange

                    DocumentType.TEXT -> Color.parseColor("#475569") // Text Slate

                    else -> primaryColor

                }

                card.setCardBackgroundColor(chipBg)

                card.strokeColor = chipBg

                text.setTextColor(Color.WHITE)

            } else {

                card.setCardBackgroundColor(Color.WHITE)

                card.strokeColor = borderColor

                text.setTextColor(textPrimaryColor)

            }

        }



        filterFilesList()

    }



    // ───────────────────────── List & navigation ─────────────────────────



    private fun setupFilesList() {

        allFilesAdapter = AllFilesAdapter(

            files = emptyList(),

            onFileClicked = { document -> openDocument(document) }

        )

        binding.rvAllFiles.adapter = allFilesAdapter

        binding.rvAllFiles.setHasFixedSize(true)

    }



    private fun setupBottomNavBar() {

        binding.btnNavAllFiles.setOnClickListener { switchToAllFilesTab() }

        binding.btnNavRecent.setOnClickListener { switchToRecentTab() }

        binding.btnNavFavorite.setOnClickListener { switchToFavoritesTab() }

        binding.btnNavTools.setOnClickListener { (activity as? MainActivity)?.openTools() }

    }



    fun switchToAllFilesTab() {

        isRecentTabSelected = false

        isFavoritesTabSelected = false

        _binding?.let { b ->

            highlightBottomTab(tabIndex = 0)

            b.tvHeaderTitle.text = "All Docs Reader"

            filterFilesList()

        }

    }



    fun switchToRecentTab() {

        isRecentTabSelected = true

        isFavoritesTabSelected = false

        _binding?.let { b ->

            highlightBottomTab(tabIndex = 1)

            b.tvHeaderTitle.text = "Recent"

            filterFilesList()

        }

    }



    fun switchToFavoritesTab() {

        isRecentTabSelected = false

        isFavoritesTabSelected = true

        _binding?.let { b ->

            highlightBottomTab(tabIndex = 2)

            b.tvHeaderTitle.text = "Favorites"

            filterFilesList()

        }

    }



    private fun highlightBottomTab(tabIndex: Int) {

        val b = _binding ?: return

        val ctx = context ?: return

        val primaryColor = ContextCompat.getColor(ctx, R.color.app_primary)

        val mutedColor = ContextCompat.getColor(ctx, R.color.text_secondary)



        val activeColor = ColorStateList.valueOf(primaryColor)

        val inactiveColor = ColorStateList.valueOf(mutedColor)



        // 0: Home

        b.ivNavAllFiles.imageTintList = if (tabIndex == 0) activeColor else inactiveColor

        b.tvNavAllFiles.setTextColor(if (tabIndex == 0) primaryColor else mutedColor)

        b.tvNavAllFiles.setTypeface(null, if (tabIndex == 0) Typeface.BOLD else Typeface.NORMAL)



        // 1: Recent

        b.ivNavRecent.imageTintList = if (tabIndex == 1) activeColor else inactiveColor

        b.tvNavRecent.setTextColor(if (tabIndex == 1) primaryColor else mutedColor)

        b.tvNavRecent.setTypeface(null, if (tabIndex == 1) Typeface.BOLD else Typeface.NORMAL)



        // 2: Favorite

        b.ivNavFavorite.imageTintList = if (tabIndex == 2) activeColor else inactiveColor

        b.tvNavFavorite.setTextColor(if (tabIndex == 2) primaryColor else mutedColor)

        b.tvNavFavorite.setTypeface(null, if (tabIndex == 2) Typeface.BOLD else Typeface.NORMAL)



        // 3: Tools (Always vibrant full-color image icon)

        b.ivNavTools.imageTintList = null

        b.ivNavTools.alpha = if (tabIndex == 3) 1.0f else 0.82f

        b.tvNavTools.setTextColor(if (tabIndex == 3) primaryColor else mutedColor)

        b.tvNavTools.setTypeface(null, if (tabIndex == 3) Typeface.BOLD else Typeface.NORMAL)

    }



    private fun setupActions() {

        binding.btnHomeMenu.setOnClickListener {

            (activity as? MainActivity)?.openDrawer()

        }

        binding.btnRefresh.setOnClickListener { loadDevicePdfFiles() }

        binding.btnOpenFilePicker.setOnClickListener { openDocumentLauncher.launch("*/*") }

        binding.btnEmptyBrowse.setOnClickListener { openDocumentLauncher.launch("*/*") }

        binding.btnBigGrantPermission.setOnClickListener { requestStoragePermission() }

    }



    // ───────────────────────── Permissions ─────────────────────────



    private fun checkPermissionsAndLoadFiles() {

        val ctx = context ?: return

        updatePermissionBanner(PdfFileScanner.hasStoragePermission(ctx))

        loadDevicePdfFiles()

    }



    private fun requestStoragePermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

            try {

                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {

                    data = Uri.parse("package:${requireContext().packageName}")

                }

                manageStorageLauncher.launch(intent)

            } catch (e: Exception) {

                manageStorageLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))

            }

        } else {

            storagePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)

        }

    }



    private fun updatePermissionBanner(hasPermission: Boolean) {

        _binding?.layoutBigPermissionScreen?.visibility = if (hasPermission) View.GONE else View.VISIBLE

    }



    // ───────────────────────── Data ─────────────────────────



    private fun observeRecentFiles() {

        repository.allRecentFiles.observe(viewLifecycleOwner) { recentEntities ->

            recentFilesList = recentEntities.map { entity ->

                PdfDocumentItem(

                    id = entity.id,

                    displayName = entity.fileName,

                    filePath = entity.filePath,

                    contentUri = null,

                    sizeBytes = entity.fileSize,

                    formattedSize = FileUtils.formatFileSize(entity.fileSize),

                    dateModified = entity.lastOpenedTimestamp

                )

            }

            if (isRecentTabSelected) filterFilesList()

        }

    }



    /**

     * NOTE: PdfFileScanner must scan Word/Excel/PPT/TXT files too (not only .pdf),

     * otherwise those files will never reach this list.

     */

    fun loadDevicePdfFiles() {

        if (isScanning) return

        val b = _binding ?: return

        val appContext = context?.applicationContext ?: return   // safe even if the fragment closes



        if (allFilesList.isEmpty()) {

            b.loadingIndicator.visibility = View.VISIBLE

            b.tvFileCount.text = "Scanning device..."

        }

        isScanning = true



        viewLifecycleOwner.lifecycleScope.launch {

            try {

                val scannedFiles = PdfFileScanner.scanAllPdfFiles(appContext) { fastResults ->

                    val currentBinding = _binding ?: return@scanAllPdfFiles

                    allFilesList = fastResults

                    currentBinding.loadingIndicator.visibility = View.GONE

                    filterFilesList()

                }

                if (_binding == null) return@launch

                allFilesList = scannedFiles

                filterFilesList()

            } finally {

                isScanning = false

                _binding?.loadingIndicator?.visibility = View.GONE

            }

        }

    }



    // ───────────────────────── Filtering & labels ─────────────────────────



    private fun emptyTypeName(type: DocumentType): String = when (type) {

        DocumentType.ALL -> "Documents"

        DocumentType.PDF -> "PDFs"

        DocumentType.WORD -> "Word Documents"

        DocumentType.EXCEL -> "Excel Spreadsheets"

        DocumentType.PPT -> "PowerPoint Slides"

        DocumentType.TEXT -> "Text Files"

        else -> "Files"

    }



    private fun countLabel(type: DocumentType, recent: Boolean): String = when (type) {

        DocumentType.ALL -> if (recent) "Recent Documents" else "Documents in device"

        DocumentType.PDF -> if (recent) "Recent PDFs" else "PDFs"

        DocumentType.WORD -> if (recent) "Recent Word Docs" else "Word Documents"

        DocumentType.EXCEL -> if (recent) "Recent Spreadsheets" else "Excel Spreadsheets"

        DocumentType.PPT -> if (recent) "Recent Presentations" else "PowerPoint Files"

        DocumentType.TEXT -> if (recent) "Recent Text Files" else "Text Files"

        else -> "Files"

    }



    private fun filterFilesList() {

        val b = _binding ?: return

        val activeSource = when {

            isRecentTabSelected -> recentFilesList

            isFavoritesTabSelected -> allFilesList.filter { it.isFavorite }

            else -> allFilesList

        }



        val filtered = activeSource.filter { item ->

            val matchesFilter = currentFilterType == DocumentType.ALL ||

                    item.docType == currentFilterType

            val matchesQuery = currentSearchQuery.isEmpty() ||

                    item.displayName.contains(currentSearchQuery, ignoreCase = true)

            matchesFilter && matchesQuery

        }



        allFilesAdapter.updateData(filtered)



        if (filtered.isEmpty()) {

            b.layoutEmptyState.visibility = View.VISIBLE

            b.rvAllFiles.visibility = View.GONE



            val typeName = emptyTypeName(currentFilterType)

            if (isRecentTabSelected) {

                b.tvEmptyTitle.text = "No Recent $typeName"

                b.tvEmptySubtitle.text = "Documents you open will appear here for fast access."

            } else if (isFavoritesTabSelected) {

                b.tvEmptyTitle.text = "No Favorite Documents"

                b.tvEmptySubtitle.text = "Star documents while reading to access them here quickly."

            } else {

                b.tvEmptyTitle.text = "No $typeName Found"

                b.tvEmptySubtitle.text = "Allow All Files access to scan your mobile or browse manually."

            }

            b.tvFileCount.text = "0 $typeName"

        } else {

            b.layoutEmptyState.visibility = View.GONE

            b.rvAllFiles.visibility = View.VISIBLE



            val typeLabel = countLabel(currentFilterType, isRecentTabSelected)

            b.tvFileCount.text = if (currentSearchQuery.isEmpty()) {

                "${filtered.size} $typeLabel"

            } else {

                "${filtered.size} of ${activeSource.size} $typeLabel"

            }

        }

    }



    // ───────────────────────── Open file ─────────────────────────



    private fun openDocument(document: PdfDocumentItem) {

        val ctx = context ?: return

        val file = File(document.filePath)

        val validPath = if (document.filePath.isNotEmpty() && file.exists()) file.absolutePath else null

        FileUtils.openDocumentFile(ctx, validPath, document.contentUri, document.displayName)

    }



    override fun onDestroyView() {

        super.onDestroyView()

        _binding = null

    }

}