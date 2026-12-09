package com.pa.pdfreader.features.recent

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.local.entities.RecentFileEntity
import com.pa.pdfreader.data.repository.PdfRepository
import com.pa.pdfreader.databinding.FragmentRecentFilesBinding
import com.pa.pdfreader.features.home.adapters.RecentFilesAdapter
import com.pa.pdfreader.features.reader.DocViewerActivity
import com.pa.pdfreader.features.reader.PdfReaderActivity
import kotlinx.coroutines.launch
import java.io.File

class RecentFilesFragment : Fragment() {

    private var _binding: FragmentRecentFilesBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: PdfRepository
    private lateinit var recentAdapter: RecentFilesAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRecentFilesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = PdfRepository(requireContext())

        setupList()
        setupClearAll()
    }

    private fun setupList() {
        recentAdapter = RecentFilesAdapter(
            files = emptyList(),
            onFileClicked = { entity ->
                val file = File(entity.filePath)
                if (file.exists()) {
                    FileUtils.openDocumentFile(requireContext(), file.absolutePath, null, FileUtils.cleanDisplayName(entity.fileName))
                } else {
                    Toast.makeText(requireContext(), "File no longer exists at original path.", Toast.LENGTH_SHORT).show()
                }
            },
            onDeleteClicked = { entity ->
                confirmDeleteSingle(entity)
            }
        )
        binding.rvRecentFullList.adapter = recentAdapter

        repository.allRecentFiles.observe(viewLifecycleOwner) { files ->
            if (files.isNullOrEmpty()) {
                binding.tvEmptyRecent.visibility = View.VISIBLE
                binding.rvRecentFullList.visibility = View.GONE
                binding.tvRecentCount.text = "0 documents"
            } else {
                binding.tvEmptyRecent.visibility = View.GONE
                binding.rvRecentFullList.visibility = View.VISIBLE
                binding.tvRecentCount.text = "${files.size} document${if (files.size > 1) "s" else ""}"
                recentAdapter.updateData(files)
            }
        }
    }

    private fun setupClearAll() {
        binding.btnClearAllRecent.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Clear Recent History")
                .setMessage("Are you sure you want to clear your entire reading history? The original files will remain untouched on your device.")
                .setPositiveButton("Clear All") { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        repository.clearAllRecent()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun confirmDeleteSingle(entity: RecentFileEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle("Remove from History")
            .setMessage("Remove '${entity.fileName}' from your recent history?")
            .setPositiveButton("Remove") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    repository.removeRecentFile(entity.id)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
