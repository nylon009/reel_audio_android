package com.ron.reelaudio.ui.local

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ron.reelaudio.R
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.check.ValidityCheckManager
import com.ron.reelaudio.domain.model.ImportResult
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class LocalViewModel(
    private val repository: StationRepository,
    private val checkManager: ValidityCheckManager
) : ViewModel() {
    private val _categories = MutableLiveData<List<String>>(emptyList())
    val categories: LiveData<List<String>> = _categories

    private val _selectedCategory = MutableLiveData("")
    val selectedCategory: LiveData<String> = _selectedCategory

    private val _tracks = MutableLiveData<List<RadioStation>>(emptyList())
    val tracks: LiveData<List<RadioStation>> = _tracks

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _importProgress = MutableLiveData<Pair<Int, Int>?>(null)
    val importProgress: LiveData<Pair<Int, Int>?> = _importProgress

    private val _importResult = MutableLiveData<ImportResult?>(null)
    val importResult: LiveData<ImportResult?> = _importResult

    private val _networkResult = MutableLiveData<Boolean?>(null)
    val networkResult: LiveData<Boolean?> = _networkResult

    private val _nasResult = MutableLiveData<Int?>(null)
    val nasResult: LiveData<Int?> = _nasResult

    private val _categoryAdded = MutableLiveData<String?>(null)
    val categoryAdded: LiveData<String?> = _categoryAdded

    private val _categoryError = MutableLiveData<Int?>(null)
    val categoryError: LiveData<Int?> = _categoryError

    private val _checkResult = MutableLiveData<Pair<Int, Int>?>(null)
    val checkResult: LiveData<Pair<Int, Int>?> = _checkResult

    fun load() {
        viewModelScope.launch(Dispatchers.IO) {
            val categories = repository.getLocalCategories()
            _categories.postValue(categories)
            val current = _selectedCategory.value.orEmpty()
            val target = if (current.isNotBlank() && current !in categories) "" else current
            _selectedCategory.postValue(target)
            loadTracksInternal(target)
        }
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
        loadTracks(category)
    }

    fun addCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.addLocalCategory(trimmed)
            _categoryAdded.postValue(trimmed)
            val categories = repository.getLocalCategories()
            _categories.postValue(categories)
            _selectedCategory.postValue(trimmed)
            loadTracksInternal(trimmed)
        }
    }

    fun renameCategory(oldName: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            _categoryError.postValue(R.string.category_name_empty)
            return
        }
        if (trimmed == oldName) return
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.localCategoryExists(trimmed)) {
                _categoryError.postValue(R.string.category_name_exists)
                return@launch
            }
            if (!repository.renameLocalCategory(oldName, trimmed)) {
                _categoryError.postValue(R.string.category_rename_failed)
                return@launch
            }
            val categories = repository.getLocalCategories()
            _categories.postValue(categories)
            val current = _selectedCategory.value.orEmpty()
            val target = if (current == oldName) {
                trimmed
            } else if (current.isBlank() || current in categories) {
                current
            } else {
                ""
            }
            _selectedCategory.postValue(target)
            loadTracksInternal(target)
        }
    }

    fun deleteCategory(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteLocalCategory(name)
            val categories = repository.getLocalCategories()
            _categories.postValue(categories)
            val current = _selectedCategory.value.orEmpty()
            val target = if (current == name) {
                ""
            } else if (current.isBlank() || current in categories) {
                current
            } else {
                ""
            }
            _selectedCategory.postValue(target)
            loadTracksInternal(target)
        }
    }

    fun consumeCategoryError() {
        _categoryError.value = null
    }

    fun importUris(uris: List<Uri>, category: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.importLocalUris(uris, category) { current, total ->
                _importProgress.postValue(current to total)
            }
            _importProgress.postValue(null)
            _importResult.postValue(result)
            loadTracksInternal(category)
        }
    }

    fun addNetwork(url: String, name: String, category: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.addNetworkAudio(url, name, category)
            _networkResult.postValue(ok)
            if (ok) loadTracksInternal(category)
        }
    }

    fun addNasTracks(nas: NasConfig, paths: List<String>, category: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = repository.addNasTracks(nas, paths, category)
            _nasResult.postValue(count)
            if (count > 0) loadTracksInternal(category)
        }
    }

    fun toggleFavorite(station: RadioStation) {
        val start = SystemClock.elapsedRealtime()
        val category = _selectedCategory.value.orEmpty()
        val expected = station.isFavorite != 1
        LogUtil.i(
            TAG,
            "favorite click uuid=${station.stationuuid} name=${station.name} " +
                "memoryFav=${station.isFavorite} expected=$expected category=$category"
        )
        _tracks.value = _tracks.value.orEmpty().map {
            if (it.stationuuid == station.stationuuid) it.withFavorite(expected) else it
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.setFavorite(station, expected)
            loadTracksInternal(category)
            LogUtil.i(
                TAG,
                "favorite done uuid=${station.stationuuid} expected=$expected " +
                    "elapsed=${SystemClock.elapsedRealtime() - start}ms"
            )
        }
    }

    fun remove(station: RadioStation) {
        val category = _selectedCategory.value.orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeStation(station)
            loadTracksInternal(category)
        }
    }

    /**
     * Starts a background validity check task. A failed check increments the persisted
     * failure counter; a successful check resets it to zero. Starting a check never blocks
     * later selection or other checks.
     */
    fun checkStations(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        val category = _selectedCategory.value.orEmpty()
        val taskId = checkManager.startCheck(targets, category)
        viewModelScope.launch(Dispatchers.IO) {
            val task = checkManager.await(taskId) ?: return@launch
            if (_selectedCategory.value.orEmpty() == category) {
                loadTracksInternal(category)
            }
            _checkResult.postValue(task.total to task.invalid)
        }
    }

    fun deleteStations(targets: List<RadioStation>) {
        if (targets.isEmpty()) return
        val category = _selectedCategory.value.orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            targets.forEach { repository.removeStation(it) }
            loadTracksInternal(category)
        }
    }

    fun consumeCheckResult() {
        _checkResult.value = null
    }

    fun consumeImportResult() {
        _importResult.value = null
    }

    fun consumeNetworkResult() {
        _networkResult.value = null
    }

    fun consumeNasResult() {
        _nasResult.value = null
    }

    fun consumeCategoryAdded() {
        _categoryAdded.value = null
    }

    private fun loadTracks(category: String) {
        _loading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            loadTracksInternal(category)
        }
    }

    private fun loadTracksInternal(category: String) {
        val start = SystemClock.elapsedRealtime()
        val result = repository.getLocalTracks(category)
        LogUtil.i(
            TAG,
            "loadTracks category=$category count=${result.size} " +
                "elapsed=${SystemClock.elapsedRealtime() - start}ms"
        )
        _tracks.postValue(result)
        _loading.postValue(false)
    }

    companion object {
        private const val TAG = "LocalViewModel"
    }
}
