package com.pa.pdfreader.features.tools.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.data.models.PdfToolItem
import com.pa.pdfreader.databinding.ItemToolCardBinding

class ToolsAdapter(
    private var tools: List<PdfToolItem>,
    private val onToolClicked: (tool: PdfToolItem) -> Unit
) : RecyclerView.Adapter<ToolsAdapter.ViewHolder>() {

    fun filterList(filtered: List<PdfToolItem>) {
        tools = filtered
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = tools.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemToolCardBinding.inflate(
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
        private val binding: ItemToolCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(tool: PdfToolItem) {
            binding.tvToolTitle.text = tool.title
            binding.tvToolDescription.text = tool.description
            binding.ivToolIcon.setImageResource(tool.iconRes)

            if (!tool.badge.isNullOrEmpty()) {
                binding.tvToolBadge.visibility = View.VISIBLE
                binding.tvToolBadge.text = tool.badge
            } else {
                binding.tvToolBadge.visibility = View.GONE
            }

            binding.root.setOnClickListener {
                onToolClicked(tool)
            }
        }
    }
}
