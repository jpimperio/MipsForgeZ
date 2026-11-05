package com.example.marsandroid.ui

import androidx.appcompat.app.AppCompatActivity
import com.example.marsandroid.databinding.SheetOnboardingBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

object OnboardingSheet {

    fun show(
        activity: AppCompatActivity,
        onSample: () -> Unit,
        onEmpty: () -> Unit,
        onTools: () -> Unit
    ) {
        val binding = SheetOnboardingBinding.inflate(activity.layoutInflater)
        val dialog = BottomSheetDialog(activity)
        dialog.setContentView(binding.root)

        binding.onboardingSampleButton.setOnClickListener {
            dialog.dismiss()
            onSample()
        }
        binding.onboardingEmptyButton.setOnClickListener {
            dialog.dismiss()
            onEmpty()
        }
        binding.onboardingToolsButton.setOnClickListener {
            dialog.dismiss()
            onTools()
        }
        binding.onboardingSkipButton.setOnClickListener { dialog.dismiss() }

        val behavior = dialog.behavior
        behavior.skipCollapsed = true
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }
}
