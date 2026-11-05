package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolFloatBinding

/** Decimal to IEEE 754 converter, mirroring the original MARS Floating Point Representation tool. */
class FloatRepresentationTool(private val activity: AppCompatActivity) : Tool {

    private var binding: ToolFloatBinding? = null

    override fun onCreate(container: ViewGroup) {
        val b = ToolFloatBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.floatConvertButton.setOnClickListener { convert() }
        b.floatModeGroup.setOnCheckedChangeListener { _, _ -> convert() }
        b.floatInput.setText("3.14")
        convert()
    }

    private fun convert() {
        val b = binding ?: return
        val raw = b.floatInput.text?.toString().orEmpty().trim()
        val single = b.floatSingle.isChecked
        if (raw.isEmpty()) {
            b.floatInputLayout.error = null
            b.floatResult.text = ""
            return
        }
        val parsed = raw.toDoubleOrNull()
        if (parsed == null) {
            b.floatInputLayout.error = activity.getString(R.string.tool_float_error)
            b.floatResult.text = ""
            return
        }
        b.floatInputLayout.error = null
        b.floatResult.text = ToolFormatters.floatRepresentation(parsed, single)
    }

    override fun onHidden() {
        binding = null
    }
}
