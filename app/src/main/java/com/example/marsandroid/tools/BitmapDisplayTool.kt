package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolBitmapBinding
import java.util.Locale
import kotlin.math.max

/** Bitmap display: interprets a region of memory as 0xRRGGBB pixels. */
class BitmapDisplayTool(
    private val activity: AppCompatActivity,
    private val engine: MipsEngine
) : Tool {

    private var binding: ToolBitmapBinding? = null
    private var baseAddress = 0x10010000

    private val unitChoices = intArrayOf(1, 2, 4, 8, 16, 32)
    private val sizeChoices = intArrayOf(64, 128, 256, 512, 1024)

    override val isLive: Boolean get() = true

    override fun onCreate(container: ViewGroup) {
        val b = ToolBitmapBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.bitmapView.engine = engine
        b.bitmapBase.setText(String.format(Locale.US, "0x%08X", baseAddress))
        b.bitmapUnit.setSelection(0)
        b.bitmapSize.setSelection(2)

        b.bitmapApply.setOnClickListener { applyConfig() }
        val listener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = applyConfig()
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        b.bitmapUnit.onItemSelectedListener = listener
        b.bitmapSize.onItemSelectedListener = listener

        applyConfig()
    }

    private fun applyConfig() {
        val b = binding ?: return
        val raw = b.bitmapBase.text?.toString().orEmpty().trim()
        parseAddress(raw)?.let { baseAddress = it }

        val unit = unitChoices.getOrElse(b.bitmapUnit.selectedItemPosition) { 1 }
        val size = sizeChoices.getOrElse(b.bitmapSize.selectedItemPosition) { 256 }

        b.bitmapView.baseAddress = baseAddress
        b.bitmapView.unitWidth = unit
        b.bitmapView.unitHeight = unit
        b.bitmapView.displayWidth = size
        b.bitmapView.displayHeight = size

        val cols = max(1, size / unit)
        val words = cols * cols
        b.bitmapStatus.text = activity.getString(
            R.string.bitmap_status,
            String.format(Locale.US, "0x%08X", baseAddress),
            words
        )
    }

    private fun parseAddress(raw: String): Int? {
        if (raw.isEmpty()) return null
        return try {
            if (raw.startsWith("0x", ignoreCase = true)) raw.substring(2).toLong(16).toInt()
            else raw.toLong().toInt()
        } catch (_: NumberFormatException) {
            null
        }
    }

    override fun refresh() {
        binding?.bitmapView?.invalidate()
    }

    override fun onHidden() {
        binding?.bitmapView?.engine = null
        binding = null
    }
}
