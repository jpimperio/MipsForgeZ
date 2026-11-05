package com.example.marsandroid

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.max

/**
 * Multi-line code editor that draws its own line-number gutter directly from the text
 * [android.text.Layout]. Because the numbers are derived from the same layout that renders the
 * code, they stay aligned and keep counting correctly even when lines soft-wrap.
 */
class CodeEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    var onGutterTap: ((Int) -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null

    private var lineNumbersVisible = true
    private var breakpoints: Set<Int> = emptySet()
    private var activeLine = 0

    private var gutterWidth = 0
    private var textPaddingLeft = 0
    private var gutterCornerRadius = 0f

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val dotArea = dp(18f)
    private val dotRadius = dp(4f)
    private val numberRightPad = dp(10f)
    private val gapAfterDot = dp(4f)
    private val activeBarWidth = dp(3f)
    private val dividerWidth = dp(1f)

    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val gutterBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dividerWidth
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activeRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activeBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val gutterPath = Path()

    private var gutterTextColor = 0
    private var gutterActiveTextColor = 0
    private var breakpointColor = 0

    private var downX = 0f
    private var downY = 0f
    private var initialized = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        gutterCornerRadius = resources.getDimension(R.dimen.card_radius)
        textPaddingLeft = paddingLeft
        gutterBgPaint.color = ContextCompat.getColor(context, R.color.surface_container_high)
        gutterTextColor = ContextCompat.getColor(context, R.color.gutter_text)
        gutterActiveTextColor = ContextCompat.getColor(context, R.color.gutter_active_text)
        breakpointColor = ContextCompat.getColor(context, R.color.breakpoint)
        dotPaint.color = breakpointColor
        activeRowPaint.color = ContextCompat.getColor(context, R.color.line_active_overlay)
        activeBarPaint.color = ContextCompat.getColor(context, R.color.line_active_bar)
        dividerPaint.color = ContextCompat.getColor(context, R.color.gutter_divider)
        numberPaint.color = gutterTextColor
        numberPaint.textSize = textSize
        numberPaint.typeface = typeface
        setWillNotDraw(false)
        initialized = true
        updateGutterMetrics()
    }

    fun setLineNumbersVisible(visible: Boolean) {
        if (lineNumbersVisible == visible) return
        lineNumbersVisible = visible
        updateGutterMetrics()
        invalidate()
    }

    fun setBreakpoints(lines: Set<Int>) {
        breakpoints = HashSet(lines)
        invalidate()
    }

    fun setActiveLine(line: Int) {
        if (activeLine == line) return
        activeLine = line
        invalidate()
    }

    /** Scrolls so the given 1-based logical line sits near the top third of the view. */
    fun scrollToLine(line: Int) {
        val layout = layout ?: return
        val offset = offsetOfLine(line)
        val visual = layout.getLineForOffset(offset)
        val target = extendedPaddingTop + layout.getLineTop(visual) - height / 3
        scrollTo(0, max(0, target))
    }

    /** Scrolls so the given character offset sits near the top third of the view. */
    fun scrollToOffset(offset: Int) {
        val layout = layout ?: return
        val visual = layout.getLineForOffset(offset.coerceIn(0, text?.length ?: 0))
        val target = extendedPaddingTop + layout.getLineTop(visual) - height / 3
        scrollTo(0, max(0, target))
    }

    override fun setTextSize(unit: Int, size: Float) {
        super.setTextSize(unit, size)
        if (!initialized) return
        numberPaint.textSize = textSize
        updateGutterMetrics()
    }

    override fun onTextChanged(
        text: CharSequence?,
        start: Int,
        lengthBefore: Int,
        lengthAfter: Int
    ) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        updateGutterMetrics()
        invalidate()
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelectionChanged?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        val layout = layout
        if (layout == null) {
            super.onDraw(canvas)
            return
        }
        numberPaint.typeface = typeface
        numberPaint.textSize = textSize

        val scrollY = scrollY
        val scrollX = scrollX
        val left = scrollX.toFloat()
        val top = scrollY.toFloat()
        val bottom = (scrollY + height).toFloat()

        if (lineNumbersVisible && gutterWidth > 0) {
            val right = scrollX + gutterWidth.toFloat()
            gutterPath.reset()
            val r = gutterCornerRadius
            gutterPath.moveTo(left, top + r)
            gutterPath.quadTo(left, top, left + r, top)
            gutterPath.lineTo(right, top)
            gutterPath.lineTo(right, bottom)
            gutterPath.lineTo(left + r, bottom)
            gutterPath.quadTo(left, bottom, left, bottom - r)
            gutterPath.close()
            canvas.drawPath(gutterPath, gutterBgPaint)
        }

        val contentTop = extendedPaddingTop
        val maxScroll = max(0, layout.height - height)
        val clampedY = scrollY.coerceIn(0, maxScroll)
        val firstLine = layout.getLineForVertical((clampedY - contentTop).coerceAtLeast(0))
        val lastLine = layout.getLineForVertical((clampedY + height - contentTop).coerceAtLeast(0))

        if (activeLine > 0) {
            val activeOffset = offsetOfLine(activeLine)
            val activeVisual = layout.getLineForOffset(activeOffset)
            if (activeVisual in firstLine..lastLine) {
                val lt = contentTop + layout.getLineTop(activeVisual).toFloat()
                val lb = contentTop + layout.getLineBottom(activeVisual).toFloat()
                canvas.drawRect(left, lt, width.toFloat(), lb, activeRowPaint)
                if (lineNumbersVisible) {
                    canvas.drawRect(left, lt, left + activeBarWidth, lb, activeBarPaint)
                }
            }
        }

        super.onDraw(canvas)

        if (!lineNumbersVisible || gutterWidth == 0) return

        val numberRight = scrollX + gutterWidth - numberRightPad
        val dotCenterX = scrollX + dotArea / 2f
        val text = text ?: return

        var logicalNumber = 1
        var scan = 0
        val firstStart = layout.getLineStart(firstLine)
        while (scan < firstStart && scan < text.length) {
            if (text[scan] == '\n') logicalNumber++
            scan++
        }

        for (visual in firstLine..lastLine) {
            val lineStart = layout.getLineStart(visual)
            while (scan < lineStart && scan < text.length) {
                if (text[scan] == '\n') logicalNumber++
                scan++
            }
            val isLogicalStart = visual == 0 || (lineStart > 0 && text[lineStart - 1] == '\n')
            if (!isLogicalStart) continue

            val baseline = contentTop + layout.getLineBaseline(visual).toFloat()
            numberPaint.color = if (logicalNumber == activeLine) gutterActiveTextColor else gutterTextColor
            canvas.drawText(logicalNumber.toString(), numberRight, baseline, numberPaint)

            if (logicalNumber in breakpoints) {
                val lineTop = contentTop + layout.getLineTop(visual).toFloat()
                val lineBottom = contentTop + layout.getLineBottom(visual).toFloat()
                canvas.drawCircle(dotCenterX, (lineTop + lineBottom) / 2f, dotRadius, dotPaint)
            }
        }

        val dividerX = scrollX + gutterWidth - dividerWidth / 2f
        canvas.drawLine(dividerX, top, dividerX, bottom, dividerPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_UP -> {
                if (lineNumbersVisible && gutterWidth > 0 &&
                    event.x <= gutterWidth &&
                    abs(event.x - downX) <= touchSlop &&
                    abs(event.y - downY) <= touchSlop
                ) {
                    val layout = layout
                    if (layout != null) {
                        val visual = layout.getLineForVertical((event.y + scrollY - extendedPaddingTop).toInt().coerceAtLeast(0))
                        val line = logicalLineForVisual(layout, visual)
                        if (line > 0) {
                            onGutterTap?.invoke(line)
                            return true
                        }
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateGutterMetrics() {
        if (!initialized) return
        val digits = max(2, lineCount().toString().length)
        val numberWidth = numberPaint.measureText("0".repeat(digits))
        val newGutterWidth = if (lineNumbersVisible) {
            (dotArea + gapAfterDot + numberWidth + numberRightPad).toInt()
        } else {
            0
        }
        if (newGutterWidth != gutterWidth) {
            gutterWidth = newGutterWidth
        }
        val newLeft = textPaddingLeft + gutterWidth
        if (paddingLeft != newLeft) {
            setPadding(newLeft, paddingTop, paddingRight, paddingBottom)
        }
    }

    private fun lineCount(): Int {
        val text = text ?: return 1
        var count = 1
        for (i in 0 until text.length) if (text[i] == '\n') count++
        return count
    }

    private fun logicalLineForVisual(layout: android.text.Layout, visual: Int): Int {
        val text = text ?: return 1
        val start = layout.getLineStart(visual)
        var line = 1
        for (i in 0 until start.coerceAtMost(text.length)) if (text[i] == '\n') line++
        return line
    }

    private fun offsetOfLine(line: Int): Int {
        val text = text ?: return 0
        if (line <= 1) return 0
        var seen = 1
        for (i in 0 until text.length) {
            if (text[i] == '\n') {
                seen++
                if (seen == line) return i + 1
            }
        }
        return text.length
    }
}
