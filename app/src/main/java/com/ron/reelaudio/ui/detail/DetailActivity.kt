package com.ron.reelaudio.ui.detail

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.ActivityDetailBinding
import com.ron.reelaudio.domain.model.PlaybackState
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.common.ImageLoader
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.TimeUtil
import com.ron.reelaudio.util.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DetailActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDetailBinding
    private val engine = PlaybackEngine.getInstance()
    private var station: RadioStation? = null
    private var contextUuids: List<String> = emptyList()
    private var userSeeking = false
    private var followPlayback = false
    private var loadGeneration = 0
    private var loadingUuid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.app_name)

        binding.playButton.setOnClickListener { togglePlayback() }
        binding.prevButton.setOnClickListener { navigate(-1) }
        binding.nextButton.setOnClickListener { navigate(1) }
        binding.favoriteButton.setOnClickListener { toggleFavorite() }
        binding.seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val duration = engine.state.value?.durationMs ?: 0L
                    if (duration > 0) {
                        binding.positionText.text = TimeUtil.formatDuration(duration * progress / 1000)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar) {
                userSeeking = false
                val value = station ?: return
                val state = engine.state.value ?: return
                if (state.currentUuid != value.stationuuid || state.durationMs <= 0) return
                engine.seekTo(state.durationMs * seekBar.progress / 1000)
            }
        })

        engine.state.observe(this) { state ->
            val value = station
            if (value != null) {
                if (followPlayback && state.currentUuid.isNotBlank() &&
                    state.currentUuid != value.stationuuid
                ) {
                    loadStation(state.currentUuid)
                } else if (state.currentUuid == value.stationuuid) {
                    followPlayback = true
                }
            }
            refreshPlayback(state)
        }

        val uuid = intent.getStringExtra(EXTRA_UUID).orEmpty()
        if (uuid.isBlank()) {
            finish()
            return
        }
        contextUuids = intent.getStringArrayListExtra(EXTRA_UUIDS)
            .orEmpty()
            .filter { it.isNotBlank() }
            .distinct()
        loadStation(uuid)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadStation(uuid: String, playWhenLoaded: Boolean = false) {
        if (!playWhenLoaded && station?.stationuuid == uuid) return
        if (!playWhenLoaded && loadingUuid == uuid) return
        loadingUuid = uuid
        val generation = ++loadGeneration
        lifecycleScope.launch(Dispatchers.IO) {
            val loaded = AppGraph.stationRepository.getStation(uuid)
                ?: withContext(Dispatchers.Main) { engine.getStation(uuid) }
            withContext(Dispatchers.Main) {
                if (generation != loadGeneration) return@withContext
                loadingUuid = null
                if (loaded == null) {
                    if (station == null) finish()
                } else {
                    bindStation(loaded)
                    if (playWhenLoaded) playStationInContext(loaded)
                    refreshPlayback(engine.state.value ?: PlaybackState())
                }
            }
        }
    }

    private fun bindStation(value: RadioStation) {
        station = value
        followPlayback = engine.state.value?.currentUuid == value.stationuuid
        binding.title.text = value.name
        binding.subtitle.text = when {
            value.artist.isNotBlank() -> value.artist
            value.isRadio -> listOf(value.country, value.state).filter { it.isNotBlank() }.joinToString(" · ")
            value.isNas -> getString(R.string.local_audio_nas)
            value.isHttp -> getString(R.string.local_audio_network)
            else -> getString(R.string.local_audio_local)
        }
        val details = mutableListOf<String>()
        if (value.album.isNotBlank()) details.add("${getString(R.string.detail_album)}: ${value.album}")
        if (value.country.isNotBlank() && !value.isLocalSource) {
            details.add("${getString(R.string.detail_country)}: ${value.country}")
        }
        if (value.codec.isNotBlank()) details.add("${getString(R.string.detail_format)}: ${value.codec}")
        if (value.bitrate > 0) details.add("${getString(R.string.detail_bitrate)}: ${value.bitrate} kbps")
        binding.details.text = details.joinToString("\n")
        binding.details.visibility = if (details.isEmpty()) View.GONE else View.VISIBLE
        ImageLoader.load(value.favicon, binding.cover, R.drawable.ic_music)
        updateFavorite(value)
        binding.waveform.visibility = if (value.seekable) View.VISIBLE else View.GONE
        binding.seekBar.visibility = if (value.seekable) View.VISIBLE else View.GONE
        binding.positionText.visibility = if (value.seekable) View.VISIBLE else View.GONE
        binding.durationText.visibility = if (value.seekable) View.VISIBLE else View.GONE
    }

    private fun updateFavorite(value: RadioStation) {
        binding.favoriteButton.text = if (value.isFavorite == 1) "★" else "☆"
        binding.favoriteButton.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                this,
                if (value.isFavorite == 1) R.color.star_favorited else R.color.star_empty
            )
        )
    }

    private fun refreshPlayback(state: PlaybackState) {
        val value = station ?: return
        val isCurrent = state.currentUuid == value.stationuuid
        val playing = isCurrent && state.isPlaying
        val preparing = isCurrent && state.isPreparing
        val canPrevious = engine.canGoPrevious(value.stationuuid)
        val canNext = engine.canGoNext(value.stationuuid)

        // While connecting/buffering show a spinning circle instead of a play triangle.
        binding.playProgress.visibility = if (preparing) View.VISIBLE else View.GONE
        binding.playButton.visibility = if (preparing) View.INVISIBLE else View.VISIBLE
        binding.playButton.text = if (playing) "⏸" else "▶"
        binding.playButton.isEnabled = !preparing
        binding.playButton.alpha = 1f
        binding.playButton.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                this,
                R.color.blue
            )
        )
        binding.prevButton.alpha = if (canPrevious) 1f else 0.3f
        binding.nextButton.alpha = if (canNext) 1f else 0.3f
        binding.prevButton.isEnabled = canPrevious
        binding.nextButton.isEnabled = canNext

        when {
            isCurrent && state.isPreparing -> {
                binding.statusText.text = getString(R.string.preparing)
                binding.statusText.visibility = View.VISIBLE
            }
            isCurrent && value.isRadio && playing -> {
                binding.statusText.text = getString(R.string.detail_live)
                binding.statusText.visibility = View.VISIBLE
            }
            !playing -> {
                binding.statusText.text = getString(R.string.detail_not_playing)
                binding.statusText.visibility = View.VISIBLE
            }
            else -> binding.statusText.visibility = View.GONE
        }

        binding.seekBar.isEnabled = isCurrent && state.durationMs > 0
        if (isCurrent) {
            if (!userSeeking) {
                if (state.durationMs > 0) {
                    val fraction = state.positionMs.toFloat() / state.durationMs
                    binding.seekBar.progress = (fraction * 1000).toInt().coerceIn(0, 1000)
                    binding.waveform.progress = fraction
                } else {
                    binding.seekBar.progress = 0
                    binding.waveform.progress = 0f
                }
                binding.positionText.text = TimeUtil.formatDuration(state.positionMs)
                binding.durationText.text = TimeUtil.formatDuration(state.durationMs)
            }
        } else {
            binding.seekBar.progress = 0
            binding.waveform.progress = 0f
            binding.positionText.text = TimeUtil.formatDuration(0)
            binding.durationText.text = TimeUtil.formatDuration(0)
        }
    }

    private fun togglePlayback() {
        val value = station ?: return
        if (engine.state.value?.currentUuid == value.stationuuid) {
            engine.toggle(value)
        } else {
            playStationInContext(value)
        }
    }

    private fun navigate(direction: Int) {
        val value = station ?: return
        engine.syncPlaylistIndex(value.stationuuid)
        followPlayback = true
        if (direction > 0) {
            engine.next()
        } else {
            engine.previous()
        }
    }

    private fun playStationInContext(value: RadioStation) {
        val uuids = contextUuids
        if (uuids.isEmpty()) {
            engine.setQueue(listOf(value))
            engine.toggle(value)
            return
        }

        engine.setQueue(listOf(value))
        engine.toggle(value)
        lifecycleScope.launch(Dispatchers.IO) {
            val stations = AppGraph.stationRepository.getStationsByUuids(uuids)
            val queue = if (stations.any { it.stationuuid == value.stationuuid }) {
                stations
            } else {
                stations + value
            }
            withContext(Dispatchers.Main) {
                if (engine.state.value?.currentUuid == value.stationuuid) {
                    engine.setQueue(queue)
                }
            }
        }
    }

    private fun toggleFavorite() {
        val value = station ?: return
        val expected = value.isFavorite != 1
        LogUtil.i(
            TAG,
            "star click uuid=${value.stationuuid} name=${value.name} " +
                "memoryFav=${value.isFavorite} expected=$expected"
        )
        value.isFavorite = if (expected) 1 else 0
        updateFavorite(value)
        lifecycleScope.launch(Dispatchers.IO) {
            AppGraph.stationRepository.setFavorite(value, expected)
            LogUtil.i(TAG, "star done uuid=${value.stationuuid} expected=$expected")
        }
    }

    companion object {
        private const val TAG = "DetailActivity"
        private const val EXTRA_UUID = "extra_uuid"
        private const val EXTRA_UUIDS = "extra_uuids"

        fun launch(context: Context, uuid: String, stationUuids: List<String> = emptyList()) {
            val intent = Intent(context, DetailActivity::class.java)
                .putExtra(EXTRA_UUID, uuid)
                .putStringArrayListExtra(EXTRA_UUIDS, ArrayList(stationUuids))
            context.startActivity(intent)
        }
    }
}

