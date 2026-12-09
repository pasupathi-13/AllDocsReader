package com.pa.pdfreader.features.home.adapters

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.R
import com.pa.pdfreader.core.utils.FileUtils
import com.pa.pdfreader.data.local.entities.RecentFileEntity
import com.pa.pdfreader.databinding.ItemRecentFileBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecentFilesAdapter(
    private var files: List<RecentFileEntity>,
    private val onFileClicked: (file: RecentFileEntity) -> Unit,
    private val onDeleteClicked: (file: RecentFileEntity) -> Unit
) : RecyclerView.Adapter<RecentFilesAdapter.ViewHolder>() {

    fun updateData(newFiles: List<RecentFileEntity>) {
        files = newFiles
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = files.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecentFileBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(files[position])
    }

    inner class ViewHolder(
        private val binding: ItemRecentFileBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())

        fun bind(entity: RecentFileEntity) {
            binding.tvFileName.text = FileUtils.cleanDisplayName(entity.fileName)

            val lowerName = entity.fileName.lowercase(Locale.ROOT)
            val badge = when {
                lowerName.endsWith(".pdf") -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_pdf)
                    binding.ivDocIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#DC2626"))
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFF1F2"))
                    "PDF"
                }
                lowerName.endsWith(".docx") || lowerName.endsWith(".doc") -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_word)
                    binding.ivDocIcon.imageTintList = null
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EFF6FF"))
                    "DOC"
                }
                lowerName.endsWith(".xlsx") || lowerName.endsWith(".xls") || lowerName.endsWith(".csv") -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_excel)
                    binding.ivDocIcon.imageTintList = null
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F0FDF4"))
                    "XLS"
                }
                lowerName.endsWith(".pptx") || lowerName.endsWith(".ppt") -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_ppt)
                    binding.ivDocIcon.imageTintList = null
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FFF7ED"))
                    "PPT"
                }
                else -> {
                    binding.ivDocIcon.setImageResource(R.drawable.ic_doc_text)
                    binding.ivDocIcon.imageTintList = null
                    binding.docIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F8FAFC"))
                    "TXT"
                }
            }

            val sizeStr = FileUtils.formatFileSize(entity.fileSize)
            val pageStr = if (entity.pageCount > 0) "${entity.pageCount} pages" else badge
            val lastReadStr = if (entity.lastReadPage > 0) " • p. ${entity.lastReadPage + 1}" else ""
            val dateStr = dateFormat.format(Date(entity.lastOpenedTimestamp))

            binding.tvFileDetails.text = "$pageStr • $sizeStr$lastReadStr • $dateStr"

            binding.root.setOnClickListener {
                onFileClicked(entity)
            }

            binding.btnFileMore.setOnClickListener {
                onDeleteClicked(entity)
            }
        }
    }
}
