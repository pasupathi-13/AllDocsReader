package com.pa.pdfreader.features.home.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.data.models.PdfToolItem
import com.pa.pdfreader.databinding.ItemQuickToolBinding

class QuickToolsAdapter(
    private val tools: List<PdfToolItem>,
    private val onToolClicked: (tool: PdfToolItem) -> Unit
) : RecyclerView.Adapter<QuickToolsAdapter.ViewHolder>() {

    override fun getItemCount(): Int = tools.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemQuickToolBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(tools[position])
    }

    inner class ViewHolder(
        private val binding: ItemQuickToolBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(tool: PdfToolItem) {
            binding.tvToolName.text = tool.title
            binding.ivToolIcon.setImageResource(tool.iconRes)
            binding.root.setOnClickListener {
                onToolClicked(tool)
            }
        }
    }
}
