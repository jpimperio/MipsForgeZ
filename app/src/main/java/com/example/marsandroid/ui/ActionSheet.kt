package com.example.marsandroid.ui

import android.view.View
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.R
import com.example.marsandroid.databinding.ItemSheetActionBinding
import com.example.marsandroid.databinding.SheetActionsBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

object ActionSheet {

    private val groups = listOf(
        R.id.group_file to listOf(
            R.id.action_new,
            R.id.action_open,
            R.id.action_close,
            R.id.action_save,
            R.id.action_save_as,
            R.id.action_save_all,
            R.id.action_dump_memory,
            R.id.action_print_source,
            R.id.action_print_output
        ),
        R.id.group_edit to listOf(
            R.id.action_undo,
            R.id.action_redo,
            R.id.action_cut,
            R.id.action_copy,
            R.id.action_paste,
            R.id.action_select_all,
            R.id.action_find,
            R.id.action_replace
        ),
        R.id.group_run to listOf(
            R.id.action_assemble,
            R.id.action_go,
            R.id.action_step,
            R.id.action_backstep,
            R.id.action_pause,
            R.id.action_stop,
            R.id.action_reset,
            R.id.action_clear_breakpoints,
            R.id.action_toggle_breakpoints
        ),
        R.id.group_tools to listOf(
            R.id.tool_bht,
            R.id.tool_bitmap,
            R.id.tool_cache,
            R.id.tool_digital_lab,
            R.id.tool_float,
            R.id.tool_counter,
            R.id.tool_statistics,
            R.id.tool_intro,
            R.id.tool_mmio,
            R.id.tool_memviz,
            R.id.tool_xray,
            R.id.tool_hunt
        ),
        R.id.group_help to listOf(
            R.id.help_basic,
            R.id.help_pseudo,
            R.id.help_directives,
            R.id.help_syscalls,
            R.id.help_exceptions,
            R.id.help_macros
        )
    )

    fun show(
        activity: AppCompatActivity,
        isEnabled: (Int) -> Boolean,
        onAction: (Int) -> Unit
    ) {
        val binding = SheetActionsBinding.inflate(activity.layoutInflater)
        val dialog = BottomSheetDialog(activity)
        dialog.setContentView(binding.root)

        val menu = PopupMenu(activity, View(activity)).menu
        activity.menuInflater.inflate(R.menu.main_menu, menu)

        fun render(ids: List<Int>) {
            binding.actionList.removeAllViews()
            ids.forEach { id ->
                val item = ItemSheetActionBinding.inflate(
                    activity.layoutInflater,
                    binding.actionList,
                    false
                )
                item.actionIcon.setImageResource(iconFor(id))
                item.actionTitle.text =
                    menu.findItem(id)?.title ?: activity.getString(android.R.string.ok)
                val enabled = isEnabled(id)
                item.root.isEnabled = enabled
                item.root.alpha = if (enabled) 1f else 0.38f
                item.root.setOnClickListener {
                    dialog.dismiss()
                    onAction(id)
                }
                binding.actionList.addView(item.root)
            }
        }

        binding.actionGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val groupId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            groups.firstOrNull { it.first == groupId }?.let { render(it.second) }
        }
        binding.actionGroup.check(R.id.group_file)
        render(groups.first().second)

        val settingsEnabled = isEnabled(R.id.action_settings)
        binding.settingsButton.isEnabled = settingsEnabled
        binding.settingsButton.alpha = if (settingsEnabled) 1f else 0.38f
        binding.settingsButton.setOnClickListener {
            dialog.dismiss()
            onAction(R.id.action_settings)
        }

        val aboutEnabled = isEnabled(R.id.action_about)
        binding.aboutButton.isEnabled = aboutEnabled
        binding.aboutButton.alpha = if (aboutEnabled) 1f else 0.38f
        binding.aboutButton.setOnClickListener {
            dialog.dismiss()
            onAction(R.id.action_about)
        }

        val supportEnabled = isEnabled(R.id.action_support)
        binding.supportButton.isEnabled = supportEnabled
        binding.supportButton.alpha = if (supportEnabled) 1f else 0.38f
        binding.supportButton.setOnClickListener {
            dialog.dismiss()
            onAction(R.id.action_support)
        }

        binding.sheetCloseButton.setOnClickListener { dialog.dismiss() }

        val behavior = dialog.behavior
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun iconFor(id: Int): Int = when (id) {
        R.id.action_new -> R.drawable.ic_file_new
        R.id.action_open -> R.drawable.ic_folder_open
        R.id.action_close -> R.drawable.ic_close
        R.id.action_save, R.id.action_save_as, R.id.action_save_all -> R.drawable.ic_save
        R.id.action_print_source, R.id.action_print_output, R.id.action_dump_memory ->
            R.drawable.ic_console
        R.id.action_undo -> R.drawable.ic_undo
        R.id.action_redo -> R.drawable.ic_redo
        R.id.action_cut, R.id.action_paste, R.id.action_select_all -> R.drawable.ic_edit
        R.id.action_copy -> R.drawable.ic_copy
        R.id.action_find, R.id.action_replace -> R.drawable.ic_search
        R.id.action_assemble -> R.drawable.ic_assemble
        R.id.action_go -> R.drawable.ic_play
        R.id.action_step, R.id.action_backstep -> R.drawable.ic_step
        R.id.action_pause -> R.drawable.ic_pause
        R.id.action_stop -> R.drawable.ic_stop
        R.id.action_reset -> R.drawable.ic_reset
        R.id.action_clear_breakpoints -> R.drawable.ic_clear
        R.id.action_toggle_breakpoints -> R.drawable.ic_breakpoint
        R.id.help_basic, R.id.help_pseudo, R.id.help_directives, R.id.help_syscalls,
        R.id.help_exceptions, R.id.help_macros -> R.drawable.ic_help
        R.id.action_settings -> R.drawable.ic_settings
        R.id.action_about -> R.drawable.ic_info
        else -> R.drawable.ic_tools
    }
}
