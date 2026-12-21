package com.itexi.smoothpdfreader

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import kotlin.math.max
import kotlin.math.min

class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val cropRect = RectF()
    private val imageDisplayRect = RectF()

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0000000")
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#80FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val handleRadius = 24f
    private val touchRadius = 60f
    private val minCropSize = 120f

    private var activeTouchMode = TouchMode.NONE
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private enum class TouchMode {
        NONE, CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, TOP, RIGHT, BOTTOM
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (cropRect.isEmpty) return

        // 1. Draw dimmed overlay outside cropRect
        canvas.drawRect(0f, 0f, width.toFloat(), cropRect.top, dimPaint)
        canvas.drawRect(0f, cropRect.top, cropRect.left, cropRect.bottom, dimPaint)
        canvas.drawRect(cropRect.right, cropRect.top, width.toFloat(), cropRect.bottom, dimPaint)
        canvas.drawRect(0f, cropRect.bottom, width.toFloat(), height.toFloat(), dimPaint)

        // 2. Draw border
        canvas.drawRect(cropRect, borderPaint)

        // 3. Draw Rule of Thirds grid
        val thirdW = cropRect.width() / 3f
        val thirdH = cropRect.height() / 3f
        canvas.drawLine(cropRect.left + thirdW, cropRect.top, cropRect.left + thirdW, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left + thirdW * 2, cropRect.top, cropRect.left + thirdW * 2, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdH, cropRect.right, cropRect.top + thirdH, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdH * 2, cropRect.right, cropRect.top + thirdH * 2, gridPaint)

        // 4. Draw Corner Handles
        canvas.drawCircle(cropRect.left, cropRect.top, handleRadius, handlePaint)
        canvas.drawCircle(cropRect.right, cropRect.top, handleRadius, handlePaint)
        canvas.drawCircle(cropRect.left, cropRect.bottom, handleRadius, handlePaint)
        canvas.drawCircle(cropRect.right, cropRect.bottom, handleRadius, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                activeTouchMode = getTouchMode(x, y)
                lastTouchX = x
                lastTouchY = y
                return activeTouchMode != TouchMode.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeTouchMode != TouchMode.NONE) {
                    val dx = x - lastTouchX
                    val dy = y - lastTouchY
                    moveCropRect(dx, dy)
                    lastTouchX = x
                    lastTouchY = y
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeTouchMode = TouchMode.NONE
            }
        }
        return super.onTouchEvent(event)
    }

    private fun getTouchMode(x: Float, y: Float): TouchMode {
        if (isNear(x, y, cropRect.left, cropRect.top)) return TouchMode.TOP_LEFT
        if (isNear(x, y, cropRect.right, cropRect.top)) return TouchMode.TOP_RIGHT
        if (isNear(x, y, cropRect.left, cropRect.bottom)) return TouchMode.BOTTOM_LEFT
        if (isNear(x, y, cropRect.right, cropRect.bottom)) return TouchMode.BOTTOM_RIGHT

        if (cropRect.contains(x, y)) return TouchMode.CENTER
        return TouchMode.NONE
    }

    private fun isNear(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val dx = x1 - x2
        val dy = y1 - y2
        return (dx * dx + dy * dy) <= (touchRadius * touchRadius)
    }

    private fun moveCropRect(dx: Float, dy: Float) {
        val bounds = if (!imageDisplayRect.isEmpty) imageDisplayRect else RectF(0f, 0f, width.toFloat(), height.toFloat())

        when (activeTouchMode) {
            TouchMode.CENTER -> {
                var newLeft = cropRect.left + dx
                var newTop = cropRect.top + dy
                var newRight = cropRect.right + dx
                var newBottom = cropRect.bottom + dy

                if (newLeft < bounds.left) {
                    newRight += bounds.left - newLeft
                    newLeft = bounds.left
                }
                if (newRight > bounds.right) {
                    newLeft -= newRight - bounds.right
                    newRight = bounds.right
                }
                if (newTop < bounds.top) {
                    newBottom += bounds.top - newTop
                    newTop = bounds.top
                }
                if (newBottom > bounds.bottom) {
                    newTop -= newBottom - bounds.bottom
                    newBottom = bounds.bottom
                }
                cropRect.set(newLeft, newTop, newRight, newBottom)
            }
            TouchMode.TOP_LEFT -> {
                cropRect.left = min(max(cropRect.left + dx, bounds.left), cropRect.right - minCropSize)
                cropRect.top = min(max(cropRect.top + dy, bounds.top), cropRect.bottom - minCropSize)
            }
            TouchMode.TOP_RIGHT -> {
                cropRect.right = max(min(cropRect.right + dx, bounds.right), cropRect.left + minCropSize)
                cropRect.top = min(max(cropRect.top + dy, bounds.top), cropRect.bottom - minCropSize)
            }
            TouchMode.BOTTOM_LEFT -> {
                cropRect.left = min(max(cropRect.left + dx, bounds.left), cropRect.right - minCropSize)
                cropRect.bottom = max(min(cropRect.bottom + dy, bounds.bottom), cropRect.top + minCropSize)
            }
            TouchMode.BOTTOM_RIGHT -> {
                cropRect.right = max(min(cropRect.right + dx, bounds.right), cropRect.left + minCropSize)
                cropRect.bottom = max(min(cropRect.bottom + dy, bounds.bottom), cropRect.top + minCropSize)
            }
            else -> {}
        }
    }

    fun initForBitmap(bitmap: Bitmap, imageView: ImageView) {
        post {
            val viewWidth = imageView.width.toFloat()
            val viewHeight = imageView.height.toFloat()

            if (viewWidth <= 0 || viewHeight <= 0 || bitmap.width <= 0 || bitmap.height <= 0) return@post

            val bitmapAspect = bitmap.width.toFloat() / bitmap.height.toFloat()
            val viewAspect = viewWidth / viewHeight

            var displayW: Float
            var displayH: Float

            if (bitmapAspect > viewAspect) {
                displayW = viewWidth
                displayH = viewWidth / bitmapAspect
            } else {
                displayH = viewHeight
                displayW = viewHeight * bitmapAspect
            }

            val left = (viewWidth - displayW) / 2f
            val top = (viewHeight - displayH) / 2f
            imageDisplayRect.set(left, top, left + displayW, top + displayH)

            // Initial crop box inset by 10%
            val insetX = displayW * 0.05f
            val insetY = displayH * 0.05f
            cropRect.set(
                imageDisplayRect.left + insetX,
                imageDisplayRect.top + insetY,
                imageDisplayRect.right - insetX,
                imageDisplayRect.bottom - insetY
            )
            invalidate()
        }
    }

    fun getCroppedBitmap(bitmap: Bitmap, imageView: ImageView): Bitmap? {
        if (cropRect.isEmpty || imageDisplayRect.isEmpty) return null

        try {
            val scaleX = bitmap.width.toFloat() / imageDisplayRect.width()
            val scaleY = bitmap.height.toFloat() / imageDisplayRect.height()

            val cropLeftInDisplay = max(0f, cropRect.left - imageDisplayRect.left)
            val cropTopInDisplay = max(0f, cropRect.top - imageDisplayRect.top)

            val srcX = (cropLeftInDisplay * scaleX).toInt()
            val srcY = (cropTopInDisplay * scaleY).toInt()
            val srcW = (cropRect.width() * scaleX).toInt()
            val srcH = (cropRect.height() * scaleY).toInt()

            val validX = max(0, min(srcX, bitmap.width - 1))
            val validY = max(0, min(srcY, bitmap.height - 1))
            val validW = max(1, min(srcW, bitmap.width - validX))
            val validH = max(1, min(srcH, bitmap.height - validY))

            return Bitmap.createBitmap(bitmap, validX, validY, validW, validH)
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }
}
