package com.ron.reelaudio.ui.search

import android.content.res.Resources
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ron.reelaudio.data.remote.ChannelInitializer
import com.ron.reelaudio.data.remote.RadioBrowserApi
import com.ron.reelaudio.domain.model.InitResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

data class CountryOption(
    val code: String,
    val name: String,
    val label: String
)

class SearchViewModel(
    private val api: RadioBrowserApi,
    private val initializer: ChannelInitializer
) : ViewModel() {
    private val _countries = MutableLiveData<List<CountryOption>>(emptyList())
    val countries: LiveData<List<CountryOption>> = _countries

    private val _selectedCountryIndex = MutableLiveData(-1)
    val selectedCountryIndex: LiveData<Int> = _selectedCountryIndex

    private val _countriesLoading = MutableLiveData(false)
    val countriesLoading: LiveData<Boolean> = _countriesLoading

    private val _initializing = MutableLiveData(false)
    val initializing: LiveData<Boolean> = _initializing

    private val _initProgress = MutableLiveData<String?>(null)
    val initProgress: LiveData<String?> = _initProgress

    private val _initResult = MutableLiveData<InitResult?>(null)
    val initResult: LiveData<InitResult?> = _initResult

    private var countriesLoaded = false

    fun loadCountries(force: Boolean = false) {
        if (_countriesLoading.value == true) return
        if (countriesLoaded && !force) return
        _countriesLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val systemCode = readSystemCountry()
            val apiCountries = runCatching { api.fetchCountries() }.getOrElse { emptyList() }
            val options = mutableListOf<CountryOption>()

            if (systemCode != null) {
                val matched = apiCountries.firstOrNull {
                    it.code.equals(systemCode, ignoreCase = true)
                }
                val fallbackName = matched?.name
                    ?.takeIf { it.isNotBlank() }
                    ?: englishCountryName(systemCode).ifBlank { systemCode }
                options.add(
                    CountryOption(
                        code = systemCode,
                        name = fallbackName,
                        label = localizedCountryName(systemCode, fallbackName)
                    )
                )
            }

            apiCountries
                .asSequence()
                .filter { it.code.length == 2 }
                .filterNot { systemCode != null && it.code.equals(systemCode, ignoreCase = true) }
                .distinctBy { it.code.uppercase(Locale.US) }
                .map {
                    CountryOption(
                        code = it.code.uppercase(Locale.US),
                        name = it.name,
                        label = localizedCountryName(it.code, it.name)
                    )
                }
                // Collator for zh-CN orders Han characters by Hanyu Pinyin, while
                // Latin-script names stay in normal alphabetical order.
                .sortedWith(compareBy(Collator.getInstance(Locale.CHINA)) { it.label })
                .forEach { options.add(it) }

            countriesLoaded = apiCountries.isNotEmpty()
            _countries.postValue(options)
            _selectedCountryIndex.postValue(if (options.isEmpty()) -1 else 0)
            _countriesLoading.postValue(false)
        }
    }

    fun selectCountry(index: Int) {
        if (index in _countries.value.orEmpty().indices) {
            _selectedCountryIndex.value = index
        }
    }

    fun initializeChannels(countryCode: String) {
        if (_initializing.value == true) return
        _initializing.value = true
        _initProgress.value = "正在识别国家/地区..."
        viewModelScope.launch(Dispatchers.IO) {
            val result = initializer.initialize(countryCode) { message ->
                _initProgress.postValue(message)
            }
            _initResult.postValue(result)
            _initializing.postValue(false)
        }
    }

    fun consumeInitResult() {
        _initResult.value = null
    }

    private fun readSystemCountry(): String? {
        val locales = Resources.getSystem().configuration.locales
        val locale = if (locales.isEmpty) Locale.getDefault() else locales[0]
        return locale.country
            .orEmpty()
            .trim()
            .uppercase(Locale.US)
            .takeIf { it.length == 2 }
    }

    private fun englishCountryName(code: String): String = runCatching {
        Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)
    }.getOrDefault("")

    private fun localizedCountryName(code: String, fallback: String): String = runCatching {
        Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault())
    }.getOrDefault("").ifBlank { fallback }
}
