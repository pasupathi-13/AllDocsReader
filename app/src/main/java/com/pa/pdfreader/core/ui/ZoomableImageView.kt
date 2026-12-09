package com.pa.pdfreader.core.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private val matrix = Matrix()
    private val matrixValues = FloatArray(9)

    private var mode = NONE
    private val lastTouch = PointF()
    private val startTouch = PointF()

    private var minScale = 0.25f
    private var maxScale = 5f
    private var saveScale = 1f

    private val scaleDetector: ScaleGestureDetector
    private val gestureDetector: GestureDetector

    companion object {
        private const val NONE = 0
        private const val DRAG = 1
        private const val ZOOM = 2
    }

    init {
        scaleType = ScaleType.MATRIX
        imageMatrix = matrix

        scaleDetector = ScaleGestureDetector(context, ScaleListener())
        gestureDetector = GestureDetector(context, GestureListener())
    }

    fun resetZoom() {
        saveScale = 1f
        fitToScreen()
    }

    fun zoomIn() {
        val targetScale = (saveScale * 1.5f).coerceAtMost(maxScale)
        applyZoom(targetScale, width / 2f, height / 2f)
    }

    fun zoomOut() {
        val targetScale = (saveScale / 1.5f).coerceAtLeast(minScale)
        applyZoom(targetScale, width / 2f, height / 2f)
    }

    private fun applyZoom(targetScale: Float, focusX: Float, focusY: Float) {
        val factor = targetScale / saveScale
        saveScale = targetScale
        matrix.postScale(factor, factor, focusX, focusY)
        fixTranslation()
        imageMatrix = matrix
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToScreen()
    }

    private fun fitToScreen() {
        val drawable = drawable ?: return
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        val drawableWidth = drawable.intrinsicWidth.toFloat()
        val drawableHeight = drawable.intrinsicHeight.toFloat()

        if (drawableWidth <= 0 || drawableHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) return

        val scaleX = viewWidth / drawableWidth
        val scaleY = viewHeight / drawableHeight
        val scale = minOf(scaleX, scaleY)

        matrix.reset()
        val redundantXSpace = viewWidth - (scale * drawableWidth)
        val redundantYSpace = viewHeight - (scale * drawableHeight)

        matrix.postScale(scale, scale)
        matrix.postTranslate(redundantXSpace / 2f, redundantYSpace / 2f)

        saveScale = 1f
        imageMatrix = matrix
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        val currentPoint = PointF(event.x, event.y)

        when (event.action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_DOWN -> {
                lastTouch.set(currentPoint)
                startTouch.set(lastTouch)
                mode = DRAG
            }
            MotionEvent.ACTION_MOVE -> {
                if (mode == DRAG && saveScale > minScale) {
                    val deltaX = currentPoint.x - lastTouch.x
                    val deltaY = currentPoint.y - lastTouch.y
                    matrix.postTranslate(deltaX, deltaY)
                    fixTranslation()
                    lastTouch.set(currentPoint.x, currentPoint.y)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                mode = NONE
            }
        }

        imageMatrix = matrix
        // Allow parent ViewPager/RecyclerView to scroll horizontally when at minimum zoom
        if (saveScale <= minScale) {
            parent?.requestDisallowInterceptTouchEvent(false)
        } else {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        return true
    }

    private fun fixTranslation() {
        matrix.getValues(matrixValues)
        val transX = matrixValues[Matrix.MTRANS_X]
        val transY = matrixValues[Matrix.MTRANS_Y]

        val fixTransX = getFixTranslation(transX, width.toFloat(), getImageWidth())
        val fixTransY = getFixTranslation(transY, height.toFloat(), getImageHeight())

        if (fixTransX != 0f || fixTransY != 0f) {
            matrix.postTranslate(fixTransX, fixTransY)
        }
    }

    private fun getFixTranslation(trans: Float, viewSize: Float, contentSize: Float): Float {
        val minTrans: Float
        val maxTrans: Float

        if (contentSize <= viewSize) {
            minTrans = 0f
            maxTrans = viewSize - contentSize
        } else {
            minTrans = viewSize - contentSize
            maxTrans = 0f
        }

        if (trans < minTrans) return -trans + minTrans
        if (trans > maxTrans) return -trans + maxTrans
        return 0f
    }

    private fun getImageWidth(): Float {
        val d = drawable ?: return 0f
        matrix.getValues(matrixValues)
        return d.intrinsicWidth * matrixValues[Matrix.MSCALE_X]
    }

    private fun getImageHeight(): Float {
        val d = drawable ?: return 0f
        matrix.getValues(matrixValues)
        return d.intrinsicHeight * matrixValues[Matrix.MSCALE_Y]
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            mode = ZOOM
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            var mScaleFactor = detector.scaleFactor
            val origScale = saveScale
            saveScale *= mScaleFactor

            if (saveScale > maxScale) {
                saveScale = maxScale
                mScaleFactor = maxScale / origScale
            } else if (saveScale < minScale) {
                saveScale = minScale
                mScaleFactor = minScale / origScale
            }

            if (getImageWidth() <= width || getImageHeight() <= height) {
                matrix.postScale(mScaleFactor, mScaleFactor, width / 2f, height / 2f)
            } else {
                matrix.postScale(mScaleFactor, mScaleFactor, detector.focusX, detector.focusY)
            }

            fixTranslation()
            return true
        }
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (saveScale > minScale) {
                resetZoom()
            } else {
                applyZoom(2.5f, e.x, e.y)
            }
            return true
        }
    }
}
