package com.ron.reelaudio.ui.favorites

import com.ron.reelaudio.util.observe

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.FragmentFavoritesBinding
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.adapter.StationAdapter
import com.ron.reelaudio.ui.common.SimpleViewModelFactory
import com.ron.reelaudio.ui.detail.DetailActivity
import com.ron.reelaudio.util.LogUtil

class FavoritesFragment : Fragment() {
    private var _binding: FragmentFavoritesBinding? = null
    private val binding get() = _binding!!

    private val viewModel: FavoritesViewModel by viewModels {
        SimpleViewModelFactory { FavoritesViewModel(AppGraph.stationRepository) }
    }

    private lateinit var adapter: StationAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFavoritesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = StationAdapter(
            onPlay = { station -> play(station) },
            onFavorite = { station -> toggleFavorite(station) },
            onOpen = { station ->
                DetailActivity.launch(
                    requireContext(),
                    station.stationuuid,
                    adapter.currentList.map { it.stationuuid }
                )
            },
            onLongPress = { station -> confirmRemove(station) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter

        viewModel.stations.observe(viewLifecycleOwner) { stations ->
            PlaybackEngine.getInstance().setBrowseList(stations)
            adapter.submitList(stations)
            val empty = stations.isEmpty()
            binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
            binding.recycler.visibility = if (empty) View.GONE else View.VISIBLE
        }
        viewModel.loading.observe(viewLifecycleOwner) { loading ->
            binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        }
        PlaybackEngine.getInstance().state.observe(viewLifecycleOwner) { state ->
            adapter.updatePlayback(state)
        }
    }

    override fun onResume() {
        super.onResume()
        LogUtil.i(TAG, "onResume load favorites")
        viewModel.load()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        LogUtil.i(TAG, "onHiddenChanged hidden=$hidden")
        if (!hidden) viewModel.load()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun play(station: RadioStation) {
        PlaybackEngine.getInstance().playFromList(adapter.currentList, station)
    }

    private fun toggleFavorite(station: RadioStation) {
        LogUtil.i(
            TAG,
            "star click uuid=${station.stationuuid} name=${station.name} fav=${station.isFavorite}"
        )
        viewModel.toggleFavorite(station)
    }

    private fun confirmRemove(station: RadioStation) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_confirm_title)
            .setMessage(getString(R.string.delete_confirm_msg, station.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                if (station.isRadio) {
                    viewModel.setFavorite(station, false)
                } else {
                    viewModel.remove(station)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        private const val TAG = "FavoritesFragment"
    }
}

