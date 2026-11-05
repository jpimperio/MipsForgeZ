package com.example.marsandroid.ui

import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.databinding.SheetSupportBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

object SupportSheet {

    fun show(activity: AppCompatActivity) {
        val binding = SheetSupportBinding.inflate(activity.layoutInflater)
        val dialog = BottomSheetDialog(activity)
        dialog.setContentView(binding.root)

        binding.supportCloseButton.setOnClickListener { dialog.dismiss() }
        binding.supportDoneButton.setOnClickListener { dialog.dismiss() }

        val behavior = dialog.behavior
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }
}
