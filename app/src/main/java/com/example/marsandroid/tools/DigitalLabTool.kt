package com.example.marsandroid.tools

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolLabBinding
import com.google.android.material.button.MaterialButton
import java.util.Locale

private const val PREFS_NAME = "mars_settings"
private const val KEY_LAB_DIGIT_MODE = "lab_digit_mode"

/**
 * Segment masks for the hex digits 0-F (bit 0 = a … bit 6 = g), used when the display is
 * switched to digit mode so that writing a value in 0-15 shows that hex digit.
 */
private val DIGIT_SEGMENTS = intArrayOf(
    0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07,
    0x7F, 0x6F, 0x77, 0x7C, 0x39, 0x5E, 0x79, 0x71
)

/**
 * Digital Lab Sim: two seven-segment displays and a 4x4 hex keypad driven through
 * memory-mapped I/O, matching the addresses used by the original MARS tool.
 */
class DigitalLabTool(
    private val activity: AppCompatActivity,
    private val engine: MipsEngine
) : Tool {

    private var binding: ToolLabBinding? = null
    private val keyButtons = ArrayList<MaterialButton>()
    private val prefs by lazy { activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private var digitMode = false

    override val isLive: Boolean get() = true

    override fun onCreate(container: ViewGroup) {
        val b = ToolLabBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        digitMode = prefs.getBoolean(KEY_LAB_DIGIT_MODE, false)
        b.labDigitMode.isChecked = digitMode
        b.labDigitMode.setOnCheckedChangeListener { _, checked ->
            digitMode = checked
            prefs.edit().putBoolean(KEY_LAB_DIGIT_MODE, checked).apply()
            refresh()
        }

        buildKeypad(b.labKeypad)
        b.labRelease.setOnClickListener {
            engine.mmio.releaseKey()
            refresh()
        }
        b.labClear.setOnClickListener {
            engine.mmio.clear()
            refresh()
        }
        refresh()
    }

    private fun buildKeypad(parent: LinearLayout) {
        val labels = activity.resources.getStringArray(R.array.digital_lab_keys)
        val density = activity.resources.displayMetrics.density
        val gap = (5 * density).toInt()
        for (row in 0 until 4) {
            val rowView = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                if (row > 0) setPadding(0, gap, 0, 0)
            }
            for (col in 0 until 4) {
                val index = row * 4 + col
                val button = MaterialButton(activity).apply {
                    text = labels[index]
                    textSize = 16f
                    minWidth = 0
                    minHeight = 0
                    insetTop = 0
                    insetBottom = 0
                    layoutParams = LinearLayout.LayoutParams(0, (46 * density).toInt(), 1f).apply {
                        if (col > 0) marginStart = gap
                    }
                    setOnClickListener {
                        engine.mmio.pressKey(row, col)
                        refresh()
                    }
                }
                keyButtons.add(button)
                rowView.addView(button)
            }
            parent.addView(rowView)
        }
    }

    override fun refresh() {
        val b = binding ?: return
        val mmio = engine.mmio
        val left = mmio.segLeft
        val right = mmio.segRight
        b.labSegLeft.value = if (digitMode) DIGIT_SEGMENTS[left and 0x0F] else left
        b.labSegRight.value = if (digitMode) DIGIT_SEGMENTS[right and 0x0F] else right
        b.labLeftValue.text = valueLabel(left)
        b.labRightValue.text = valueLabel(right)

        val selected = if (mmio.pressedRow >= 0) mmio.pressedRow * 4 + mmio.pressedCol else -1
        keyButtons.forEachIndexed { i, button -> button.alpha = if (i == selected) 1f else 0.45f }

        b.labStatus.text = buildString {
            append("Row select: 0x").append(String.format(Locale.US, "%X", mmio.keyRow))
            append("   ·   Counter: ")
            append(if (mmio.counterEnabled) "${mmio.counterValue}/30" else "off")
            append('\n')
            if (selected >= 0) {
                append("Latched key: ").append(activity.resources.getStringArray(R.array.digital_lab_keys)[selected])
                append("  (row ").append(mmio.pressedRow).append(", column ").append(mmio.pressedCol).append(')')
            } else {
                append("No key latched — tap a key to press it.")
            }
            append('\n')
            append(if (digitMode) "Mode: digit (low nibble decoded to a hex digit)" else "Mode: raw segment mask")
        }
    }

    private fun valueLabel(byteValue: Int): String =
        if (digitMode) {
            activity.getString(R.string.lab_value_digit, byteValue, byteValue and 0x0F)
        } else {
            activity.getString(R.string.lab_value_raw, byteValue)
        }

    override fun onHidden() {
        binding = null
        keyButtons.clear()
    }
}
