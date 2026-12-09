package com.pa.pdfreader.features.reader.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.R
import com.pa.pdfreader.databinding.ItemDocParagraphBinding

class DocParagraphAdapter(
    private var title: String = "",
    private var stats: String = "",
    private var paragraphs: List<String> = emptyList(),
    private var fontSize: Float = 15f,
    private var isNightMode: Boolean = false
) : RecyclerView.Adapter<DocParagraphAdapter.ParagraphViewHolder>() {

    constructor(paragraphs: List<String>, fontSize: Float, isNightMode: Boolean) : this(
        title = "",
        stats = "",
        paragraphs = paragraphs,
        fontSize = fontSize,
        isNightMode = isNightMode
    )

    fun updateData(newTitle: String, newStats: String, newParagraphs: List<String>) {
        title = newTitle
        stats = newStats
        paragraphs = newParagraphs
        notifyDataSetChanged()
    }

    fun updateData(newParagraphs: List<String>) {
        paragraphs = newParagraphs
        notifyDataSetChanged()
    }

    fun setDocumentMetadata(newTitle: String, wordCount: Int, readTimeMin: Int) {
        title = newTitle
        stats = ""
        notifyDataSetChanged()
    }

    fun updateFontSize(newFontSize: Float) {
        fontSize = newFontSize
        notifyDataSetChanged()
    }

    fun setFontSize(newFontSize: Float) = updateFontSize(newFontSize)

    fun updateNightMode(night: Boolean) {
        isNightMode = night
        notifyDataSetChanged()
    }

    fun setNightMode(night: Boolean) = updateNightMode(night)

    override fun getItemCount(): Int = paragraphs.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ParagraphViewHolder {
        val binding = ItemDocParagraphBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ParagraphViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ParagraphViewHolder, position: Int) {
        holder.bind(paragraphs[position], fontSize, isNightMode)
    }

    class ParagraphViewHolder(private val binding: ItemDocParagraphBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(paragraph: String, fontSize: Float, isNight: Boolean) {
            binding.tvParagraphText.text = paragraph
            binding.tvParagraphText.textSize = fontSize

            if (isNight) {
                binding.tvParagraphText.setTextColor(Color.parseColor("#E2E8F0"))
            } else {
                val primary = ContextCompat.getColor(binding.root.context, R.color.text_primary)
                binding.tvParagraphText.setTextColor(primary)
            }
        }
    }
}
