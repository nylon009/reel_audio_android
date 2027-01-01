package com.ron.reelaudio.ui.channels

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.databinding.DialogCategoryBinding
import com.ron.reelaudio.databinding.FragmentChannelsBinding
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.adapter.StationAdapter
import com.ron.reelaudio.ui.common.ChannelExport
import com.ron.reelaudio.ui.common.ChipOption
import com.ron.reelaudio.ui.common.SimpleViewModelFactory
import com.ron.reelaudio.ui.common.renderChips
import com.ron.reelaudio.ui.detail.DetailActivity
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.ProvinceUtil
import com.ron.reelaudio.util.observe

class ChannelsFragment : Fragment() {
    private var _binding: FragmentChannelsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ChannelsViewModel by viewModels {
        SimpleViewModelFactory {
            ChannelsViewModel(AppGraph.stationRepository, AppGraph.validityCheckManager)
        }
    }

    private lateinit var adapter: StationAdapter

    private val selected = linkedSetOf<String>()
    private var selectionMode = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChannelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = StationAdapter(
            onPlay = { station -> play(station) },
            onFavorite = { station ->
                LogUtil.i(
                    TAG,
                    "star click uuid=${station.stationuuid} name=${station.name} fav=${station.isFavorite}"
                )
                viewModel.toggleFavorite(station)
            },
            onOpen = { station ->
                DetailActivity.launch(
                    requireContext(),
                    station.stationuuid,
                    adapter.currentList.map { it.stationuuid }
                )
            },
            onLongPress = { station -> confirmRemove(station) },
            onSelectToggle = { station -> toggleSelection(station) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter

        binding.overflowButton.setOnClickListener { showOverflowMenu() }
        binding.selectAllButton.setOnClickListener { toggleSelectAll() }
        binding.clearSelectionButton.setOnClickListener { exitSelection() }
        binding.shareButton.setOnClickListener { shareSelected() }

        viewModel.tags.observe(viewLifecycleOwner) { renderTags() }
        viewModel.selectedTag.observe(viewLifecycleOwner) { renderTags() }
        viewModel.stations.observe(viewLifecycleOwner) { stations ->
            PlaybackEngine.getInstance().setBrowseList(stations)
            adapter.submitList(stations)
            if (selectionMode) {
                selected.retainAll(stations.map { it.stationuuid }.toSet())
                if (selected.isEmpty()) exitSelection() else updateSelectionUi()
            }
            val empty = stations.isEmpty()
            binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
            binding.recycler.visibility = if (empty) View.GONE else View.VISIBLE
        }
        viewModel.loading.observe(viewLifecycleOwner) { loading ->
            binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        }
        viewModel.categoryError.observe(viewLifecycleOwner) { message ->
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                viewModel.consumeCategoryError()
            }
        }
        viewModel.checkResult.observe(viewLifecycleOwner) { result ->
            if (result != null) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.local_check_result, result.first, result.second),
                    Toast.LENGTH_LONG
                ).show()
                viewModel.consumeCheckResult()
            }
        }
        PlaybackEngine.getInstance().state.observe(viewLifecycleOwner) { state ->
            adapter.updatePlayback(state)
        }
    }

    override fun onResume() {
        super.onResume()
        LogUtil.i(TAG, "onResume load channels")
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

    private fun renderTags() {
        if (_binding == null) return
        val options = viewModel.tags.value.orEmpty().map {
            ChipOption(it, ProvinceUtil.displayName(it))
        }
        renderChips(
            binding.tagChips,
            options,
            viewModel.selectedTag.value.orEmpty(),
            onLongClick = { tag -> showCategoryActions(tag) }
        ) { tag ->
            if (selectionMode) exitSelection()
            viewModel.selectTag(tag)
        }
    }

    private fun showCategoryActions(tag: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(ProvinceUtil.displayName(tag))
            .setItems(
                arrayOf(
                    getString(R.string.category_rename),
                    getString(R.string.delete_category_title)
                )
            ) { _, which ->
                when (which) {
                    0 -> showRenameCategoryDialog(tag)
                    1 -> confirmDeleteCategory(tag)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddCategoryDialog() {
        val dialogBinding = DialogCategoryBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.category_add)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = dialogBinding.categoryInput.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    Toast.makeText(
                        requireContext(),
                        R.string.category_name_empty,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    viewModel.addCategory(name)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showRenameCategoryDialog(tag: String) {
        val dialogBinding = DialogCategoryBinding.inflate(layoutInflater)
        dialogBinding.categoryInput.setText(
            if (tag == StationDao.DEFAULT_TAG) "" else ProvinceUtil.displayName(tag)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.category_rename)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = dialogBinding.categoryInput.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    Toast.makeText(
                        requireContext(),
                        R.string.category_name_empty,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    viewModel.renameCategory(tag, name)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun play(station: RadioStation) {
        PlaybackEngine.getInstance().playFromList(adapter.currentList, station)
    }

    private fun showOverflowMenu() {
        val popup = PopupMenu(requireContext(), binding.overflowButton)
        val menu = popup.menu
        (menu as? MenuBuilder)?.setGroupDividerEnabled(true)
        menu.add(GROUP_CATEGORY, MENU_ADD_CATEGORY, 0, R.string.category_add)
        menu.add(GROUP_CONTENT, MENU_SELECT, 1, R.string.channel_menu_multi_select)
        menu.add(GROUP_CONTENT, MENU_CHECK, 2, R.string.local_check_validity)
        menu.add(GROUP_CONTENT, MENU_DELETE_INVALID, 3, R.string.local_delete_invalid)
        menu.add(GROUP_CONTENT, MENU_EXPORT, 4, R.string.channel_menu_export)
        val hasStations = adapter.currentList.isNotEmpty()
        val hasSelection = selectionMode && selected.isNotEmpty()
        menu.findItem(MENU_ADD_CATEGORY)?.isEnabled = true
        menu.findItem(MENU_SELECT)?.isEnabled = hasStations && !selectionMode
        menu.findItem(MENU_CHECK)?.isEnabled = hasSelection
        menu.findItem(MENU_DELETE_INVALID)?.isEnabled = hasSelection
        menu.findItem(MENU_EXPORT)?.isEnabled = hasStations
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_ADD_CATEGORY -> {
                    showAddCategoryDialog()
                    true
                }
                MENU_SELECT -> {
                    enterSelectionMode()
                    true
                }
                MENU_CHECK -> {
                    checkSelected()
                    true
                }
                MENU_DELETE_INVALID -> {
                    confirmDeleteInvalidSelected()
                    true
                }
                MENU_EXPORT -> {
                    exportStations(adapter.currentList)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun enterSelectionMode() {
        if (adapter.currentList.isEmpty()) return
        selectionMode = true
        updateSelectionUi()
    }

    private fun toggleSelection(station: RadioStation) {
        if (!selectionMode) return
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
        val all = adapter.currentList
        if (all.isEmpty()) return
        if (selected.size == all.size) {
            selected.clear()
        } else {
            selected.clear()
            selected.addAll(all.map { it.stationuuid })
        }
        if (selected.isEmpty()) {
            exitSelection()
        } else {
            updateSelectionUi()
        }
    }

    private fun exitSelection() {
        selectionMode = false
        selected.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        adapter.setSelectionMode(selectionMode)
        adapter.setSelected(selected)
        binding.selectionBar.visibility = if (selectionMode) View.VISIBLE else View.GONE
        binding.actionBar.visibility =
            if (selectionMode && selected.isNotEmpty()) View.VISIBLE else View.GONE
        binding.selectionText.text = if (selected.isEmpty()) {
            getString(R.string.channel_select_hint)
        } else {
            getString(R.string.channel_selected_fmt, selected.size)
        }
        binding.shareButton.text = if (selected.size == 1) {
            getString(R.string.channel_share_single)
        } else {
            getString(R.string.channel_share_selected_fmt, selected.size)
        }
    }

    private fun selectedStations(): List<RadioStation> =
        adapter.currentList.filter { it.stationuuid in selected }

    private fun shareSelected() {
        val targets = selectedStations()
        if (targets.isEmpty()) return
        exportStations(targets)
    }

    private fun checkSelected() {
        val targets = selectedStations()
        if (targets.isEmpty()) return
        Toast.makeText(requireContext(), R.string.local_checking_validity, Toast.LENGTH_SHORT).show()
        viewModel.checkStations(targets)
    }

    private fun confirmDeleteInvalidSelected() {
        val invalid = selectedStations().filter { it.failCount > 0 }
        if (invalid.isEmpty()) {
            Toast.makeText(requireContext(), R.string.local_delete_invalid_none, Toast.LENGTH_LONG).show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.local_delete_invalid)
            .setMessage(getString(R.string.local_delete_invalid_confirm, invalid.size))
            .setPositiveButton(R.string.delete) { _, _ ->
                val uuids = invalid.map { it.stationuuid }.toSet()
                selected.removeAll(uuids)
                viewModel.deleteStations(invalid)
                Toast.makeText(
                    requireContext(),
                    getString(R.string.local_delete_invalid_done, invalid.size),
                    Toast.LENGTH_SHORT
                ).show()
                if (selected.isEmpty()) exitSelection() else updateSelectionUi()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exportStations(stations: List<RadioStation>) {
        ChannelExport.copyToClipboard(requireContext(), stations, currentGroupTitle())
    }

    private fun currentGroupTitle(): String {
        val tag = viewModel.selectedTag.value.orEmpty()
        return when {
            tag.isBlank() || tag == StationDao.DEFAULT_TAG ->
                getString(R.string.channel_export_group_uncategorized)
            else -> ProvinceUtil.displayName(tag)
        }
    }

    private fun confirmRemove(station: RadioStation) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_confirm_title)
            .setMessage(getString(R.string.delete_confirm_msg, station.name))
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.remove(station) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteCategory(tag: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_category_title)
            .setMessage(getString(R.string.delete_category_msg, ProvinceUtil.displayName(tag)))
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteCategory(tag) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        private const val GROUP_CATEGORY = 1
        private const val GROUP_CONTENT = 2
        private const val MENU_ADD_CATEGORY = 1
        private const val MENU_SELECT = 2
        private const val MENU_CHECK = 3
        private const val MENU_DELETE_INVALID = 4
        private const val MENU_EXPORT = 5
        private const val TAG = "ChannelsFragment"
    }
}
