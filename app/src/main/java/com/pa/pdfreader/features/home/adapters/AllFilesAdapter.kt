package com.pa.pdfreader.features.home.adapters

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.R
import com.pa.pdfreader.data.models.DocumentType
import com.pa.pdfreader.data.models.PdfDocumentItem
import com.pa.pdfreader.databinding.ItemPdfDocumentBinding

class AllFilesAdapter(
    private var files: List<PdfDocumentItem>,
    private val onFileClicked: (PdfDocumentItem) -> Unit
) : RecyclerView.Adapter<AllFilesAdapter.FileViewHolder>() {

    fun updateData(newFiles: List<PdfDocumentItem>) {
        files = newFiles
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val binding = ItemPdfDocumentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return FileViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(files[position])
    }

    override fun getItemCount(): Int = files.size

    inner class FileViewHolder(
        private val binding: ItemPdfDocumentBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PdfDocumentItem) {
            binding.tvFileName.text = item.displayName

            // Style Icon & Container based on Document Type (Consistent Brand Palette)
            when (item.docType) {
                DocumentType.PDF -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_pdf)
                    binding.ivDocIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#DC2626")) // Vibrant PDF Red
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFF1F2")) // Soft Red Container
                }
                DocumentType.WORD -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_word)
                    binding.ivDocIcon.imageTintList = null // Native Word Blue with white 'W'
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EFF6FF")) // Soft Blue Container
                }
                DocumentType.EXCEL -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_excel)
                    binding.ivDocIcon.imageTintList = null // Native Excel Green with white 'X'
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0FDF4")) // Soft Green Container
                }
                DocumentType.PPT -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_ppt)
                    binding.ivDocIcon.imageTintList = null // Native PowerPoint Orange with white 'P'
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFF7ED")) // Soft Orange Container
                }
                DocumentType.TEXT -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_text)
                    binding.ivDocIcon.imageTintList = null
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8FAFC")) // Soft Slate Container
                }
                else -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_pdf)
                    binding.ivDocIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#64748B"))
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F1F5F9"))
                }
            }

            val detailsText = buildString {
                append(item.docType.extensionBadge)
                if (item.formattedSize.isNotEmpty()) {
                    append(" • ").append(item.formattedSize)
                }
                if (item.formattedDate.isNotEmpty()) {
                    append(" • ").append(item.formattedDate)
                }
            }
            binding.tvFileDetails.text = detailsText

            binding.root.setOnClickListener {
                onFileClicked(item)
            }
        }
    }
}
