package com.example.marsandroid.tools

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.MipsEngine
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ActivityMainBinding
import com.example.marsandroid.ui.SupportSheet

/**
 * Hosts a single tool inside the main activity. The tool's content is inflated into
 * [ActivityMainBinding.toolContent] and the host takes over the screen until closed.
 */
class ToolHost(
    private val activity: AppCompatActivity,
    private val binding: ActivityMainBinding,
    private val engine: MipsEngine,
    private val onLoadSource: (String) -> Unit
) {
    private var current: Tool? = null

    val isOpen: Boolean get() = binding.toolHost.visibility == View.VISIBLE

    init {
        binding.toolBackButton.setOnClickListener { close() }
        binding.toolActionButton.visibility = View.GONE
    }

    fun open(id: ToolId) {
        val info = ToolCatalog.info(id)
        mount(
            activity.getString(info.title),
            activity.getString(info.subtitle),
            ToolCatalog.create(activity, engine, id) { text ->
                onLoadSource(text)
                close()
            }
        )
    }

    fun openHelp(menuId: Int) {
        mount(
            activity.getString(menuId),
            activity.getString(R.string.help_subtitle),
            TextTool(activity, monospace = true) { HelpContent.forTopic(menuId) }
        )
    }

    fun openAbout() {
        val version = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull().orEmpty()
        val license = runCatching {
            activity.resources.openRawResource(R.raw.mars_license).bufferedReader().use { it.readText() }
        }.getOrNull().orEmpty().trim()
        val body = buildString {
            append(activity.getString(R.string.about_app)).append('\n')
            append(activity.getString(R.string.about_subtitle)).append("\n\n")
            if (version.isNotBlank()) append(activity.getString(R.string.about_version, version)).append("\n\n")
            append(activity.getString(R.string.about_developer)).append("\n\n")
            append(activity.getString(R.string.about_support)).append("\n\n")
            append(activity.getString(R.string.about_license)).append("\n\n")
            append(activity.getString(R.string.about_disclaimer)).append("\n\n")
            if (license.isNotBlank()) {
                append(activity.getString(R.string.about_license_heading)).append('\n')
                append("----------------\n\n")
                append(license).append('\n')
            }
        }
        mount(
            activity.getString(R.string.about_title),
            activity.getString(R.string.about_subtitle),
            TextTool(activity, monospace = false) { body }
        )
        binding.toolActionButton.setText(R.string.action_support_short)
        binding.toolActionButton.visibility = View.VISIBLE
        binding.toolActionButton.setOnClickListener { SupportSheet.show(activity) }
    }

    private fun mount(title: String, subtitle: String, tool: Tool) {
        close()
        binding.toolActionButton.visibility = View.GONE
        binding.toolActionButton.setOnClickListener(null)
        binding.toolTitle.text = title
        binding.toolSubtitle.text = subtitle
        binding.toolSubtitle.visibility = if (subtitle.isBlank()) View.GONE else View.VISIBLE
        current = tool
        tool.onCreate(binding.toolContent)
        binding.toolHost.visibility = View.VISIBLE
        binding.toolHost.alpha = 0f
        binding.toolHost.animate().alpha(1f).setDuration(160).start()
        tool.onShown()
    }

    fun close() {
        current?.onHidden()
        current = null
        binding.toolContent.removeAllViews()
        binding.toolHost.visibility = View.GONE
    }

    /** Refresh the active tool after a simulator step. */
    fun refresh() {
        if (isOpen && current?.isLive == true) current?.refresh()
    }

    fun loadSource(text: String) = onLoadSource(text)
}
