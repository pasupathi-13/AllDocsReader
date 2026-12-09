package com.pa.pdfreader.features.home.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.data.models.PdfToolItem
import com.pa.pdfreader.databinding.ItemBottomToolBinding

class BottomToolsAdapter(
    private val tools: List<PdfToolItem>,
    private val onToolClicked: (PdfToolItem) -> Unit
) : RecyclerView.Adapter<BottomToolsAdapter.ToolViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ToolViewHolder {
        val binding = ItemBottomToolBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ToolViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ToolViewHolder, position: Int) {
        holder.bind(tools[position])
    }

    override fun getItemCount(): Int = tools.size

    inner class ToolViewHolder(
        private val binding: ItemBottomToolBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PdfToolItem) {
            binding.ivToolIcon.setImageResource(item.iconRes)
            binding.tvToolName.text = item.title

            binding.root.setOnClickListener {
                onToolClicked(item)
            }
        }
    }
}
