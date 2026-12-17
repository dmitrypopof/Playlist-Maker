package com.example.playlistmaker.feature.player.presentation

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.playlistmaker.feature.favorite.domain.usecase.FavoriteTracksInteractor
import com.example.playlistmaker.feature.media.domain.model.Playlist
import com.example.playlistmaker.feature.media.domain.usecase.PlaylistsInteractor
import com.example.playlistmaker.feature.player.service.AudioPlayerControl
import com.example.playlistmaker.feature.search.domain.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class AudioPlayerViewModel(
    private val favoriteTracksInteractor: FavoriteTracksInteractor,
    private val playlistsInteractor: PlaylistsInteractor
) : ViewModel() {

    private var favoriteJob: Job? = null
    private var playerStateJob: Job? = null

    private var audioPlayerControl: AudioPlayerControl? = null

    private val _playerState = MutableLiveData<PlayerState>(PlayerState.Default())
    val playerState: LiveData<PlayerState> = _playerState

    private val _isFavorite = MutableLiveData<Boolean>()
    val isFavorite: LiveData<Boolean> = _isFavorite

    private val _playlists = MutableLiveData<List<Playlist>>(emptyList())
    val playlists: LiveData<List<Playlist>> = _playlists

    private val _addToPlaylistResult = MutableLiveData<AudioPlayerAddToPlaylistResult?>()
    val addToPlaylistResult: LiveData<AudioPlayerAddToPlaylistResult?> = _addToPlaylistResult

    private var currentTrack: Track? = null

    init {
        observePlaylists()
    }

    private fun observePlaylists() {
        playlistsInteractor.getPlaylists()
            .onEach { playlistsList ->
                _playlists.value = playlistsList
            }
            .launchIn(viewModelScope)
    }

    fun loadTrack(track: Track) {
        currentTrack = track
        observeFavoriteStatus(track.trackId)
    }

    private fun observeFavoriteStatus(trackId: Long) {
        favoriteJob?.cancel()
        favoriteJob = viewModelScope.launch {
            favoriteTracksInteractor.getFavoriteTracks().collect { favorites ->
                _isFavorite.value = favorites.any { it.trackId == trackId }
            }
        }
    }

    fun setAudioPlayerControl(audioPlayerControl: AudioPlayerControl) {
        this.audioPlayerControl = audioPlayerControl

        playerStateJob?.cancel()
        playerStateJob = viewModelScope.launch {
            audioPlayerControl.getPlayerState().collect { state ->
                _playerState.postValue(state)
            }
        }
    }

    fun removeAudioPlayerControl() {
        playerStateJob?.cancel()
        playerStateJob = null
        audioPlayerControl = null
    }

    fun playbackControl() {
        when (_playerState.value) {
            is PlayerState.Playing -> audioPlayerControl?.pausePlayer()
            is PlayerState.Prepared, is PlayerState.Paused -> audioPlayerControl?.startPlayer()
            else -> {
                _playerState.value = PlayerState.Default()
            }
        }
    }

    fun onBackgrounded(hasNotificationPermission: Boolean) {
        if (_playerState.value is PlayerState.Playing && hasNotificationPermission) {
            audioPlayerControl?.showNotification()
        }
    }

    fun onForegrounded() {
        audioPlayerControl?.hideNotification()
    }

    fun onFavoriteClicked() {
        val track = currentTrack ?: return

        viewModelScope.launch {
            val currentlyFavorite = _isFavorite.value ?: false
            if (currentlyFavorite) {
                favoriteTracksInteractor.removeFromFavorites(track)
            } else {
                favoriteTracksInteractor.addToFavorites(track)
            }
        }
    }

    fun onPlaylistSelected(playlist: Playlist) {
        val track = currentTrack ?: return

        val alreadyInPlaylist = playlist.trackIds.contains(track.trackId)
        if (alreadyInPlaylist) {
            _addToPlaylistResult.value = AudioPlayerAddToPlaylistResult.AlreadyAdded(playlist.name)
            return
        }

        viewModelScope.launch {
            playlistsInteractor.addTrackToPlaylist(track, playlist)
            _addToPlaylistResult.value = AudioPlayerAddToPlaylistResult.Added(playlist.name)
        }
    }

    fun onAddToPlaylistResultHandled() {
        _addToPlaylistResult.value = null
    }

    override fun onCleared() {
        super.onCleared()
        favoriteJob?.cancel()
        removeAudioPlayerControl()
    }
}