package com.ron.reelaudio.ui.nas

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ron.reelaudio.databinding.ItemNasEntryBinding
import com.ron.reelaudio.domain.model.WebDavEntry

class NasEntryAdapter(
    private val onClick: (WebDavEntry) -> Unit,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<NasEntryAdapter.EntryViewHolder>() {

    private var entries: List<WebDavEntry> = emptyList()
    private var basePath: String = "/"
    private val selected = linkedSetOf<String>()

    fun submit(items: List<WebDavEntry>, path: String) {
        entries = items.sortedWith(compareByDescending<WebDavEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        basePath = path
        notifyDataSetChanged()
        onSelectionChanged()
    }

    fun selectedPaths(): List<String> = selected.toList()

    fun selectedCount(): Int = selected.size

    fun toggle(entry: WebDavEntry) {
        val key = pathOf(entry)
        if (!selected.add(key)) selected.remove(key)
        notifyDataSetChanged()
        onSelectionChanged()
    }

    fun toggleAll() {
        val files = entries.filterNot { it.isDirectory }
        val allSelected = files.isNotEmpty() && files.all { pathOf(it) in selected }
        files.forEach { entry ->
            val key = pathOf(entry)
            if (allSelected) selected.remove(key) else selected.add(key)
        }
        notifyDataSetChanged()
        onSelectionChanged()
    }

    fun allSelected(): Boolean {
        val files = entries.filterNot { it.isDirectory }
        return files.isNotEmpty() && files.all { pathOf(it) in selected }
    }

    private fun pathOf(entry: WebDavEntry): String = joinPath(basePath, entry.name)

    override fun getItemCount(): Int = entries.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntryViewHolder {
        val binding = ItemNasEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: EntryViewHolder, position: Int) {
        holder.bind(entries[position])
    }

    inner class EntryViewHolder(private val binding: ItemNasEntryBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(entry: WebDavEntry) {
            binding.icon.text = if (entry.isDirectory) "📁" else "🎵"
            binding.name.text = entry.name
            binding.size.text = if (entry.isDirectory) "" else formatSize(entry.size)
            binding.check.visibility = if (entry.isDirectory) View.GONE else View.VISIBLE
            binding.check.isChecked = pathOf(entry) in selected
            binding.root.setOnClickListener { onClick(entry) }
        }
    }
}
