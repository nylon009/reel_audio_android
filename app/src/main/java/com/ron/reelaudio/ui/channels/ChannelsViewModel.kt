package com.ron.reelaudio.ui.channels

import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ron.reelaudio.R
import com.ron.reelaudio.data.db.StationDao
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.check.ValidityCheckManager
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ChannelsViewModel(
    private val repository: StationRepository,
    private val checkManager: ValidityCheckManager
) : ViewModel() {
    private val _tags = MutableLiveData<List<String>>(listOf(StationDao.DEFAULT_TAG))
    val tags: LiveData<List<String>> = _tags

    private val _selectedTag = MutableLiveData(StationDao.DEFAULT_TAG)
    val selectedTag: LiveData<String> = _selectedTag

    private val _stations = MutableLiveData<List<RadioStation>>(emptyList())
    val stations: LiveData<List<RadioStation>> = _stations

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _categoryError = MutableLiveData<Int?>(null)
    val categoryError: LiveData<Int?> = _categoryError

    private val _checkResult = MutableLiveData<Pair<Int, Int>?>(null)
    val checkResult: LiveData<Pair<Int, Int>?> = _checkResult

    fun load() {
        _loading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val tags = repository.getMytags().toMutableList()
            if (StationDao.DEFAULT_TAG !in tags) tags.add(0, StationDao.DEFAULT_TAG)
            _tags.postValue(tags)
            val current = _selectedTag.value ?: StationDao.DEFAULT_TAG
            val target = if (current in tags) current else tags.first()
            _selectedTag.postValue(target)
            _stations.postValue(repository.getChannelsByMytag(target))
            _loading.postValue(false)
        }
    }

    fun selectTag(tag: String) {
        _selectedTag.value = tag
        _loading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            _stations.postValue(repository.getChannelsByMytag(tag))
            _loading.postValue(false)
        }
    }

    fun addCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _categoryError.postValue(R.string.category_name_empty)
            return
        }
        if (trimmed == StationDao.DEFAULT_TAG) {
            _categoryError.postValue(R.string.category_name_reserved)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.radioCategoryExists(trimmed)) {
                _categoryError.postValue(R.string.category_name_exists)
                return@launch
            }
            repository.addRadioCategory(trimmed)
            val tags = repository.getMytags().toMutableList()
            if (StationDao.DEFAULT_TAG !in tags) tags.add(0, StationDao.DEFAULT_TAG)
            _tags.postValue(tags)
            _selectedTag.postValue(trimmed)
            _stations.postValue(repository.getChannelsByMytag(trimmed))
        }
    }

    fun renameCategory(oldTag: String, newTag: String) {
        val trimmed = newTag.trim()
        if (trimmed.isEmpty()) {
            _categoryError.postValue(R.string.category_name_empty)
            return
        }
        if (trimmed == StationDao.DEFAULT_TAG) {
            _categoryError.postValue(R.string.category_name_reserved)
            return
        }
        if (trimmed == oldTag) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!repository.radioCategoryExists(oldTag)) {
                _categoryError.postValue(R.string.category_rename_empty)
                return@launch
            }
            if (repository.radioCategoryExists(trimmed)) {
                _categoryError.postValue(R.string.category_name_exists)
                return@launch
            }
            if (!repository.renameRadioCategory(oldTag, trimmed)) {
                _categoryError.postValue(R.string.category_rename_failed)
                return@launch
            }
            val tags = repository.getMytags().toMutableList()
            if (StationDao.DEFAULT_TAG !in tags) tags.add(0, StationDao.DEFAULT_TAG)
            _tags.postValue(tags)
            val current = _selectedTag.value ?: StationDao.DEFAULT_TAG
            val target = if (current == oldTag) {
                trimmed
            } else if (current in tags) {
                current
            } else {
                tags.first()
            }
            _selectedTag.postValue(target)
            _stations.postValue(repository.getChannelsByMytag(target))
        }
    }

    fun consumeCategoryError() {
        _categoryError.value = null
    }

    fun toggleFavorite(station: RadioStation) {
        val start = SystemClock.elapsedRealtime()
        val tag = _selectedTag.value ?: StationDao.DEFAULT_TAG
        val expected = station.isFavorite != 1
        LogUtil.i(
            TAG,
            "favorite click uuid=${station.stationuuid} name=${station.name} " +
                "memoryFav=${station.isFavorite} expected=$expected tag=$tag"
        )
        _stations.value = _stations.value.orEmpty().map {
            if (it.stationuuid == station.stationuuid) it.withFavorite(expected) else it
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.setFavorite(station, expected)
            val list = repository.getChannelsByMytag(tag)
            LogUtil.i(
                TAG,
                "favorite done uuid=${station.stationuuid} expected=$expected " +
                    "listSize=${list.size} elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
            _stations.postValue(list)
        }
    }

    fun remove(station: RadioStation) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeStation(station)
            _stations.postValue(repository.getChannelsByMytag(_selectedTag.value ?: StationDao.DEFAULT_TAG))
            _tags.postValue(
                repository.getMytags().toMutableList().apply {
                    if (StationDao.DEFAULT_TAG !in this) add(0, StationDao.DEFAULT_TAG)
                }
            )
        }
    }

    /**
     * Deletes a category together with every channel in it, then selects a remaining
     * category so the list is never left pointing at a removed tag.
     */
    fun deleteCategory(tag: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteChannelsByMytag(tag)
            val tags = repository.getMytags().toMutableList()
            if (StationDao.DEFAULT_TAG !in tags) tags.add(0, StationDao.DEFAULT_TAG)
            _tags.postValue(tags)
            val current = _selectedTag.value ?: StationDao.DEFAULT_TAG
            val target = when {
                current != tag && current in tags -> current
                StationDao.DEFAULT_TAG in tags -> StationDao.DEFAULT_TAG
                else -> tags.first()
            }
            _selectedTag.postValue(target)
            _stations.postValue(repository.getChannelsByMytag(target))
        }
    }

    /**
     * Starts a background validity check task. A failed check increments the station's
     * persisted failure counter; a successful check resets it to zero. Starting a check
     * never blocks later selection or other checks.
     */
    fun checkStations(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        val category = _selectedTag.value ?: StationDao.DEFAULT_TAG
        val taskId = checkManager.startCheck(targets, category)
        viewModelScope.launch(Dispatchers.IO) {
            val task = checkManager.await(taskId) ?: return@launch
            if ((_selectedTag.value ?: StationDao.DEFAULT_TAG) == category) {
                reloadStations()
            }
            _checkResult.postValue(task.total to task.invalid)
        }
    }

    fun deleteStations(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            targets.forEach { repository.removeStation(it) }
            val current = _selectedTag.value ?: StationDao.DEFAULT_TAG
            val tags = repository.getMytags().toMutableList()
            if (StationDao.DEFAULT_TAG !in tags) tags.add(0, StationDao.DEFAULT_TAG)
            _tags.postValue(tags)
            val target = if (current in tags) current else tags.first()
            _selectedTag.postValue(target)
            _stations.postValue(repository.getChannelsByMytag(target))
        }
    }

    fun consumeCheckResult() {
        _checkResult.value = null
    }

    private fun reloadStations() {
        val tag = _selectedTag.value ?: StationDao.DEFAULT_TAG
        _stations.postValue(repository.getChannelsByMytag(tag))
    }

    companion object {
        private const val TAG = "ChannelsViewModel"
    }
}
