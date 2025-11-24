package com.example.qr_scanner

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class ScannerOverlay(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxRect = RectF()

    // Settings
    private val maskColor = Color.parseColor("#99000000") // Semi-transparent black
    private val borderColor = Color.WHITE
    private val boxSize = 0.7f // Box uses 70% of the screen width
    private val cornerRadius = 20f // Rounded corners

    init {
        borderPaint.color = borderColor
        borderPaint.style = Paint.Style.STROKE
        borderPaint.strokeWidth = 8f // Thickness of the border
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val boxSideLength = width * boxSize
        val halfBox = boxSideLength / 2f

        // Define the square box in the center
        boxRect.set(
            cx - halfBox,
            cy - halfBox,
            cx + halfBox,
            cy + halfBox
        )

        // 1. Draw the semi-transparent background using a Path logic
        // We define the whole screen, then subtract the box from it.
        val path = Path()
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        path.addRoundRect(boxRect, cornerRadius, cornerRadius, Path.Direction.CCW)

        paint.color = maskColor
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)

        // 2. Draw the white border around the box
        canvas.drawRoundRect(boxRect, cornerRadius, cornerRadius, borderPaint)
    }
}