package com.example.marsandroid.tools

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * A simplified single-cycle MIPS datapath. Boxes and arrows that take part in the current
 * instruction are highlighted.
 */
class DatapathView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Part { PC, IM, RF, ALU, DM, WB }

    private var active: Set<Part> = emptySet()
    private val density = resources.displayMetrics.density

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * density
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowHead = Paint(Paint.ANTI_ALIAS_FLAG)

    fun show(activeParts: Set<Part>) {
        if (activeParts == active) return
        active = activeParts
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pc = RectF(0.03f * w, 0.07f * h, 0.26f * w, 0.25f * h)
        val im = RectF(0.33f * w, 0.07f * h, 0.66f * w, 0.25f * h)
        val rf = RectF(0.03f * w, 0.40f * h, 0.31f * w, 0.61f * h)
        val alu = RectF(0.38f * w, 0.40f * h, 0.59f * w, 0.61f * h)
        val dm = RectF(0.66f * w, 0.40f * h, 0.97f * w, 0.61f * h)
        val wb = RectF(0.66f * w, 0.75f * h, 0.97f * w, 0.93f * h)

        // Arrows (drawn first so boxes sit on top).
        arrow(canvas, Part.PC, Part.IM, pc.right, pc.centerY(), im.left, im.centerY())
        arrow(canvas, Part.IM, Part.RF, im.left + im.width() * 0.30f, im.bottom, rf.centerX(), rf.top)
        arrow(canvas, Part.RF, Part.ALU, rf.right, rf.centerY(), alu.left, alu.centerY())
        arrow(canvas, Part.ALU, Part.DM, alu.right, alu.centerY(), dm.left, dm.centerY())
        arrow(canvas, Part.DM, Part.WB, dm.centerX(), dm.bottom, wb.centerX(), wb.top)
        arrow(canvas, Part.ALU, Part.WB, alu.left + alu.width() * 0.25f, alu.bottom, wb.left + wb.width() * 0.25f, wb.top)
        arrow(canvas, Part.WB, Part.RF, wb.left, wb.centerY(), rf.centerX(), rf.bottom)
        arrow(canvas, Part.ALU, Part.PC, alu.left + alu.width() * 0.25f, alu.top, pc.centerX(), pc.bottom)

        box(canvas, pc, Part.PC, "PC")
        box(canvas, im, Part.IM, "Instruction\nMemory")
        box(canvas, rf, Part.RF, "Register\nFile")
        box(canvas, alu, Part.ALU, "ALU")
        box(canvas, dm, Part.DM, "Data\nMemory")
        box(canvas, wb, Part.WB, "Write\nBack")
    }

    private fun box(canvas: Canvas, rect: RectF, part: Part, label: String) {
        val isActive = part in active
        boxPaint.color = if (isActive) 0xFF6750A4.toInt() else 0x14808080
        canvas.drawRoundRect(rect, 8f * density, 8f * density, boxPaint)
        strokePaint.color = if (isActive) 0xFF8B7CF0.toInt() else 0xFF6E6E6E.toInt()
        canvas.drawRoundRect(rect, 8f * density, 8f * density, strokePaint)

        textPaint.color = if (isActive) 0xFFFFFFFF.toInt() else 0xFF8A8A8A.toInt()
        val lines = label.split('\n')
        val lineHeight = textPaint.textSize * 1.15f
        val total = lineHeight * lines.size
        var y = rect.centerY() - total / 2f + textPaint.textSize
        lines.forEach { line ->
            canvas.drawText(line, rect.centerX(), y, textPaint)
            y += lineHeight
        }
    }

    private fun arrow(canvas: Canvas, from: Part, to: Part, x1: Float, y1: Float, x2: Float, y2: Float) {
        val enabled = from in active && to in active
        val color = if (enabled) 0xFF8B7CF0.toInt() else 0xFF4A4A4A.toInt()
        arrowPaint.color = color
        arrowHead.color = color

        val dx = x2 - x1
        val dy = y2 - y1
        val length = kotlin.math.sqrt(dx * dx + dy * dy)
        if (length < 1f) return
        val ux = dx / length
        val uy = dy / length
        val head = min(10f * density, length * 0.35f)

        // Stop the line short so the arrowhead tip lands on the target.
        val ex = x2 - ux * head
        val ey = y2 - uy * head
        canvas.drawLine(x1, y1, ex, ey, arrowPaint)

        val perpX = -uy
        val perpY = ux
        val path = android.graphics.Path()
        path.moveTo(x2, y2)
        path.lineTo(ex + perpX * head * 0.45f, ey + perpY * head * 0.45f)
        path.lineTo(ex - perpX * head * 0.45f, ey - perpY * head * 0.45f)
        path.close()
        canvas.drawPath(path, arrowHead)
    }
}
