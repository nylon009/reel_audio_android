package com.ron.reelaudio.data.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.data.metadata.AudioMetadataExtractor
import com.ron.reelaudio.domain.model.ImportResult
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import java.util.UUID

class LocalMusicImporter(
    private val context: Context,
    private val dao: StationDao
) {
    private val extractor = AudioMetadataExtractor()

    fun importUris(
        uris: List<Uri>,
        category: String,
        onProgress: (current: Int, total: Int) -> Unit
    ): ImportResult {
        val result = ImportResult()
        uris.forEachIndexed { index, uri ->
            onProgress(index + 1, uris.size)
            val value = uri.toString()
            try {
                if (dao.localTrackExists(value)) {
                    result.skipped++
                    return@forEachIndexed
                }
                val station = buildTrack(uri, category)
                if (dao.saveStation(station)) result.added++
            } catch (e: Exception) {
                LogUtil.e(TAG, "import failed: $value", e)
            }
        }
        return result
    }

    private fun buildTrack(uri: Uri, category: String): RadioStation {
        val uuid = UUID.randomUUID().toString()
        val station = RadioStation(
            stationuuid = uuid,
            url = uri.toString(),
            urlResolved = uri.toString(),
            source = 1,
            mytag = category,
            isFavorite = 0,
            playable = 1,
            lastcheckok = 1,
            name = displayName(uri)
        )
        val metadata = extractor.extract(context, uri.toString(), uuid)
        extractor.applyToStation(station, metadata)
        station.metaParsed = 1
        return station
    }

    private fun displayName(uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        } catch (_: Exception) {
        }
        val path = uri.lastPathSegment.orEmpty()
        return try {
            java.net.URLDecoder.decode(path, "UTF-8")
        } catch (_: Exception) {
            path
        }
    }

    companion object {
        private const val TAG = "LocalMusicImporter"
    }
}
