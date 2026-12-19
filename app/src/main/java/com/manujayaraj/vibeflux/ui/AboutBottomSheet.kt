package com.manujayaraj.vibeflux.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.manujayaraj.vibeflux.R

class AboutBottomSheet : BottomSheetDialogFragment() {

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.applyGlassSheetSizing()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.bottom_sheet_about, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val versionName = try {
            requireContext().packageManager
                .getPackageInfo(requireContext().packageName, 0)
                .versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
        view.findViewById<TextView>(R.id.tvAboutVersion)?.text = "v$versionName"

        view.findViewById<View>(R.id.rowViewOnGitHub)?.setOnClickListener {
            openExternalUrl("https://github.com/manujayarajkm/vibeflux_audio")
        }

        val cardLicenses = view.findViewById<View>(R.id.cardOpenSourceLicenses)
        val layoutApache = view.findViewById<View>(R.id.layoutApacheSummary)
        val tvToggleHint = view.findViewById<TextView>(R.id.tvLicenseToggleHint)

        cardLicenses?.setOnClickListener {
            val expand = !(layoutApache?.isVisible ?: false)
            layoutApache?.visibility = if (expand) View.VISIBLE else View.GONE
            tvToggleHint?.text = if (expand) "Apache 2.0 ▴" else "Apache 2.0 ▾"
        }

        view.findViewById<View>(R.id.tvApacheLicenseLink)?.setOnClickListener {
            openExternalUrl("https://www.apache.org/licenses/LICENSE-2.0")
        }

        view.findViewById<Button>(R.id.btnCloseAboutSheet)?.setOnClickListener {
            dismiss()
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "No browser app found to open link", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val TAG = "AboutBottomSheet"
    }
}
