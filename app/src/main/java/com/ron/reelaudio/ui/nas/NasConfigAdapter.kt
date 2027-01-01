package com.ron.reelaudio.ui.nas

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ron.reelaudio.databinding.ItemNasConfigBinding
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.nasDisplayName

class NasConfigAdapter(
    private val onEdit: (NasConfig) -> Unit,
    private val onDelete: (NasConfig) -> Unit
) : ListAdapter<NasConfig, NasConfigAdapter.ConfigViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ConfigViewHolder {
        val binding = ItemNasConfigBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ConfigViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ConfigViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ConfigViewHolder(private val binding: ItemNasConfigBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(config: NasConfig) {
            binding.name.text = nasDisplayName(config)
            binding.url.text = config.url
            binding.editButton.setOnClickListener { onEdit(config) }
            binding.deleteButton.setOnClickListener { onDelete(config) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<NasConfig>() {
            override fun areItemsTheSame(oldItem: NasConfig, newItem: NasConfig): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: NasConfig, newItem: NasConfig): Boolean =
                oldItem == newItem
        }
    }
}
