package com.manujayaraj.vibeflux.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.manujayaraj.vibeflux.data.MediaFile
import com.manujayaraj.vibeflux.databinding.BottomSheetMediaContextBinding
import java.util.Locale
import java.util.concurrent.TimeUnit

class MediaContextMenuBottomSheet(
    private val mediaFile: MediaFile,
    private val listener: MediaContextMenuListener
) : BottomSheetDialogFragment() {

    interface MediaContextMenuListener {
        fun onPlayNext(mediaFile: MediaFile)
        fun onAddToQueue(mediaFile: MediaFile)
        fun onDelete(mediaFile: MediaFile)
    }

    private var _binding: BottomSheetMediaContextBinding? = null
    private val binding get() = _binding!!

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.applyGlassSheetSizing()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetMediaContextBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvTitle.text = mediaFile.title
        binding.tvArtist.text = mediaFile.artist ?: "Unknown Artist"

        setupActions()
        setupMetadata()
    }

    private fun setupActions() {
        binding.btnPlayNext.setOnClickListener {
            listener.onPlayNext(mediaFile)
            dismiss()
        }

        binding.btnAddToQueue.setOnClickListener {
            listener.onAddToQueue(mediaFile)
            dismiss()
        }

        binding.btnFileDetails.setOnClickListener {
            val isVisible = binding.layoutMetadata.visibility == View.VISIBLE
            binding.layoutMetadata.visibility = if (isVisible) View.GONE else View.VISIBLE
        }

        binding.btnDelete.setOnClickListener {
            listener.onDelete(mediaFile)
            dismiss()
        }
    }

    private fun setupMetadata() {
        binding.tvDuration.text = "Duration: ${formatDuration(mediaFile.duration)}"
        binding.tvSize.text = "Size: ${formatSize(mediaFile.size)}"

        if (mediaFile.width != null && mediaFile.height != null) {
            binding.tvResolution.visibility = View.VISIBLE
            binding.tvResolution.text = "Resolution: ${mediaFile.width} x ${mediaFile.height}"
        } else {
            binding.tvResolution.visibility = View.GONE
        }
    }

    private fun formatDuration(durationMs: Long): String {
        val hours = TimeUnit.MILLISECONDS.toHours(durationMs)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(durationMs) % 60
        val seconds = TimeUnit.MILLISECONDS.toSeconds(durationMs) % 60

        return if (hours > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
        }
    }

    private fun formatSize(sizeBytes: Long): String {
        val sizeMb = sizeBytes.toDouble() / (1024 * 1024)
        return String.format(Locale.getDefault(), "%.2f MB", sizeMb)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "MediaContextMenuBottomSheet"
    }
}