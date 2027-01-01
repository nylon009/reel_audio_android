package com.ron.reelaudio.data.metadata

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.ron.reelaudio.domain.model.AudioMetadata
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import java.io.File
import java.io.FileOutputStream

class AudioMetadataExtractor {
    fun extract(context: Context, uri: String, uuid: String): AudioMetadata {
        val metadata = AudioMetadata()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uri))
            metadata.title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            metadata.artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            metadata.album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            metadata.mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            retriever.embeddedPicture?.let { picture ->
                metadata.coverUri = saveCover(context, picture, uuid)
            }
        } catch (e: Exception) {
            LogUtil.e(TAG, "extract metadata failed: $uri", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        return metadata
    }

    fun applyToStation(station: RadioStation, metadata: AudioMetadata) {
        if (metadata.title.isNotBlank()) station.name = metadata.title
        if (metadata.artist.isNotBlank()) station.tags = metadata.artist
        if (metadata.album.isNotBlank()) station.country = metadata.album
        if (metadata.mimeType.isNotBlank()) station.codec = metadata.mimeType
        if (metadata.coverUri.isNotBlank()) station.favicon = metadata.coverUri
    }

    private fun saveCover(context: Context, picture: ByteArray, uuid: String): String {
        return try {
            val dir = File(context.filesDir, "covers").apply { mkdirs() }
            val file = File(dir, "$uuid.jpg")
            FileOutputStream(file).use { it.write(picture) }
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            LogUtil.e(TAG, "save cover failed", e)
            ""
        }
    }

    companion object {
        private const val TAG = "AudioMetadataExtractor"
    }
}
