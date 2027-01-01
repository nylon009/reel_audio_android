package com.ron.reelaudio.data.repository

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.ron.reelaudio.data.cache.NasCacheManager
import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.data.importer.AudioSourceImporter
import com.ron.reelaudio.data.importer.LocalMusicImporter
import com.ron.reelaudio.domain.model.ImportResult
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil

/**
 * Single entry point for station data used by the ViewModel layer.
 */
class StationRepository(context: Context) {
    private val dao = StationDao(context.applicationContext)
    private val localImporter = LocalMusicImporter(context.applicationContext, dao)
    private val sourceImporter = AudioSourceImporter(dao)

    fun getFavorites(): List<RadioStation> = dao.getFavorites()

    fun getChannels(): List<RadioStation> = dao.getChannels()

    fun getMytags(): List<String> = dao.getMytags()

    fun addRadioCategory(name: String) = dao.addRadioCategory(name)

    fun getChannelsByMytag(tag: String): List<RadioStation> = dao.getChannelsByMytag(tag)

    fun deleteChannelsByMytag(tag: String): Int = dao.deleteStationsByMytag(tag)

    fun radioCategoryExists(tag: String): Boolean = dao.radioCategoryExists(tag)

    fun renameRadioCategory(oldTag: String, newTag: String): Boolean =
        dao.renameRadioCategory(oldTag, newTag)

    fun getStation(uuid: String): RadioStation? = dao.getStationByUuid(uuid)

    fun getStationsByUuids(uuids: List<String>): List<RadioStation> = dao.getStationsByUuids(uuids)

    fun saveStation(station: RadioStation): Boolean = dao.saveStation(station)

    fun saveStations(stations: List<RadioStation>): Int = dao.saveStations(stations)

    @Synchronized
    fun setFavorite(station: RadioStation, favorite: Boolean) {
        val start = SystemClock.elapsedRealtime()
        val old = station.isFavorite
        station.isFavorite = if (favorite) 1 else 0
        val updated = dao.setFavorite(station.stationuuid, favorite)
        if (!updated && favorite) {
            dao.saveStation(station)
        }
        LogUtil.i(
            TAG,
            "setFavorite uuid=${station.stationuuid} old=$old target=$favorite updated=$updated " +
                "elapsed=${SystemClock.elapsedRealtime() - start}ms thread=${Thread.currentThread().name}"
        )
    }

    fun isFavorited(uuid: String): Boolean = dao.isFavorited(uuid)

    fun removeStation(station: RadioStation) {
        dao.removeStation(station.stationuuid)
        if (station.isNas) NasCacheManager.getInstance().removeByUuid(station.stationuuid)
    }

    fun setPlayable(uuid: String, playable: Boolean) = dao.setPlayable(uuid, playable)

    fun setFailCount(uuid: String, failCount: Int) = dao.setFailCount(uuid, failCount)

    fun isPlayable(uuid: String): Boolean = dao.isPlayable(uuid)

    fun getLocalCategories(): List<String> = dao.getLocalCategories()

    fun addLocalCategory(name: String) = dao.addLocalCategory(name)

    fun localCategoryExists(name: String): Boolean = dao.localCategoryExists(name)

    fun renameLocalCategory(oldName: String, newName: String): Boolean =
        dao.renameLocalCategory(oldName, newName)

    /**
     * Deletes a local category and all audio sources in it. NAS caches are cleaned up
     * after the database rows are removed.
     */
    fun deleteLocalCategory(name: String): Int {
        val tracks = dao.getLocalTracks(name)
        val deleted = dao.deleteLocalCategory(name)
        if (deleted > 0) {
            tracks.filter { it.isNas }.forEach {
                NasCacheManager.getInstance().removeByUuid(it.stationuuid)
            }
        }
        return deleted
    }

    fun getLocalTracks(category: String): List<RadioStation> = dao.getLocalTracks(category)

    fun resetLocalPlayable() = dao.resetLocalPlayable()

    fun importLocalUris(uris: List<Uri>, category: String, onProgress: (Int, Int) -> Unit): ImportResult =
        localImporter.importUris(uris, category, onProgress)

    fun addNetworkAudio(url: String, name: String, category: String): Boolean =
        sourceImporter.addNetwork(url, name, category)

    fun addNasTracks(nas: NasConfig, remotePaths: List<String>, category: String): Int =
        sourceImporter.addNasTracks(nas, remotePaths, category)

    fun deleteNasTracks(nasId: String) {
        val uuids = dao.deleteNasTracks(nasId)
        uuids.forEach { NasCacheManager.getInstance().removeByUuid(it) }
    }

    companion object {
        private const val TAG = "StationRepository"
    }
}
