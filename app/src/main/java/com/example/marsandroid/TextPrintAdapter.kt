package com.example.marsandroid

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.text.TextPaint
import kotlin.math.max

class TextPrintAdapter(
    private val context: Context,
    private val jobName: String,
    private val lines: List<String>
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(jobName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount(newAttributes))
            .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val document = PdfDocument()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10f
            typeface = android.graphics.Typeface.MONOSPACE
        }
        val pagesToWrite = pageCount(null)
        try {
            for (page in 1..pagesToWrite) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    document.close()
                    return
                }
                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, page).create()
                val pdfPage = document.startPage(pageInfo)
                val canvas: Canvas = pdfPage.canvas
                val margin = 40f
                val lineHeight = paint.fontMetrics.descent - paint.fontMetrics.ascent + 2f
                val pageLines = linesPerPage(paint, lineHeight)
                val start = (page - 1) * pageLines
                var y = margin + (-paint.fontMetrics.ascent)
                for (i in start until minOf(start + pageLines, lines.size)) {
                    canvas.drawText(lines[i], margin, y, paint)
                    y += lineHeight
                }
                document.finishPage(pdfPage)
            }
            document.writeTo(java.io.FileOutputStream(destination.fileDescriptor))
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (t: Throwable) {
            callback.onWriteFailed(t.message)
        } finally {
            document.close()
        }
    }

    private fun linesPerPage(paint: TextPaint, lineHeight: Float): Int {
        val usable = 842f - 80f
        return max(1, (usable / lineHeight).toInt())
    }

    private fun pageCount(attributes: PrintAttributes?): Int {
        val paint = TextPaint().apply { textSize = 10f }
        val lineHeight = paint.fontMetrics.descent - paint.fontMetrics.ascent + 2f
        val perPage = linesPerPage(paint, lineHeight)
        return max(1, (lines.size + perPage - 1) / perPage)
    }
}
