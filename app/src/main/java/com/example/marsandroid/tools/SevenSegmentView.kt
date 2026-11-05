package com.example.marsandroid.tools

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * A seven-segment digit. [value] is a segment bit mask: bit0=a, bit1=b ... bit6=g, bit7=decimal point,
 * matching the original MARS Digital Lab Sim.
 */
class SevenSegmentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var value = 0
        set(v) {
            field = v and 0xFF
            invalidate()
        }

    private val onPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(239, 68, 68)
    }
    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(50, 128, 128, 128)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pad = min(w, h) * 0.10f
        val left = pad
        val top = pad
        val right = w - pad
        val bottom = h - pad
        val stroke = min(w, h) * 0.11f
        onPaint.strokeWidth = stroke
        offPaint.strokeWidth = stroke

        fun seg(bit: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
            val paint = if (value and (1 shl bit) != 0) onPaint else offPaint
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        val midY = (top + bottom) / 2f
        // a, b, c, d, e, f, g
        seg(0, left + stroke, top, right - stroke, top)
        seg(1, right, top + stroke, right, midY - stroke / 2f)
        seg(2, right, midY + stroke / 2f, right, bottom - stroke)
        seg(3, left + stroke, bottom, right - stroke, bottom)
        seg(4, left, midY + stroke / 2f, left, bottom - stroke)
        seg(5, left, top + stroke, left, midY - stroke / 2f)
        seg(6, left + stroke, midY, right - stroke, midY)
        if (value and 0x80 != 0) {
            canvas.drawCircle(right, bottom, stroke * 0.6f, onPaint)
        }
    }
}
