package com.example.marsandroid.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolMmioBinding

/** Keyboard & Display simulator: type characters the program can read, see what it prints. */
class MmioTool(
    private val activity: AppCompatActivity,
    private val engine: MipsEngine
) : Tool {

    private var binding: ToolMmioBinding? = null
    private var lastText: String? = null

    override val isLive: Boolean get() = true

    override fun onCreate(container: ViewGroup) {
        val b = ToolMmioBinding.inflate(LayoutInflater.from(activity), container, false)
        container.addView(b.root)
        binding = b

        b.mmioSend.setOnClickListener { send() }
        b.mmioInput.setOnEditorActionListener { _, _, _ -> send(); true }
        b.mmioClear.setOnClickListener {
            engine.mmio.clearDisplay()
            refresh()
        }
        refresh()
    }

    private fun send() {
        val b = binding ?: return
        val text = b.mmioInput.text?.toString().orEmpty()
        if (text.isEmpty()) return
        text.forEach { engine.mmio.pushKey(it.code) }
        b.mmioInput.setText("")
        refresh()
    }

    override fun refresh() {
        val b = binding ?: return
        val text = engine.mmio.display.toString()
        if (text != lastText) {
            lastText = text
            b.mmioDisplay.text = text.ifEmpty { activity.getString(R.string.mmio_empty) }
            b.mmioScroll.post { b.mmioScroll.fullScroll(android.view.View.FOCUS_DOWN) }
        }
        b.mmioStatus.text = activity.getString(
            R.string.mmio_status,
            if (engine.mmio.keyAvailable()) 1 else 0,
            text.length
        )
    }

    override fun onHidden() {
        binding = null
        lastText = null
    }
}
