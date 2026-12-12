package com.manujayaraj.vibeflux.models

data class FolderNode(
    val name: String,
    val path: String,
    val isFolder: Boolean = true,
    val subFolders: MutableList<FolderNode> = mutableListOf(),
    val tracks: MutableList<AudioTrack> = mutableListOf(),
    val audioTrack: AudioTrack? = null // Non-null if this node represents an individual track leaf
)