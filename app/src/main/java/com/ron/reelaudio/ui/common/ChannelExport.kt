package com.ron.reelaudio.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ron.reelaudio.R
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.ExtinfUtil

/**
 * Shared EXTINF export flow used by the channel list and the search-results screen.
 * Copies the playlist to the clipboard and offers an immediate system share sheet.
 */
object ChannelExport {

    fun copyToClipboard(
        context: Context,
        stations: List<RadioStation>,
        groupTitle: String
    ): Boolean {
        val exportable = stations.filter { it.playUri.isNotBlank() }
        if (exportable.isEmpty()) {
            Toast.makeText(context, R.string.channel_export_empty, Toast.LENGTH_SHORT).show()
            return false
        }
        val content = ExtinfUtil.build(exportable, groupTitle)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(context.getString(R.string.channel_export_clip_label), content)
        )
        showDoneDialog(context, content, exportable.size)
        return true
    }

    private fun showDoneDialog(context: Context, content: String, count: Int) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.channel_export_done_title)
            .setMessage(context.getString(R.string.channel_export_done_msg, count))
            .setPositiveButton(R.string.channel_export_share) { _, _ -> share(context, content) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun share(context: Context, content: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.channel_export_subject))
            putExtra(Intent.EXTRA_TEXT, content)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.channel_export_share))
            )
        }
    }
}
