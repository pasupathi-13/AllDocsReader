package com.pa.pdfreader.features.reader.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.data.local.entities.BookmarkEntity
import com.pa.pdfreader.databinding.ItemBookmarkBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BookmarkAdapter(
    private var items: List<BookmarkEntity> = emptyList(),
    private val onBookmarkClicked: (pageNumber: Int) -> Unit,
    private val onDeleteClicked: (bookmark: BookmarkEntity) -> Unit
) : RecyclerView.Adapter<BookmarkAdapter.ViewHolder>() {

    fun updateList(newItems: List<BookmarkEntity>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemBookmarkBinding.inflate(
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
        private val binding: ItemBookmarkBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private val dateFormat = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())

        fun bind(bookmark: BookmarkEntity) {
            binding.tvBookmarkTitle.text = bookmark.title
            binding.tvBookmarkDate.text = dateFormat.format(Date(bookmark.createdAtTimestamp))

            binding.root.setOnClickListener {
                onBookmarkClicked(bookmark.pageNumber)
            }

            binding.btnDeleteBookmark.setOnClickListener {
                onDeleteClicked(bookmark)
            }
        }
    }
}
