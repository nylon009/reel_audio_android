package com.ron.reelaudio.data.remote

import android.content.res.Resources
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.model.InitResult
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.ProvinceUtil
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fetches the radio catalogue for a country/region from radio-browser and stores it locally.
 *
 * Import flow:
 * 1. resolve the country (explicit selection or the device region),
 * 2. query the country's states/provinces and import each province under its own category,
 * 3. query the country-wide list, move stations that have a state into that state category,
 * 4. group stations whose state is empty under the country-wide category.
 */
class ChannelInitializer(
    private val api: RadioBrowserApi,
    private val repository: StationRepository
) {
    fun initialize(onProgress: (String) -> Unit): InitResult =
        initialize(null, onProgress)

    fun initialize(countryCode: String?, onProgress: (String) -> Unit): InitResult {
        return try {
            onProgress("正在识别国家/地区...")
            val explicitCode = countryCode
                ?.trim()
                ?.uppercase(Locale.US)
                ?.takeIf { it.length == 2 }
            val locale = systemLocale()
            val targetCode = explicitCode
                ?: locale.country.orEmpty().trim().uppercase(Locale.US)
            if (targetCode.length != 2) {
                return InitResult(ok = false, error = "无法识别国家/地区")
            }

            onProgress("正在查找对应的国家/地区...")
            val countries = runCatching { api.fetchCountries() }.getOrElse {
                LogUtil.w(TAG, "fetchCountries failed", it)
                emptyList()
            }
            val matched = countries.firstOrNull {
                it.code.equals(targetCode, ignoreCase = true)
            }
            val countryName = matched?.name?.takeIf { it.isNotBlank() }
                ?: localeCountryName(targetCode).ifBlank { targetCode }

            onProgress("正在获取 $countryName 的省份列表...")
            val apiStates = runCatching { api.fetchStates(targetCode) }.getOrElse {
                LogUtil.w(TAG, "fetchStates failed: $targetCode", it)
                emptyList()
            }
            // radio-browser's state endpoint is unreliable for some countries. China has a
            // canonical province list, while Hong Kong/Macau are city-level regions.
            val stateNames = when (targetCode) {
                "CN" -> ProvinceUtil.fallbackStates
                "HK", "MO" -> emptyList()
                else -> apiStates
            }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .filterNot { isBlacklistedState(it) }
                .distinctBy { it.lowercase(Locale.US) }
            val useStateCategories = stateNames.isNotEmpty()

            val collected = Collections.synchronizedMap(
                mutableMapOf<String, Pair<RadioStation, String>>()
            )

            if (targetCode == "CN") {
                onProgress("正在搜索中央台...")
                listOf("CCTV", "CNR").forEach { name ->
                    runCatching { api.searchByNameAndCountry(name, targetCode) }
                        .getOrElse {
                            LogUtil.w(TAG, "CCTV/CNR search failed: $name", it)
                            emptyList()
                        }
                        .forEach { station ->
                            if (station.stationuuid.isNotBlank()) {
                                collected.putIfAbsent(
                                    station.stationuuid,
                                    station to ProvinceUtil.CHINA_CENTRAL
                                )
                            }
                        }
                }

                onProgress("正在获取香港/澳门电台...")
                listOf("HK" to "Hong Kong", "MO" to "Macau").forEach { (code, tag) ->
                    runCatching { api.searchByCountry(code) }
                        .getOrElse {
                            LogUtil.w(TAG, "special region search failed: $code", it)
                            emptyList()
                        }
                        .forEach { station ->
                            if (station.stationuuid.isNotBlank()) {
                                collected.putIfAbsent(station.stationuuid, station to tag)
                            }
                        }
                }
            }

            if (useStateCategories) {
                onProgress("正在获取各省电台...")
                val done = AtomicInteger(0)
                val pool = Executors.newFixedThreadPool(MAX_WORKERS)
                stateNames.forEach { state ->
                    pool.execute {
                        try {
                            val stations = api.searchByState(targetCode, state)
                            val tag = categoryTag(targetCode, state)
                            stations.forEach { station ->
                                if (station.stationuuid.isNotBlank()) {
                                    collected.putIfAbsent(station.stationuuid, station to tag)
                                }
                            }
                        } catch (e: Exception) {
                            LogUtil.w(TAG, "state fetch failed: $state", e)
                        }
                        val current = done.incrementAndGet()
                        onProgress("已完成 $state $current/${stateNames.size}")
                    }
                }
                pool.shutdown()
                if (!pool.awaitTermination(10, TimeUnit.MINUTES)) {
                    pool.shutdownNow()
                }
            }

            onProgress("正在获取 $countryName 全部电台...")
            val countryStations = runCatching { api.searchByCountry(targetCode) }
                .getOrElse {
                    LogUtil.w(TAG, "country fetch failed: $targetCode", it)
                    emptyList()
                }
            // Always merge the country-wide list. Stations already found by a province query keep
            // that category; the rest are grouped by their state field below. This also covers
            // provinces whose dedicated query returned nothing.
            countryStations.forEach { station ->
                if (station.stationuuid.isBlank()) return@forEach
                collected.putIfAbsent(station.stationuuid, station to countryName)
            }

            if (collected.isEmpty()) {
                return InitResult(ok = false, error = "未获取到任何 $countryName 电台数据")
            }

            onProgress("正在过滤并去重...")
            val categorized = collected.values
                .map { (station, tag) ->
                    station to ChannelCategoryResolver.resolve(
                        targetCode,
                        station,
                        tag,
                        countryName,
                        stateNames
                    )
                }
            // Stations with a state always go to that state/province category. Only stations
            // whose state is empty (or cannot be resolved) fall back to the country-wide
            // category, regardless of whether other province categories exist.
            val filtered = categorized
                .filter { (station, _) -> isAcceptable(station) }
                .groupBy { (station, tag) -> "$tag|${station.name.trim()}" }
                .map { (_, group) -> group.maxByOrNull { (station, _) -> station.clickcount }!! }
                .map { (station, tag) ->
                    station.apply {
                        mytag = tag
                        source = 0
                        isFavorite = 0
                        playable = 1
                    }
                }

            onProgress("正在保存到数据库...")
            val saved = repository.saveStations(filtered)
            onProgress("完成")
            InitResult(ok = true, count = saved)
        } catch (e: Exception) {
            LogUtil.e(TAG, "initialize failed", e)
            InitResult(ok = false, error = e.message ?: "未知错误")
        }
    }

    private fun systemLocale(): Locale {
        val locales = Resources.getSystem().configuration.locales
        val system = if (locales.isEmpty) Locale.getDefault() else locales[0]
        return if (system.country.isNotBlank()) system else Locale.getDefault()
    }

    private fun localeCountryName(code: String): String = runCatching {
        Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)
    }.getOrDefault("")

    private fun categoryTag(countryCode: String, target: String): String {
        return if (countryCode == "CN") {
            ProvinceUtil.canonicalState(target) ?: target
        } else {
            target
        }
    }

    private fun isBlacklistedState(state: String): Boolean =
        BLACKLISTED_STATES.any { it.equals(state, ignoreCase = true) }

    private fun isAcceptable(station: RadioStation): Boolean {
        if (station.name.isBlank()) return false
        if (station.name.startsWith("http", ignoreCase = true)) return false
        return BAD_KEYWORDS.none { station.name.contains(it) }
    }

    companion object {
        private const val TAG = "ChannelInitializer"
        private const val MAX_WORKERS = 3
        private val BAD_KEYWORDS = listOf("恐怖", "停播")
        private val BLACKLISTED_STATES = setOf("Taiwan", "Formosa")
    }
}
