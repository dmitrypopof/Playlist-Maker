package com.example.playlistmaker.feature.player.presentation

sealed class PlayerState(
    val isPlaying: Boolean,
    val progress: String
) {
    class Default : PlayerState(isPlaying = false, progress = "00:00")
    class Prepared : PlayerState(isPlaying = false, progress = "00:00")
    class Playing(progress: String) : PlayerState(isPlaying = true, progress = progress)
    class Paused(progress: String) : PlayerState(isPlaying = false, progress = progress)
}