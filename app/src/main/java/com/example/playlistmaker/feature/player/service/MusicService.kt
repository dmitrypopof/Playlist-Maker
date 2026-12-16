package com.example.playlistmaker.feature.player.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.playlistmaker.R
import com.example.playlistmaker.feature.player.presentation.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class MusicService : Service(), AudioPlayerControl {

    companion object {
        const val EXTRA_SONG_URL = "song_url"
        const val EXTRA_ARTIST_NAME = "artist_name"
        const val EXTRA_TRACK_NAME = "track_name"

        private const val LOG_TAG = "MusicService"
        private const val NOTIFICATION_CHANNEL_ID = "music_service_channel"
        private const val SERVICE_NOTIFICATION_ID = 100
        private const val PROGRESS_UPDATE_DELAY_MS = 300L
        private const val DEFAULT_TIME = "00:00"
    }

    private val binder = MusicServiceBinder()

    private val _playerState = MutableStateFlow<PlayerState>(PlayerState.Default())
    private val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private var songUrl = ""
    private var artistName = ""
    private var trackName = ""

    private var mediaPlayer: MediaPlayer? = null
    private var timerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        mediaPlayer = MediaPlayer()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder {
        songUrl = intent?.getStringExtra(EXTRA_SONG_URL) ?: ""
        artistName = intent?.getStringExtra(EXTRA_ARTIST_NAME) ?: ""
        trackName = intent?.getStringExtra(EXTRA_TRACK_NAME) ?: ""

        initMediaPlayer()
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        releasePlayer()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }


    override fun getPlayerState(): StateFlow<PlayerState> {
        return playerState
    }

    override fun startPlayer() {
        mediaPlayer?.start()
        _playerState.value = PlayerState.Playing(getCurrentPlayerPosition())
        startTimer()
    }

    override fun pausePlayer() {
        mediaPlayer?.pause()
        timerJob?.cancel()
        timerJob = null
        _playerState.value = PlayerState.Paused(getCurrentPlayerPosition())
    }

    override fun showNotification() {
        ServiceCompat.startForeground(
            this,
            SERVICE_NOTIFICATION_ID,
            createServiceNotification(),
            getForegroundServiceTypeConstant()
        )
    }

    override fun hideNotification() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }


    private fun initMediaPlayer() {
        if (songUrl.isEmpty()) return

        mediaPlayer?.apply {
            setDataSource(songUrl)
            prepareAsync()
            setOnPreparedListener {
                _playerState.value = PlayerState.Prepared()
            }
            setOnCompletionListener {
                timerJob?.cancel()
                timerJob = null
                _playerState.value = PlayerState.Prepared()
                // Если трек доиграл до конца (в т.ч. в фоне), убираем уведомление
                hideNotification()
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = CoroutineScope(Dispatchers.Default).launch {
            while (mediaPlayer?.isPlaying == true) {
                delay(PROGRESS_UPDATE_DELAY_MS)
                // Перепроверяем isPlaying после delay, чтобы не перезаписать Pause/Completion
                if (mediaPlayer?.isPlaying == true) {
                    _playerState.value = PlayerState.Playing(getCurrentPlayerPosition())
                }
            }
        }
    }

    private fun releasePlayer() {
        timerJob?.cancel()
        timerJob = null
        hideNotification()
        mediaPlayer?.apply {
            if (isPlaying) {
                stop()
            }
            setOnPreparedListener(null)
            setOnCompletionListener(null)
            release()
        }
        mediaPlayer = null
        _playerState.value = PlayerState.Default()
    }

    private fun getCurrentPlayerPosition(): String {
        val position = mediaPlayer?.currentPosition ?: 0
        return SimpleDateFormat("mm:ss", Locale.getDefault()).format(position) ?: DEFAULT_TIME
    }


    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.music_service_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.music_service_channel_description)
        }

        val notificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }

    private fun createServiceNotification(): Notification {
        val contentText = getString(R.string.music_notification_format, artistName, trackName)
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun getForegroundServiceTypeConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
    }


    inner class MusicServiceBinder : Binder() {
        fun getService(): MusicService = this@MusicService
    }
}