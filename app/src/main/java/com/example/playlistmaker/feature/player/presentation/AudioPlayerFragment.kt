package com.example.playlistmaker.feature.player.presentation

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.playlistmaker.R
import com.example.playlistmaker.core.utils.NetworkChangeBroadcastReceiver
import com.example.playlistmaker.databinding.FragmentAudioplayerBinding
import com.example.playlistmaker.feature.player.service.MusicService
import com.example.playlistmaker.feature.search.domain.model.Track
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.gson.Gson
import org.koin.androidx.viewmodel.ext.android.viewModel

class AudioPlayerFragment : Fragment() {

    companion object {
        private const val ARG_TRACK_JSON = "track_json"

        fun createArgs(track: Track): Bundle {
            val json = Gson().toJson(track)
            return bundleOf(ARG_TRACK_JSON to json)
        }
    }

    private var _binding: FragmentAudioplayerBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AudioPlayerViewModel by viewModel()

    private var bottomSheetAdapter: BottomSheetPlaylistAdapter? = null
    private lateinit var bottomSheetBehavior: BottomSheetBehavior<LinearLayout>
    private val networkChangeBroadcastReceiver = NetworkChangeBroadcastReceiver()

    private var isServiceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MusicService.MusicServiceBinder
            viewModel.setAudioPlayerControl(binder.getService())
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            viewModel.removeAudioPlayerControl()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAudioplayerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val track = getTrackFromArgs()
        setupBottomSheet()
        setupBottomSheetAdapter()
        setupListeners()
        observeState()
        observeFavoriteState()
        observePlaylists()
        observeAddToPlaylistResult()

        viewModel.loadTrack(track)
        displayTrackInfo(track)

        bindMusicService(track)
        requestNotificationPermissionIfNeeded()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForegrounded()
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(
            requireContext(),
            networkChangeBroadcastReceiver,
            IntentFilter(NetworkChangeBroadcastReceiver.ACTION_CONNECTIVITY_CHANGE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onPause() {
        super.onPause()
        requireContext().unregisterReceiver(networkChangeBroadcastReceiver)

    }

    override fun onStop() {
        super.onStop()
        val isClosing = isRemoving || requireActivity().isFinishing || requireActivity().isChangingConfigurations
        if (!isClosing) {
            viewModel.onBackgrounded(hasNotificationPermission())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        viewModel.removeAudioPlayerControl()
        unbindMusicService()

        bottomSheetAdapter = null
        binding.bottomSheetPlaylistsRecyclerView.adapter = null
        _binding = null
    }

    private fun bindMusicService(track: Track) {
        val intent = Intent(requireContext(), MusicService::class.java).apply {
            putExtra(MusicService.EXTRA_SONG_URL, track.previewUrl ?: "")
            putExtra(MusicService.EXTRA_ARTIST_NAME, track.artistName)
            putExtra(MusicService.EXTRA_TRACK_NAME, track.trackName)
        }
        isServiceBound = requireContext().bindService(
            intent,
            serviceConnection,
            Context.BIND_AUTO_CREATE
        )
    }

    private fun unbindMusicService() {
        if (isServiceBound) {
            requireContext().unbindService(serviceConnection)
            isServiceBound = false
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun getTrackFromArgs(): Track {
        val json = requireArguments().getString(ARG_TRACK_JSON)
        return if (json != null) {
            try {
                Gson().fromJson(json, Track::class.java) ?: Track.createDefault()
            } catch (e: Exception) {
                Track.createDefault()
            }
        } else {
            Track.createDefault()
        }
    }

    private fun displayTrackInfo(track: Track) {
        binding.trackName.text = track.trackName
        binding.artistName.text = track.artistName

        val imageView = binding.albumCover.getChildAt(0) as AppCompatImageView
        Glide.with(this)
            .load(
                track.artworkUrl100.replace(
                    "100x100",
                    "512x512"
                )
            )
            .placeholder(
                ContextCompat.getDrawable(
                    requireContext(),
                    R.drawable.ic_placeholder_no_download_45x45
                )
            )
            .error(
                ContextCompat.getDrawable(
                    requireContext(),
                    R.drawable.ic_placeholder_no_download_45x45
                )
            )
            .centerCrop()
            .into(imageView)

        binding.apply {
            durationValue.text = track.formattedTime
            albumValue.text = track.collectionName
            yearValue.text = track.displayYear
            genreValue.text = track.primaryGenreName
            countryValue.text = track.country
        }

        binding.trackTime.text = getString(R.string.default_track_time)
    }

    private fun setupBottomSheet() {
        bottomSheetBehavior = BottomSheetBehavior.from(binding.playlistsBottomSheet).apply {
            state = BottomSheetBehavior.STATE_HIDDEN
        }

        bottomSheetBehavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                when (newState) {
                    BottomSheetBehavior.STATE_HIDDEN -> {
                        binding.overlay.visibility = View.GONE
                    }
                    else -> {
                        binding.overlay.visibility = View.VISIBLE
                    }
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) {
                binding.overlay.alpha = (slideOffset + 1f) / 2f
            }
        })
    }

    private fun setupBottomSheetAdapter() {
        bottomSheetAdapter = BottomSheetPlaylistAdapter(emptyList()) { playlist ->
            viewModel.onPlaylistSelected(playlist)
        }

        binding.bottomSheetPlaylistsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = bottomSheetAdapter
        }
    }

    private fun setupListeners() {
        binding.backButton.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.playButton.setOnClickListener {
            viewModel.playbackControl()
        }

        binding.favouriteButton.setOnClickListener {
            viewModel.onFavoriteClicked()
        }

        binding.addPlaylist.setOnClickListener {
            bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
        }

        binding.newPlaylistInBottomSheetButton.setOnClickListener {
            findNavController().navigate(R.id.action_audioPlayerFragment_to_newPlaylistFragment)
        }
    }

    private fun observeState() {
        viewModel.playerState.observe(viewLifecycleOwner) { state ->
            renderPlayerState(state)
        }
    }

    private fun observeFavoriteState() {
        viewModel.isFavorite.observe(viewLifecycleOwner) { isFavorite ->
            renderFavoriteState(isFavorite)
        }
    }

    private fun observePlaylists() {
        viewModel.playlists.observe(viewLifecycleOwner) { playlists ->
            bottomSheetAdapter?.updatePlaylists(playlists)
        }
    }

    private fun observeAddToPlaylistResult() {
        viewModel.addToPlaylistResult.observe(viewLifecycleOwner) { result ->
            if (result != null) {
                handleAddToPlaylistResult(result)
                viewModel.onAddToPlaylistResultHandled()
            }
        }
    }

    private fun handleAddToPlaylistResult(result: AudioPlayerAddToPlaylistResult) {
        when (result) {
            is AudioPlayerAddToPlaylistResult.Added -> {
                bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
                val message = getString(R.string.added_to_playlist_message, result.playlistName)
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
            is AudioPlayerAddToPlaylistResult.AlreadyAdded -> {
                val message = getString(R.string.track_already_in_playlist_message, result.playlistName)
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderFavoriteState(isFavorite: Boolean) {
        val iconRes = if (isFavorite) {
            R.drawable.ic_favourites_button_active
        } else {
            R.drawable.ic_favourites_button
        }
        binding.favouriteButton.setIconResource(iconRes)
    }

    private fun renderPlayerState(state: PlayerState) {
        binding.playButton.setPlaying(state.isPlaying)
        binding.trackTime.text = state.progress
    }
}