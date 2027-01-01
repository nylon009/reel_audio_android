package com.ron.reelaudio.data.importer

import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.UrlUtil
import java.util.UUID

class AudioSourceImporter(private val dao: StationDao) {
    fun addNetwork(url: String, name: String, category: String): Boolean {
        val normalized = UrlUtil.normalizeHttpUrl(url)
        if (normalized.isEmpty()) return false
        if (dao.localTrackExists(normalized)) return false
        val title = name.trim().ifBlank { UrlUtil.fileNameFromUrl(normalized, true) }
        val station = RadioStation(
            stationuuid = UUID.randomUUID().toString(),
            name = title,
            url = normalized,
            urlResolved = normalized,
            source = 1,
            mytag = category,
            playable = 1,
            lastcheckok = 1
        )
        return dao.saveStation(station)
    }

    fun addNasTracks(nas: NasConfig, remotePaths: List<String>, category: String): Int {
        var added = 0
        remotePaths.forEach { remote ->
            try {
                val key = "nas://${nas.id}$remote"
                if (dao.localTrackExists(key)) return@forEach
                val station = RadioStation(
                    stationuuid = UUID.randomUUID().toString(),
                    name = UrlUtil.fileNameFromUrl(remote, false),
                    url = key,
                    urlResolved = key,
                    source = 1,
                    mytag = category,
                    playable = 1,
                    lastcheckok = 1
                )
                if (dao.saveStation(station)) added++
            } catch (e: Exception) {
                LogUtil.e(TAG, "add NAS track failed: $remote", e)
            }
        }
        return added
    }

    companion object {
        private const val TAG = "AudioSourceImporter"
    }
}
