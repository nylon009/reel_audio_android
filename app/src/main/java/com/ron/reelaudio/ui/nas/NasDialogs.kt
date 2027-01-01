package com.ron.reelaudio.ui.nas

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.R
import com.ron.reelaudio.data.webdav.WebDavClient
import com.ron.reelaudio.databinding.DialogNasEditBinding
import com.ron.reelaudio.databinding.DialogNasManageBinding
import com.ron.reelaudio.databinding.DialogNasPickerBinding
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.nasDisplayName
import com.ron.reelaudio.domain.model.urlHost
import com.ron.reelaudio.util.LogUtil
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Dialogs for managing WebDAV / NAS servers and picking audio files from them.
 */
object NasDialogs {
    private const val TAG = "NasDialogs"

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun showManage(context: Context, onChanged: () -> Unit = {}) {
        val binding = DialogNasManageBinding.inflate(LayoutInflater.from(context))
        val recycler = binding.recycler
        recycler.layoutManager = LinearLayoutManager(context)

        lateinit var refresh: () -> Unit
        val adapter = NasConfigAdapter(
            onEdit = { config ->
                showEdit(context, config) {
                    refresh()
                    onChanged()
                }
            },
            onDelete = { config ->
                confirmDelete(context, config) {
                    refresh()
                    onChanged()
                }
            }
        )
        recycler.adapter = adapter

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .create()

        var refreshGeneration = 0
        refresh = {
            val generation = ++refreshGeneration
            ioExecutor.execute {
                val configs = AppGraph.nasRepository.load()
                mainHandler.post {
                    if (generation != refreshGeneration) return@post
                    adapter.submitList(configs)
                    val empty = configs.isEmpty()
                    binding.emptyText.visibility = if (empty) View.VISIBLE else View.GONE
                    recycler.visibility = if (empty) View.GONE else View.VISIBLE
                }
            }
        }

        binding.addNasButton.setOnClickListener {
            showEdit(context, null) {
                refresh()
                onChanged()
            }
        }
        binding.closeButton.setOnClickListener { dialog.dismiss() }

        dialog.show()
        refresh()
    }

    fun showEdit(context: Context, existing: NasConfig?, onSaved: () -> Unit) {
        val binding = DialogNasEditBinding.inflate(LayoutInflater.from(context))
        if (existing != null) {
            binding.nasNameInput.setText(existing.name)
            binding.nasUrlInput.setText(existing.url)
            binding.nasUserInput.setText(existing.username)
            binding.nasPassInput.setText(existing.password)
            binding.allowInsecureCheck.isChecked = existing.allowInsecureSSL
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) R.string.nas_add_title else R.string.nas_edit_title)
            .setView(binding.root)
            .create()

        fun save(config: NasConfig) {
            ioExecutor.execute {
                AppGraph.nasRepository.save(config)
                mainHandler.post {
                    Toast.makeText(context, R.string.nas_saved, Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    onSaved()
                }
            }
        }

        binding.cancelButton.setOnClickListener { dialog.dismiss() }
        binding.saveButton.setOnClickListener {
            val url = binding.nasUrlInput.text?.toString()?.trim().orEmpty()
            if (url.isEmpty()) {
                Toast.makeText(context, R.string.nas_required_url, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val username = binding.nasUserInput.text?.toString()?.trim().orEmpty()
            val password = binding.nasPassInput.text?.toString().orEmpty()
            val name = binding.nasNameInput.text?.toString()?.trim().orEmpty()
                .ifBlank { urlHost(url).ifBlank { url } }
            val config = (existing ?: NasConfig(id = UUID.randomUUID().toString())).copy(
                name = name,
                url = url,
                username = username,
                password = password,
                allowInsecureSSL = binding.allowInsecureCheck.isChecked
            )

            binding.saveButton.isEnabled = false
            Toast.makeText(context, R.string.nas_checking, Toast.LENGTH_SHORT).show()
            ioExecutor.execute {
                val connected = try {
                    WebDavClient(config).testConnection()
                } catch (e: Exception) {
                    LogUtil.w(TAG, "test NAS connection failed", e)
                    false
                }
                mainHandler.post {
                    binding.saveButton.isEnabled = true
                    if (connected) {
                        save(config)
                    } else {
                        dialog.dismiss()
                        MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.nas_connect_failed_title)
                            .setMessage(R.string.nas_connect_failed_msg)
                            .setPositiveButton(R.string.nas_save_anyway) { _, _ -> save(config) }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                }
            }
        }

        dialog.show()
    }

    fun showPicker(context: Context, onPicked: (NasConfig, List<String>) -> Unit) {
        ioExecutor.execute {
            val configs = AppGraph.nasRepository.load()
            mainHandler.post {
                if (configs.isEmpty()) {
                    MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.nas_select_title)
                        .setMessage(R.string.nas_select_first)
                        .setPositiveButton(R.string.nas_add_button) { _, _ -> showManage(context) }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                    return@post
                }
                if (configs.size == 1) {
                    showPickerFor(context, configs.first(), onPicked)
                    return@post
                }
                val labels = configs.map { nasDisplayName(it) }.toTypedArray()
                MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.nas_select_title)
                    .setItems(labels) { _, index ->
                        showPickerFor(context, configs[index], onPicked)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun showPickerFor(
        context: Context,
        config: NasConfig,
        onPicked: (NasConfig, List<String>) -> Unit
    ) {
        val binding = DialogNasPickerBinding.inflate(LayoutInflater.from(context))
        binding.title.text = nasDisplayName(config)
        binding.recycler.layoutManager = LinearLayoutManager(context)

        var currentPath = "/"
        lateinit var adapter: NasEntryAdapter
        lateinit var loadPath: (String) -> Unit
        var updateButtons: (() -> Unit)? = null

        adapter = NasEntryAdapter(
            onClick = { entry ->
                if (entry.isDirectory) {
                    loadPath(joinPath(currentPath, entry.name))
                } else {
                    adapter.toggle(entry)
                }
            },
            onSelectionChanged = { updateButtons?.invoke() }
        )
        binding.recycler.adapter = adapter

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .create()

        updateButtons = {
            binding.upButton.isEnabled = currentPath != "/"
            binding.selectAllButton.text = context.getString(
                if (adapter.allSelected()) R.string.nas_picker_deselect_all
                else R.string.nas_picker_select_all
            )
            binding.addSelectedButton.text =
                context.getString(R.string.nas_picker_add_selected_fmt, adapter.selectedCount())
        }

        loadPath = { path ->
            currentPath = path
            binding.pathText.text = path
            binding.progress.visibility = View.VISIBLE
            binding.errorText.visibility = View.GONE
            updateButtons?.invoke()
            ioExecutor.execute {
                try {
                    val entries = WebDavClient(config).listDirectory(path)
                        .filter { it.isDirectory || isAudioFile(it.name) }
                    mainHandler.post {
                        binding.progress.visibility = View.GONE
                        adapter.submit(entries, path)
                        updateButtons?.invoke()
                    }
                } catch (e: Exception) {
                    LogUtil.w(TAG, "list NAS directory failed: $path", e)
                    mainHandler.post {
                        binding.progress.visibility = View.GONE
                        binding.errorText.text = context.getString(R.string.nas_picker_load_failed)
                        binding.errorText.visibility = View.VISIBLE
                    }
                }
            }
        }

        binding.upButton.setOnClickListener {
            if (currentPath != "/") loadPath(parentPath(currentPath))
        }
        binding.selectAllButton.setOnClickListener { adapter.toggleAll() }
        binding.addSelectedButton.setOnClickListener {
            if (adapter.selectedCount() == 0) {
                Toast.makeText(context, R.string.nas_picker_pick_audio, Toast.LENGTH_SHORT).show()
            } else {
                val paths = adapter.selectedPaths()
                dialog.dismiss()
                onPicked(config, paths)
            }
        }
        binding.closeButton.setOnClickListener { dialog.dismiss() }

        dialog.show()
        updateButtons?.invoke()
        loadPath("/")
    }

    private fun confirmDelete(context: Context, config: NasConfig, onDeleted: () -> Unit) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.nas_delete_title)
            .setMessage(R.string.nas_delete_msg)
            .setPositiveButton(R.string.delete) { _, _ ->
                ioExecutor.execute {
                    try {
                        AppGraph.nasRepository.remove(config.id)
                        AppGraph.stationRepository.deleteNasTracks(config.id)
                    } catch (e: Exception) {
                        LogUtil.e(TAG, "delete NAS failed", e)
                    }
                    mainHandler.post { onDeleted() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
