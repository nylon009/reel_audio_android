package com.ron.reelaudio.ui.local

import com.ron.reelaudio.util.observe

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.databinding.DialogCategoryBinding
import com.ron.reelaudio.databinding.DialogNetworkUrlBinding
import com.ron.reelaudio.databinding.FragmentLocalBinding
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.ui.adapter.StationAdapter
import com.ron.reelaudio.ui.common.ChipOption
import com.ron.reelaudio.ui.common.SimpleViewModelFactory
import com.ron.reelaudio.ui.common.renderChips
import com.ron.reelaudio.ui.detail.DetailActivity
import com.ron.reelaudio.ui.nas.NasDialogs
import com.ron.reelaudio.util.LogUtil

class LocalFragment : Fragment() {
    private var _binding: FragmentLocalBinding? = null
    private val binding get() = _binding!!

    private val viewModel: LocalViewModel by viewModels {
        SimpleViewModelFactory {
            LocalViewModel(AppGraph.stationRepository, AppGraph.validityCheckManager)
        }
    }

    private lateinit var adapter: StationAdapter

    private val selected = linkedSetOf<String>()
    private var selectionMode = false

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            uris.forEach { uri ->
                try {
                    requireContext().contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
            }
            viewModel.importUris(uris, currentCategory())
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLocalBinding.inflate(inflater, container, false)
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
        binding.addFileButton.setOnClickListener { showAddOptions() }
        binding.addCategoryButton.setOnClickListener { showAddCategory() }

        viewModel.categories.observe(viewLifecycleOwner) { renderCategories() }
        viewModel.selectedCategory.observe(viewLifecycleOwner) { renderCategories() }
        viewModel.tracks.observe(viewLifecycleOwner) { tracks ->
            PlaybackEngine.getInstance().setBrowseList(tracks)
            adapter.submitList(tracks)
            if (selectionMode) {
                selected.retainAll(tracks.map { it.stationuuid }.toSet())
                if (selected.isEmpty()) exitSelection() else updateSelectionUi()
            }
            val empty = tracks.isEmpty()
            binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
            binding.recycler.visibility = if (empty) View.GONE else View.VISIBLE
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
        viewModel.loading.observe(viewLifecycleOwner) { loading ->
            binding.progress.visibility = if (loading) View.VISIBLE else View.GONE
        }
        viewModel.importProgress.observe(viewLifecycleOwner) { progress ->
            if (progress == null) {
                binding.importProgressRow.visibility = View.GONE
            } else {
                binding.importProgressRow.visibility = View.VISIBLE
                binding.importProgressText.text =
                    getString(R.string.importing_fmt, progress.first, progress.second)
            }
        }
        viewModel.importResult.observe(viewLifecycleOwner) { result ->
            if (result != null) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.local_import_result_fmt, result.added, result.skipped),
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.consumeImportResult()
            }
        }
        viewModel.networkResult.observe(viewLifecycleOwner) { result ->
            if (result != null) {
                val message = if (result) R.string.local_network_added else R.string.local_network_invalid
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                viewModel.consumeNetworkResult()
            }
        }
        viewModel.nasResult.observe(viewLifecycleOwner) { count ->
            if (count != null) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.local_nas_added_fmt, count),
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.consumeNasResult()
            }
        }
        viewModel.categoryAdded.observe(viewLifecycleOwner) { added ->
            if (added != null) {
                viewModel.consumeCategoryAdded()
            }
        }
        viewModel.categoryError.observe(viewLifecycleOwner) { message ->
            if (message != null) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                viewModel.consumeCategoryError()
            }
        }
        PlaybackEngine.getInstance().state.observe(viewLifecycleOwner) { state ->
            adapter.updatePlayback(state)
        }
    }

    override fun onResume() {
        super.onResume()
        LogUtil.i(TAG, "onResume load local")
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

    private fun currentCategory(): String = viewModel.selectedCategory.value.orEmpty()

    private fun renderCategories() {
        if (_binding == null) return
        val options = mutableListOf(ChipOption("", getString(R.string.local_default_category)))
        viewModel.categories.value.orEmpty().forEach { options.add(ChipOption(it, it)) }
        renderChips(
            binding.categoryChips,
            options,
            currentCategory(),
            onLongClick = { category -> showCategoryActions(category) }
        ) { category -> viewModel.selectCategory(category) }
    }

    private fun showCategoryActions(category: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(category.ifBlank { getString(R.string.local_default_category) })
            .setItems(
                arrayOf(
                    getString(R.string.category_rename),
                    getString(R.string.delete_category_title)
                )
            ) { _, which ->
                when (which) {
                    0 -> showRenameCategoryDialog(category)
                    1 -> confirmDeleteCategory(category)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showRenameCategoryDialog(category: String) {
        val dialogBinding = DialogCategoryBinding.inflate(layoutInflater)
        dialogBinding.categoryInput.setText(category)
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
                    viewModel.renameCategory(category, name)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteCategory(category: String) {
        val displayName = category.ifBlank { getString(R.string.local_default_category) }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_category_title)
            .setMessage(getString(R.string.local_category_delete_msg, displayName))
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteCategory(category) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddOptions() {
        val options = arrayOf(
            getString(R.string.local_audio_local),
            getString(R.string.local_audio_network),
            getString(R.string.local_audio_nas)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.local_add_audio_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> audioPicker.launch(arrayOf("audio/*"))
                    1 -> showNetworkDialog()
                    2 -> NasDialogs.showPicker(requireContext()) { nas, paths ->
                        viewModel.addNasTracks(nas, paths, currentCategory())
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAddCategory() {
        val dialogBinding = DialogCategoryBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.local_add_category)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = dialogBinding.categoryInput.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return@setPositiveButton
                if (name in viewModel.categories.value.orEmpty()) {
                    Toast.makeText(requireContext(), R.string.local_category_exists, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                viewModel.addCategory(name)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showNetworkDialog() {
        val dialogBinding = DialogNetworkUrlBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.local_network_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.add) { _, _ ->
                viewModel.addNetwork(
                    dialogBinding.networkUrlInput.text?.toString().orEmpty(),
                    dialogBinding.networkNameInput.text?.toString().orEmpty(),
                    currentCategory()
                )
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun play(station: RadioStation) {
        PlaybackEngine.getInstance().playFromList(adapter.currentList, station)
    }

    private fun confirmRemove(station: RadioStation) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_confirm_title)
            .setMessage(getString(R.string.delete_confirm_msg, station.name))
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.remove(station) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showOverflowMenu() {
        val popup = PopupMenu(requireContext(), binding.overflowButton)
        val menu = popup.menu
        (menu as? MenuBuilder)?.setGroupDividerEnabled(true)
        menu.add(GROUP_CATEGORY, MENU_ADD_CATEGORY, 0, R.string.category_add)
        menu.add(GROUP_CONTENT, MENU_SELECT, 1, R.string.channel_menu_multi_select)
        menu.add(GROUP_CONTENT, MENU_CHECK, 2, R.string.local_check_validity)
        menu.add(GROUP_CONTENT, MENU_DELETE_INVALID, 3, R.string.local_delete_invalid)
        val hasTracks = adapter.currentList.isNotEmpty()
        val hasSelection = selectionMode && selected.isNotEmpty()
        menu.findItem(MENU_ADD_CATEGORY)?.isEnabled = true
        menu.findItem(MENU_SELECT)?.isEnabled = hasTracks && !selectionMode
        menu.findItem(MENU_CHECK)?.isEnabled = hasSelection
        menu.findItem(MENU_DELETE_INVALID)?.isEnabled = hasSelection
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_ADD_CATEGORY -> {
                    showAddCategory()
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
        if (selected.isEmpty()) exitSelection() else updateSelectionUi()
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
        if (selected.isEmpty()) exitSelection() else updateSelectionUi()
    }

    private fun exitSelection() {
        selectionMode = false
        selected.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (_binding == null) return
        adapter.setSelectionMode(selectionMode)
        adapter.setSelected(selected)
        binding.selectionBar.visibility = if (selectionMode) View.VISIBLE else View.GONE
        binding.selectionText.text = if (selected.isEmpty()) {
            getString(R.string.channel_select_hint)
        } else {
            getString(R.string.channel_selected_fmt, selected.size)
        }
    }

    private fun selectedStations(): List<RadioStation> =
        adapter.currentList.filter { it.stationuuid in selected }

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

    companion object {
        private const val TAG = "LocalFragment"
        private const val GROUP_CATEGORY = 1
        private const val GROUP_CONTENT = 2
        private const val MENU_ADD_CATEGORY = 1
        private const val MENU_SELECT = 2
        private const val MENU_CHECK = 3
        private const val MENU_DELETE_INVALID = 4
    }
}

