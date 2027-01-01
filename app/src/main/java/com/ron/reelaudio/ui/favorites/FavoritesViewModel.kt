package com.ron.reelaudio.ui.favorites

import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FavoritesViewModel(private val repository: StationRepository) : ViewModel() {
    private val _stations = MutableLiveData<List<RadioStation>>(emptyList())
    val stations: LiveData<List<RadioStation>> = _stations

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    fun load() {
        val start = SystemClock.elapsedRealtime()
        _loading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.getFavorites()
            LogUtil.i(
                TAG,
                "load favorites count=${result.size} elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
            _stations.postValue(result)
            _loading.postValue(false)
        }
    }

    fun toggleFavorite(station: RadioStation) {
        val start = SystemClock.elapsedRealtime()
        val expected = station.isFavorite != 1
        val current = _stations.value.orEmpty()
        LogUtil.i(
            TAG,
            "toggleFavorite click uuid=${station.stationuuid} memoryFav=${station.isFavorite} " +
                "expected=$expected listSize=${current.size}"
        )
        _stations.value = if (expected) {
            current.map { if (it.stationuuid == station.stationuuid) it.withFavorite(true) else it }
        } else {
            current.filterNot { it.stationuuid == station.stationuuid }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.setFavorite(station, expected)
            val latest = repository.getFavorites()
            LogUtil.i(
                TAG,
                "toggleFavorite done uuid=${station.stationuuid} expected=$expected " +
                    "listSize=${latest.size} elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
            _stations.postValue(latest)
        }
    }

    fun setFavorite(station: RadioStation, favorite: Boolean) {
        val start = SystemClock.elapsedRealtime()
        LogUtil.i(TAG, "setFavorite click uuid=${station.stationuuid} favorite=$favorite")
        viewModelScope.launch(Dispatchers.IO) {
            repository.setFavorite(station, favorite)
            val latest = repository.getFavorites()
            LogUtil.i(
                TAG,
                "setFavorite done uuid=${station.stationuuid} favorite=$favorite " +
                    "listSize=${latest.size} elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
            _stations.postValue(latest)
        }
    }

    fun remove(station: RadioStation) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeStation(station)
            _stations.postValue(repository.getFavorites())
        }
    }

    companion object {
        private const val TAG = "FavoritesViewModel"
    }
}
