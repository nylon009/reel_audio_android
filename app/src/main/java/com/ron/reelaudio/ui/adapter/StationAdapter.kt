package com.ron.reelaudio.ui.adapter

import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.ItemStationBinding
import com.ron.reelaudio.domain.model.PlaybackState
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.ui.common.ImageLoader
import com.ron.reelaudio.ui.common.dp
import com.ron.reelaudio.util.LogUtil

class StationAdapter(
    private val onPlay: (RadioStation) -> Unit,
    private val onFavorite: (RadioStation) -> Unit,
    private val onOpen: (RadioStation) -> Unit,
    private val onLongPress: (RadioStation) -> Unit,
    private val onSelectToggle: ((RadioStation) -> Unit)? = null
) : ListAdapter<RadioStation, StationAdapter.StationViewHolder>(DIFF) {

    private var playback: PlaybackState = PlaybackState()
    private var selectionMode = false
    private var selected: Set<String> = emptySet()

    fun setSelectionMode(mode: Boolean) {
        if (selectionMode == mode) return
        selectionMode = mode
        notifyDataSetChanged()
    }

    fun setSelected(uuids: Set<String>) {
        selected = uuids.toSet()
        notifyDataSetChanged()
    }

    fun updatePlayback(state: PlaybackState) {
        val previous = playback
        playback = state
        if (previous.currentUuid != state.currentUuid || previous.isPlaying != state.isPlaying ||
            previous.isPreparing != state.isPreparing
        ) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StationViewHolder {
        val binding = ItemStationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return StationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class StationViewHolder(private val binding: ItemStationBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(station: RadioStation) {
            val bindStart = SystemClock.elapsedRealtime()
            val context = binding.root.context
            binding.name.text = station.name
            binding.sourceSymbol.visibility = if (station.sourceSymbol().isBlank()) {
                android.view.View.GONE
            } else {
                android.view.View.VISIBLE
            }
            binding.sourceSymbol.text = station.sourceSymbol()

            val subtitle = when {
                station.isRadio -> listOf(station.country, station.state)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { station.tags }
                station.isNas -> context.getString(R.string.local_audio_nas)
                station.isHttp -> context.getString(R.string.local_audio_network)
                else -> context.getString(R.string.local_audio_local)
            }
            binding.subtitle.text = subtitle

            val meta = mutableListOf<String>()
            if (station.isRadio) {
                if (station.codec.isNotBlank()) meta.add(station.codec)
                if (station.bitrate > 0) meta.add("${station.bitrate}kbps")
                if (station.playable == 0) meta.add(context.getString(R.string.offline))
            } else {
                if (station.tags.isNotBlank()) meta.add(station.tags)
                if (station.country.isNotBlank()) meta.add(station.country)
            }
            if (station.failCount > 0) {
                val prefix = meta.joinToString(" · ").let { if (it.isEmpty()) "" else "$it · " }
                val failText = context.getString(R.string.fail_count_fmt, station.failCount)
                val text = SpannableString(prefix + failText)
                text.setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(context, R.color.text_offline)),
                    prefix.length,
                    text.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                binding.meta.text = text
            } else {
                binding.meta.text = meta.joinToString(" · ")
            }
            binding.meta.visibility =
                if (meta.isEmpty() && station.failCount == 0) View.GONE else View.VISIBLE

            val offline = station.isRadio && station.playable == 0
            val failed = station.isUnplayable
            val isCurrent = playback.currentUuid == station.stationuuid
            val preparing = isCurrent && playback.isPreparing
            val playing = isCurrent && playback.isPlaying
            val isSelected = station.stationuuid in selected
            binding.name.alpha = if (offline) 0.45f else 1f
            binding.checkbox.visibility = if (selectionMode) View.VISIBLE else View.GONE
            binding.checkbox.isChecked = isSelected
            binding.favoriteButton.visibility = if (selectionMode) View.GONE else View.VISIBLE
            binding.root.strokeWidth = if (selectionMode && isSelected) context.dp(2) else 0
            binding.root.strokeColor = ContextCompat.getColor(context, R.color.blue)
            // While connecting/buffering, replace the button with a spinning circle so the
            // current station never looks like a playable blue triangle.
            binding.playProgress.visibility =
                if (!selectionMode && preparing) View.VISIBLE else View.GONE
            binding.playButton.visibility = when {
                selectionMode -> View.GONE
                preparing -> View.INVISIBLE
                else -> View.VISIBLE
            }
            binding.playButton.alpha = 1f
            binding.playButton.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (failed) R.color.text_offline else R.color.blue
                )
            )
            binding.playButton.isEnabled = !preparing
            binding.playButton.text = when {
                playing -> "⏸"
                failed -> "⛔"
                else -> "▶"
            }

            binding.favoriteButton.text = if (station.isFavorite == 1) "★" else "☆"
            binding.favoriteButton.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (station.isFavorite == 1) R.color.star_favorited else R.color.star_empty
                )
            )

            ImageLoader.load(station.favicon, binding.cover, R.drawable.ic_music)

            binding.playButton.setOnClickListener { onPlay(station) }
            binding.favoriteButton.setOnClickListener {
                LogUtil.i(
                    TAG,
                    "favoriteButton click uuid=${station.stationuuid} fav=${station.isFavorite}"
                )
                onFavorite(station)
            }
            binding.checkbox.setOnClickListener { onSelectToggle?.invoke(station) }
            binding.root.setOnClickListener {
                if (selectionMode) onSelectToggle?.invoke(station) else onOpen(station)
            }
            binding.root.setOnLongClickListener {
                if (selectionMode) {
                    onSelectToggle?.invoke(station)
                } else {
                    onLongPress(station)
                }
                true
            }
            val elapsed = SystemClock.elapsedRealtime() - bindStart
            if (elapsed > 8) {
                LogUtil.w(TAG, "bind slow uuid=${station.stationuuid} elapsed=${elapsed}ms")
            }
        }
    }

    companion object {
        private const val TAG = "StationAdapter"
        private val DIFF = object : DiffUtil.ItemCallback<RadioStation>() {
            override fun areItemsTheSame(oldItem: RadioStation, newItem: RadioStation): Boolean =
                oldItem.stationuuid == newItem.stationuuid

            override fun areContentsTheSame(oldItem: RadioStation, newItem: RadioStation): Boolean =
                oldItem == newItem
        }
    }
}
