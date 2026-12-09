package com.pa.pdfreader.features.reader.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.databinding.ItemOutlineNodeBinding
import com.pa.pdfreader.engine.renderer.PdfOutlineNode

class OutlineAdapter(
    private val items: List<PdfOutlineNode>,
    private val onNodeClicked: (pageNumber: Int) -> Unit
) : RecyclerView.Adapter<OutlineAdapter.ViewHolder>() {

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemOutlineNodeBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class ViewHolder(
        private val binding: ItemOutlineNodeBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(node: PdfOutlineNode) {
            binding.tvSectionTitle.text = node.title
            binding.tvPageNum.text = "p. ${node.pageNumber}"

            // Indent based on depth (16dp per depth level)
            val indentPixels = (node.depth * 16 * binding.root.context.resources.displayMetrics.density).toInt()
            binding.indentSpacing.layoutParams.width = indentPixels
            binding.indentSpacing.requestLayout()

            binding.root.setOnClickListener {
                onNodeClicked(node.pageNumber)
            }
        }
    }
}
