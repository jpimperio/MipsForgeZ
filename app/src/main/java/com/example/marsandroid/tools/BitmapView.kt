package com.example.marsandroid.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.example.marsandroid.MipsEngine
import kotlin.math.max
import kotlin.math.min

/**
 * Renders a region of simulator memory as pixels. Each memory word is one unit of
 * [unitWidth] x [unitHeight] pixels; the low 24 bits of the word are interpreted as 0xRRGGBB.
 */
class BitmapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var engine: MipsEngine? = null
        set(value) {
            field = value
            invalidate()
        }

    var baseAddress = 0x10010000
        set(value) { field = value; invalidate() }
    var unitWidth = 1
        set(value) { field = value; invalidate() }
    var unitHeight = 1
        set(value) { field = value; invalidate() }
    var displayWidth = 256
        set(value) { field = value; invalidate() }
    var displayHeight = 256
        set(value) { field = value; invalidate() }

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var pixels = IntArray(0)
    private var bitmap: Bitmap? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val e = engine
        if (e == null || width == 0 || height == 0) return

        val cols = max(1, displayWidth / max(1, unitWidth))
        val rows = max(1, displayHeight / max(1, unitHeight))
        val needed = cols * rows

        if (pixels.size < needed) pixels = IntArray(needed)
        var addr = baseAddress
        for (i in 0 until needed) {
            val word = e.memoryWord(addr)
            pixels[i] = 0xFF000000.toInt() or (word and 0xFFFFFF)
            addr += 4
        }

        var bmp = bitmap
        if (bmp == null || bmp.width != cols || bmp.height != rows) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
            bitmap = bmp
        }
        bmp.setPixels(pixels, 0, cols, 0, 0, cols, rows)

        val scale = min(width.toFloat() / cols, height.toFloat() / rows)
        val left = (width - cols * scale) / 2f
        val top = (height - rows * scale) / 2f
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(bmp, null, android.graphics.RectF(left, top, left + cols * scale, top + rows * scale), bitmapPaint)
    }
}
