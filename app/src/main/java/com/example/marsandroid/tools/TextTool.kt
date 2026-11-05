package com.example.marsandroid.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ToolTextBinding

/**
 * A tool that renders scrollable text and optionally an action button. Used for the read-only
 * analysis tools, the help topics and the about screen.
 */
class TextTool(
    private val activity: AppCompatActivity,
    private val monospace: Boolean = true,
    private val actionLabel: Int? = null,
    private val onAction: (() -> Unit)? = null,
    private val engine: MipsEngine? = null,
    private val provider: () -> CharSequence
) : Tool {

    private var binding: ToolTextBinding? = null

    override val isLive: Boolean get() = engine != null

    override fun onCreate(container: ViewGroup) {
        val b = ToolTextBinding.inflate(LayoutInflater.from(activity), container, false)
        val body: TextView = b.toolBody
        if (!monospace) {
            body.typeface = android.graphics.Typeface.SANS_SERIF
            body.setLineSpacing(0f, 1.15f)
        }
        if (actionLabel != null && onAction != null) {
            b.toolTextAction.visibility = View.VISIBLE
            b.toolTextAction.setText(actionLabel)
            b.toolTextAction.setOnClickListener { onAction.invoke(); refresh() }
        } else {
            b.toolTextAction.visibility = View.GONE
        }
        b.toolCopyButton.setOnClickListener {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(
                ClipData.newPlainText(activity.getString(R.string.app_name), b.toolBody.text)
            )
            Toast.makeText(activity, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
        }
        container.addView(b.root)
        binding = b
        refresh()
    }

    override fun refresh() {
        val b = binding ?: return
        val scroll = b.root as? android.widget.ScrollView
        val y = scroll?.scrollY ?: 0
        b.toolBody.text = provider()
        scroll?.let { it.post { it.scrollTo(0, y) } }
    }

    override fun onHidden() {
        binding = null
    }
}
