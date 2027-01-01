package com.ron.reelaudio.ui.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.data.remote.StationSearchQuery
import com.ron.reelaudio.databinding.ActivitySearchResultsBinding
import com.ron.reelaudio.databinding.DialogCategoryBinding
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.adapter.DiscoveryStationAdapter
import com.ron.reelaudio.ui.common.ChannelExport
import com.ron.reelaudio.ui.common.SimpleViewModelFactory
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchResultsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySearchResultsBinding
    private lateinit var adapter: DiscoveryStationAdapter
    private lateinit var viewModel: SearchResultsViewModel

    private val selected = linkedSetOf<String>()
    private var selectionMode = false
    private var searchQuery: StationSearchQuery? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchResultsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val query = if (intent.hasExtra(EXTRA_NAME)) {
            StationSearchQuery(
                name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
                country = intent.getStringExtra(EXTRA_COUNTRY).orEmpty(),
                language = intent.getStringExtra(EXTRA_LANGUAGE).orEmpty(),
                tag = intent.getStringExtra(EXTRA_TAG).orEmpty()
            )
        } else {
            null
        }
        searchQuery = query

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = if (query == null) {
            getString(R.string.discover_popular)
        } else {
            searchTitle(query)
        }
        binding.toolbar.setNavigationOnClickListener { onBackRequested() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_multi_select -> {
                    enterSelectionMode()
                    true
                }
                R.id.action_select_all -> {
                    toggleSelectAll()
                    true
                }
                R.id.action_favorite -> {
                    favoriteSelected()
                    true
                }
                R.id.action_category -> {
                    showAddToCategoryDialog(selectedStations())
                    true
                }
                R.id.action_share -> {
                    shareSelected()
                    true
                }
                R.id.action_clear_selection -> {
                    exitSelection()
                    true
                }
                else -> false
            }
        }

        viewModel = ViewModelProvider(
            this,
            SimpleViewModelFactory {
                SearchResultsViewModel(
                    AppGraph.radioBrowserApi,
                    AppGraph.stationRepository,
                    query
                )
            }
        )[SearchResultsViewModel::class.java]

        setupList()
        observeViewModel()
        setupBackHandling()
        updateSelectionUi()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_search_results, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        binding.toolbar.overflowIcon?.setTint(getColor(R.color.white))
        updateSelectionUi()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackRequested()
        return true
    }

    private fun setupList() {
        adapter = DiscoveryStationAdapter(
            onPlay = { station -> play(station) },
            onFavorite = { station ->
                LogUtil.i(
                    TAG,
                    "star click uuid=${station.stationuuid} name=${station.name} fav=${station.isFavorite}"
                )
                viewModel.toggleFavorite(station)
            },
            onAddToCategory = { station -> showAddToCategoryDialog(listOf(station)) },
            onLongPress = { station -> enterSelection(station) },
            onClick = { station -> play(station) },
            onSelectToggle = { station -> toggleSelection(station) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter
    }

    private fun observeViewModel() {
        viewModel.stations.observe(this) { stations ->
            PlaybackEngine.getInstance().setBrowseList(stations)
            adapter.setItems(stations)
            val available = stations.map { it.stationuuid }.toSet()
            selected.retainAll(available)
            if (selectionMode && selected.isEmpty()) {
                exitSelection()
            } else {
                updateSelectionUi()
            }
            updateEmptyState()
        }
        viewModel.loading.observe(this) { loading ->
            binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
            if (!loading) updateEmptyState()
        }
        viewModel.error.observe(this) { error ->
            if (error != null) {
                Toast.makeText(this, R.string.network_error, Toast.LENGTH_SHORT).show()
                viewModel.consumeError()
            }
        }
        viewModel.favoriteCount.observe(this) { count ->
            if (count != null) {
                Toast.makeText(
                    this,
                    getString(R.string.discover_favorites_added_fmt, count),
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.consumeFavoriteCount()
                exitSelection()
            }
        }
        viewModel.categoryResult.observe(this) { result ->
            if (result != null) {
                Toast.makeText(
                    this,
                    getString(R.string.discover_category_added_fmt, result.first, result.second),
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.consumeCategoryResult()
                exitSelection()
            }
        }
        PlaybackEngine.getInstance().state.observe(this) { state ->
            adapter.updatePlayback(state)
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectionMode) {
                    exitSelection()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun play(station: RadioStation) {
        PlaybackEngine.getInstance().playFromList(adapter.currentItems(), station)
    }

    private fun enterSelectionMode() {
        if (adapter.currentItems().isEmpty()) return
        selectionMode = true
        updateSelectionUi()
    }

    private fun enterSelection(station: RadioStation) {
        selectionMode = true
        selected.add(station.stationuuid)
        updateSelectionUi()
    }

    private fun toggleSelection(station: RadioStation) {
        if (!selectionMode) {
            enterSelection(station)
            return
        }
        if (!selected.add(station.stationuuid)) {
            selected.remove(station.stationuuid)
        }
        if (selected.isEmpty()) {
            exitSelection()
        } else {
            updateSelectionUi()
        }
    }

    private fun toggleSelectAll() {
        val all = adapter.currentItems()
        if (all.isEmpty()) return
        if (selected.size == all.size) {
            selected.clear()
        } else {
            selected.clear()
            selected.addAll(all.map { it.stationuuid })
        }
        selectionMode = true
        updateSelectionUi()
    }

    private fun exitSelection() {
        selectionMode = false
        selected.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        adapter.setSelectionMode(selectionMode)
        adapter.setSelected(selected)
        val allCount = adapter.currentItems().size
        val hasItems = allCount > 0
        val hasSelection = selectionMode && selected.isNotEmpty()
        val menu = binding.toolbar.menu
        menu.findItem(R.id.action_multi_select)?.apply {
            isVisible = !selectionMode
            isEnabled = hasItems
        }
        menu.findItem(R.id.action_select_all)?.apply {
            isEnabled = hasItems
            title = if (hasItems && selected.size == allCount) {
                getString(R.string.discover_deselect_all)
            } else {
                getString(R.string.discover_select_all)
            }
        }
        menu.findItem(R.id.action_favorite)?.isEnabled = hasSelection
        menu.findItem(R.id.action_category)?.isEnabled = hasSelection
        menu.findItem(R.id.action_share)?.isEnabled = hasSelection
        menu.findItem(R.id.action_clear_selection)?.apply {
            isVisible = selectionMode
            isEnabled = true
        }
        supportActionBar?.subtitle = if (selectionMode) {
            if (selected.isEmpty()) {
                getString(R.string.channel_select_hint)
            } else {
                getString(R.string.discover_selected_fmt, selected.size)
            }
        } else {
            null
        }
    }

    private fun updateEmptyState() {
        val empty = adapter.currentItems().isEmpty() && viewModel.loading.value != true
        binding.emptyText.visibility = if (empty) View.VISIBLE else View.GONE
    }

    private fun selectedStations(): List<RadioStation> =
        adapter.currentItems().filter { it.stationuuid in selected }

    private fun favoriteSelected() {
        val targets = selectedStations()
        if (targets.isEmpty()) return
        viewModel.favoriteStations(targets)
    }

    private fun shareSelected() {
        val targets = selectedStations()
        if (targets.isEmpty()) return
        ChannelExport.copyToClipboard(this, targets, exportGroupTitle())
    }

    private fun exportGroupTitle(): String =
        if (searchQuery == null) {
            getString(R.string.discover_popular)
        } else {
            getString(R.string.channel_export_group_search)
        }

    private fun searchTitle(query: StationSearchQuery): String {
        val parts = query.nonEmptyValues()
        return when {
            parts.isEmpty() -> getString(R.string.channel_export_group_search)
            parts.size == 1 -> getString(R.string.discover_results_title_fmt, parts.first())
            else -> getString(R.string.discover_combined_results_title_fmt, parts.size)
        }
    }

    private fun showAddToCategoryDialog(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        lifecycleScope.launch {
            val tags = withContext(Dispatchers.IO) {
                AppGraph.stationRepository.getMytags()
                    .filter { it.isNotBlank() && it != StationDao.DEFAULT_TAG }
            }
            val options = (tags + getString(R.string.discover_new_category)).toTypedArray()
            MaterialAlertDialogBuilder(this@SearchResultsActivity)
                .setTitle(R.string.discover_add_category)
                .setItems(options) { _, which ->
                    if (which < tags.size) {
                        viewModel.addToCategory(targets, tags[which])
                    } else {
                        promptNewCategory(targets)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun promptNewCategory(targets: List<RadioStation>) {
        val dialogBinding = DialogCategoryBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.discover_add_category)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = dialogBinding.categoryInput.text?.toString()?.trim().orEmpty()
                if (name.isNotEmpty()) viewModel.addToCategory(targets, name)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onBackRequested() {
        if (selectionMode) {
            exitSelection()
        } else {
            finish()
        }
    }

    companion object {
        private const val TAG = "SearchResultsActivity"
        private const val EXTRA_NAME = "extra_name"
        private const val EXTRA_COUNTRY = "extra_country"
        private const val EXTRA_LANGUAGE = "extra_language"
        private const val EXTRA_TAG = "extra_tag"

        fun launch(context: Context, query: StationSearchQuery) {
            context.startActivity(
                Intent(context, SearchResultsActivity::class.java)
                    .putExtra(EXTRA_NAME, query.name)
                    .putExtra(EXTRA_COUNTRY, query.country)
                    .putExtra(EXTRA_LANGUAGE, query.language)
                    .putExtra(EXTRA_TAG, query.tag)
            )
        }

        fun launchPopular(context: Context) {
            context.startActivity(Intent(context, SearchResultsActivity::class.java))
        }
    }
}
