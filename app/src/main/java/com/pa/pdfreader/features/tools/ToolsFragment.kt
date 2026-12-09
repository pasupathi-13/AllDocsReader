package com.pa.pdfreader.features.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.pa.pdfreader.MainActivity
import com.pa.pdfreader.data.models.PdfToolsRegistry
import com.pa.pdfreader.databinding.FragmentToolsBinding

class ToolsFragment : Fragment() {

    private var _binding: FragmentToolsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupTopBar()
        setupConvertTools()
        setupPdfOperations()
        setupBottomNavBar()
    }

    private fun setupTopBar() {
        binding.btnToolsMenu.setOnClickListener {
            (activity as? MainActivity)?.openDrawer()
        }
    }

    private fun setupConvertTools() {
        binding.toolImageToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_IMAGE_TO_PDF)
        }
        binding.toolScanToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_SCANNER)
        }
        binding.toolWordToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_WORD_TO_PDF)
        }
        binding.toolPdfToWord.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PDF_TO_WORD)
        }
        binding.toolExcelToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_EXCEL_TO_PDF)
        }
        binding.toolPptToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PPT_TO_PDF)
        }
        binding.toolPptToWord.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PPT_TO_WORD)
        }
        binding.toolTextToPdf.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_TEXT_TO_PDF)
        }
        binding.toolPdfToImage.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PDF_TO_IMAGE)
        }
        binding.toolPdfToLongImage.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PDF_TO_IMAGE)
        }
    }

    private fun setupPdfOperations() {
        binding.toolMerge.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_MERGE)
        }
        binding.toolSplit.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_SPLIT)
        }
        binding.toolCompress.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_COMPRESS)
        }
        binding.toolProtect.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_PROTECT)
        }
        binding.toolOrganize.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_ORGANIZE)
        }
        binding.toolRotate.setOnClickListener {
            ToolHostActivity.start(requireContext(), PdfToolsRegistry.TOOL_ROTATE)
        }
    }

    private fun setupBottomNavBar() {
        binding.btnNavHome.setOnClickListener {
            (activity as? MainActivity)?.openHome()
        }

        binding.btnNavRecent.setOnClickListener {
            (activity as? MainActivity)?.openRecent()
        }

        binding.btnNavFavorite.setOnClickListener {
            (activity as? MainActivity)?.openFavorite()
        }

        binding.btnNavToolsTab.setOnClickListener {
            // Already on Tools screen
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
