package com.manujayaraj.vibeflux.ui

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.manujayaraj.vibeflux.R
import com.manujayaraj.vibeflux.media.Media3Controller

class FolderExplorerFragment : Fragment(R.layout.fragment_folder_explorer) {

    private lateinit var media3Controller: Media3Controller
    private lateinit var folderAdapter: FolderTreeAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 1. Initialize and connect Media3 Controller
        media3Controller = Media3Controller(requireContext())
        media3Controller.connect()

        // 2. Pass click callbacks directly into the Adapter
        folderAdapter = FolderTreeAdapter(
            onTrackClicked = { selectedTrack ->
                media3Controller.playTrack(selectedTrack)
            },
            onFolderLongClicked = { folderNode ->
                // Folder long-press context actions
            }
        )

        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerViewFolders)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = folderAdapter
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // Release Media3 connection when fragment is destroyed
        media3Controller.release()
    }
}