package me.enivzoy.anilife.core.model

data class RecapVideo(
    val id: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
)