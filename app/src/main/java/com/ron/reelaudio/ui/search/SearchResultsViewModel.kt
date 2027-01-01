package com.ron.reelaudio.ui.search

import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ron.reelaudio.data.remote.RadioBrowserApi
import com.ron.reelaudio.data.remote.StationSearchQuery
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Loads remote discovery results. Results are only written to the database when the user
 * favorites them or adds them to a category.
 */
class SearchResultsViewModel(
    private val api: RadioBrowserApi,
    private val repository: StationRepository,
    private val query: StationSearchQuery?
) : ViewModel() {
    private val _stations = MutableLiveData<List<RadioStation>>(emptyList())
    val stations: LiveData<List<RadioStation>> = _stations

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _error = MutableLiveData<String?>(null)
    val error: LiveData<String?> = _error

    private val _favoriteCount = MutableLiveData<Int?>(null)
    val favoriteCount: LiveData<Int?> = _favoriteCount

    private val _categoryResult = MutableLiveData<Pair<Int, String>?>(null)
    val categoryResult: LiveData<Pair<Int, String>?> = _categoryResult

    init {
        load()
    }

    fun load() {
        if (_loading.value == true) return
        val start = SystemClock.elapsedRealtime()
        _loading.value = true
        _error.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val found = (if (query == null) {
                    api.fetchPopularStations()
                } else {
                    api.searchStations(query)
                })
                    .filter { it.name.isNotBlank() && it.stationuuid.isNotBlank() }
                    .distinctBy { it.stationuuid }
                    .sortedWith(
                        compareByDescending<RadioStation> { it.clickcount }
                            .thenByDescending { it.votes }
                            .thenBy { it.name.lowercase() }
                    )

                val stored = repository.getStationsByUuids(found.map { it.stationuuid })
                    .associateBy { it.stationuuid }
                found.forEach { station ->
                    station.source = 0
                    stored[station.stationuuid]?.let { saved ->
                        station.isFavorite = saved.isFavorite
                        station.playable = saved.playable
                        if (saved.mytag.isNotBlank()) station.mytag = saved.mytag
                    }
                }
                LogUtil.i(
                    TAG,
                    "load results count=${found.size} elapsed=${SystemClock.elapsedRealtime() - start}ms"
                )
                _stations.postValue(found)
            } catch (e: Exception) {
                LogUtil.e(TAG, "load results failed after ${SystemClock.elapsedRealtime() - start}ms", e)
                _error.postValue(e.message ?: "未知错误")
                _stations.postValue(emptyList())
            } finally {
                _loading.postValue(false)
            }
        }
    }

    fun toggleFavorite(station: RadioStation) {
        val start = SystemClock.elapsedRealtime()
        val expected = station.isFavorite != 1
        LogUtil.i(
            TAG,
            "favorite click uuid=${station.stationuuid} name=${station.name} " +
                "memoryFav=${station.isFavorite} expected=$expected"
        )
        station.isFavorite = if (expected) 1 else 0
        _stations.value = _stations.value.orEmpty().toList()
        viewModelScope.launch(Dispatchers.IO) {
            repository.setFavorite(station, expected)
            LogUtil.i(
                TAG,
                "favorite done uuid=${station.stationuuid} expected=$expected " +
                    "elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
        }
    }

    fun favoriteStations(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            targets.forEach { repository.setFavorite(it, true) }
            targets.forEach { it.isFavorite = 1 }
            _stations.postValue(_stations.value.orEmpty().toList())
            _favoriteCount.postValue(targets.size)
        }
    }

    fun addToCategory(targets: List<RadioStation>, category: String) {
        if (targets.isEmpty() || category.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            targets.forEach {
                it.mytag = category
                it.source = 0
            }
            repository.saveStations(targets)
            _stations.postValue(_stations.value.orEmpty().toList())
            _categoryResult.postValue(targets.size to category)
        }
    }

    fun consumeFavoriteCount() {
        _favoriteCount.value = null
    }

    fun consumeCategoryResult() {
        _categoryResult.value = null
    }

    fun consumeError() {
        _error.value = null
    }

    companion object {
        private const val TAG = "SearchResultsVM"
    }
}
