package com.pa.pdfreader.features.reader.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.pa.pdfreader.databinding.ItemPdfPageBinding
import com.pa.pdfreader.engine.renderer.PdfRenderEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfPageAdapter(
    private val renderEngine: PdfRenderEngine,
    private val scope: CoroutineScope,
    private var isNightMode: Boolean = false
) : RecyclerView.Adapter<PdfPageAdapter.PageViewHolder>() {

    private var zoomFactor: Float = 1.0f
    private var screenWidth: Int = 1080

    var isWordDocument: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    fun setNightMode(enabled: Boolean) {
        if (isNightMode != enabled) {
            isNightMode = enabled
            notifyDataSetChanged()
        }
    }

    fun updateNightMode(enabled: Boolean) {
        setNightMode(enabled)
    }

    fun setZoomFactor(factor: Float) {
        val clamped = factor.coerceIn(0.40f, 3.5f)
        if (Math.abs(zoomFactor - clamped) > 0.01f) {
            zoomFactor = clamped
            notifyDataSetChanged()
        }
    }

    fun getZoomFactor(): Float = zoomFactor

    fun setScreenWidth(width: Int) {
        if (width > 0 && width != screenWidth) {
            screenWidth = width
        }
    }

    override fun getItemCount(): Int = renderEngine.pageCount

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        if (parent.width > 0) {
            screenWidth = parent.width
        }
        val binding = ItemPdfPageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.bind(position)
    }

    override fun onViewRecycled(holder: PageViewHolder) {
        super.onViewRecycled(holder)
        holder.cancelLoading()
    }

    inner class PageViewHolder(
        private val binding: ItemPdfPageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var renderJob: Job? = null

        fun bind(pageIndex: Int) {
            cancelLoading()

            // Proportional scaling for both dimensions:
            // For Word documents, default scale is 0.92f so there are comfortable spaces between the phone bezel corners
            val effectiveScale = if (isWordDocument) (zoomFactor * 0.92f).coerceIn(0.35f, 3.5f) else zoomFactor
            val cardWidth = (screenWidth * effectiveScale).toInt().coerceAtLeast(100)

            // Obtain exact page aspect ratio and pre-size container height proportionally (Strictly No Squashing!)
            val aspectRatio = renderEngine.getPageAspectRatio(pageIndex)
            val targetHeight = (cardWidth * aspectRatio).toInt().coerceAtLeast(100)

            val isLandscapeSlide = aspectRatio < 0.95f
            val marginV = if (isLandscapeSlide) (8 * binding.root.context.resources.displayMetrics.density).toInt() else 0

            val cardParams = binding.pageCard.layoutParams as FrameLayout.LayoutParams
            cardParams.width = cardWidth
            cardParams.gravity = android.view.Gravity.CENTER_HORIZONTAL
            cardParams.setMargins(0, marginV, 0, marginV)
            binding.pageCard.layoutParams = cardParams

            if (isLandscapeSlide) {
                binding.pageCard.radius = 6 * binding.root.context.resources.displayMetrics.density
            } else {
                binding.pageCard.radius = 0f
            }

            val imgParams = binding.pageImageView.layoutParams
            imgParams.width = cardWidth
            imgParams.height = targetHeight
            binding.pageImageView.layoutParams = imgParams

            binding.tvPageBadge.visibility = View.GONE

            if (isNightMode) {
                binding.pageCard.setCardBackgroundColor(Color.BLACK)
            } else {
                binding.pageCard.setCardBackgroundColor(Color.WHITE)
            }

            // Check if page is already cached in memory
            val cachedBitmap = renderEngine.getCachedPage(pageIndex, isNightMode)
            if (cachedBitmap != null && !cachedBitmap.isRecycled) {
                // Instantly display cached bitmap with zero delay (0ms) and skip rendering
                binding.pageImageView.setImageBitmap(cachedBitmap)
                binding.progressBar.visibility = View.GONE
                return
            }

            if (binding.pageImageView.drawable != null) {
                binding.progressBar.visibility = View.GONE
            } else {
                binding.progressBar.visibility = View.VISIBLE
            }

            renderJob = scope.launch {
                val renderTargetWidth = maxOf((screenWidth * zoomFactor).toInt(), cardWidth).coerceIn(480, 2400)
                val bitmap = renderEngine.renderPage(
                    pageIndex = pageIndex,
                    targetWidth = renderTargetWidth,
                    isInvertColors = isNightMode
                )

                withContext(Dispatchers.Main) {
                    if (bindingAdapterPosition == pageIndex) {
                        binding.progressBar.visibility = View.GONE
                        if (bitmap != null) {
                            binding.pageImageView.setImageBitmap(bitmap)
                        }
                    }
                }
            }
        }

        fun cancelLoading() {
            renderJob?.cancel()
            renderJob = null
        }
    }
}
