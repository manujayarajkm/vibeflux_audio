package com.manujayaraj.vibeflux.utils

import com.manujayaraj.vibeflux.models.AudioTrack
import com.manujayaraj.vibeflux.models.FolderNode
import java.io.File

object FolderTreeBuilder {

    /**
     * Converts a flat list of AudioTracks into a nested FolderNode tree hierarchy.
     */
    fun buildFolderTree(tracks: List<AudioTrack>): List<FolderNode> {
        val rootFolders = mutableMapOf<String, FolderNode>()

        for (track in tracks) {
            val file = File(track.path)
            val parentFile = file.parentFile ?: continue

            val parentPath = parentFile.absolutePath
            val parentName = parentFile.name

            val folderNode = rootFolders.getOrPut(parentPath) {
                FolderNode(
                    name = parentName,
                    path = parentPath,
                    isFolder = true
                )
            }

            folderNode.tracks.add(track)
        }

        return rootFolders.values.toList()
    }
}