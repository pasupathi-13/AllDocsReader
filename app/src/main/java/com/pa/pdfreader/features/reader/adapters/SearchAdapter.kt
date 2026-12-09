package com.pa.pdfreader.features.reader.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.databinding.ItemSearchResultBinding
import com.pa.pdfreader.engine.renderer.SearchMatch

class SearchAdapter(
    private val matches: List<SearchMatch>,
    private val onMatchClicked: (match: SearchMatch) -> Unit
) : RecyclerView.Adapter<SearchAdapter.ViewHolder>() {

    override fun getItemCount(): Int = matches.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSearchResultBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(matches[position])
    }

    inner class ViewHolder(
        private val binding: ItemSearchResultBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(match: SearchMatch) {
            binding.tvMatchBadge.text = "Page ${match.pageNumber}"
            binding.tvMatchCount.text = "Match #${match.occurrenceIndex}"
            binding.tvSnippet.text = match.snippet

            binding.root.setOnClickListener {
                onMatchClicked(match)
            }
        }
    }
}
