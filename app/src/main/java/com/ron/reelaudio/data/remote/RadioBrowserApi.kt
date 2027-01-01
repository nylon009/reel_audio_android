package com.ron.reelaudio.data.remote

import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class RadioBrowserCountry(
    val name: String,
    val code: String,
    val stationCount: Int
)

class RadioBrowserApi(private val baseUrl: String = DEFAULT_BASE_URL) {

    fun searchStations(
        query: StationSearchQuery,
        limit: Int = 500
    ): List<RadioStation> {
        if (query.isEmpty()) return emptyList()
        val params = mutableMapOf(
            "order" to "clickcount",
            "reverse" to "true",
            "limit" to limit.toString(),
            "hidebroken" to "true"
        )
        query.name.trim().takeIf { it.isNotEmpty() }?.let { params["name"] = it }
        query.country.trim().takeIf { it.isNotEmpty() }?.let { value ->
            val code = resolveCountryCode(value)
            if (code != null) {
                params["countrycode"] = code
            } else {
                params["country"] = value
            }
        }
        // radio-browser stores language and tag values in lowercase.
        query.language.trim().takeIf { it.isNotEmpty() }?.let {
            params["language"] = resolveLanguage(it)
        }
        query.tag.trim().takeIf { it.isNotEmpty() }?.let {
            params["tag"] = it.lowercase(Locale.ROOT)
        }
        return getStations("/json/stations/search", params)
    }

    /**
     * Accepts an ISO code ("CN"), an English country name ("China") or a localized name
     * ("中国") and resolves it to an ISO country code when possible.
     */
    internal fun resolveCountryCode(value: String): String? {
        if (value.length == 2 && value.all { it in 'A'..'Z' || it in 'a'..'z' }) {
            return value.uppercase(Locale.US)
        }
        return Locale.getISOCountries().firstOrNull { code ->
            val locale = Locale.Builder().setRegion(code).build()
            matchesCountryName(locale.getDisplayCountry(Locale.getDefault()), value) ||
                matchesCountryName(locale.getDisplayCountry(Locale.ENGLISH), value)
        }
    }

    private fun matchesCountryName(displayName: String, value: String): Boolean =
        displayName.equals(value, ignoreCase = true) ||
            displayName.startsWith("$value ", ignoreCase = true)

    /**
     * radio-browser expects the English language name (for example "chinese"). Accept a
     * language code or a localized name as well.
     */
    internal fun resolveLanguage(value: String): String {
        val normalized = value.trim()
        val code = Locale.getISOLanguages().firstOrNull { code ->
            if (code.equals(normalized, ignoreCase = true)) return@firstOrNull true
            runCatching {
                val locale = Locale.Builder().setLanguage(code).build()
                locale.getDisplayLanguage(Locale.getDefault())
                    .equals(normalized, ignoreCase = true) ||
                    locale.getDisplayLanguage(Locale.ENGLISH)
                        .equals(normalized, ignoreCase = true)
            }.getOrDefault(false)
        }
        if (code == null) return normalized.lowercase(Locale.ROOT)
        return runCatching {
            Locale.Builder().setLanguage(code).build()
                .getDisplayLanguage(Locale.ENGLISH)
                .lowercase(Locale.ROOT)
        }.getOrDefault(normalized.lowercase(Locale.ROOT))
    }

    fun fetchPopularStations(limit: Int = 500): List<RadioStation> {
        val params = mutableMapOf(
            "order" to "votes",
            "reverse" to "true",
            "limit" to limit.toString(),
            "hidebroken" to "true"
        )
        return getStations("/json/stations/search", params)
    }

    fun searchByNameAndCountry(name: String, countryCode: String, limit: Int = 500): List<RadioStation> {
        val params = mutableMapOf(
            "name" to name,
            "countrycode" to countryCode,
            "limit" to limit.toString(),
            "hidebroken" to "true"
        )
        return getStations("/json/stations/search", params)
    }

    fun searchByState(countryCode: String, state: String, limit: Int = 500): List<RadioStation> {
        val params = mutableMapOf(
            "countrycode" to countryCode,
            "state" to state,
            "limit" to limit.toString(),
            "hidebroken" to "true",
            "order" to "clickcount",
            "reverse" to "true"
        )
        return getStations("/json/stations/search", params)
    }

    fun searchByCountry(countryCode: String, limit: Int = 500): List<RadioStation> {
        val params = mutableMapOf(
            "countrycode" to countryCode,
            "limit" to limit.toString(),
            "hidebroken" to "true",
            "order" to "clickcount",
            "reverse" to "true"
        )
        return getStations("/json/stations/search", params)
    }

    fun fetchCountries(): List<RadioBrowserCountry> {
        val array = getJsonArray("/json/countries")
        val result = mutableListOf<RadioBrowserCountry>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            val code = item.optString("iso_3166_1").trim()
            if (name.isNotBlank() && code.isNotBlank()) {
                result.add(RadioBrowserCountry(name, code, item.optInt("stationcount")))
            }
        }
        return result
    }

    fun fetchStates(countryCode: String = "CN"): List<String> {
        val array = getJsonArray("/json/states/$countryCode")
        val result = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val count = item.optInt("stationcount")
            if (name.isNotBlank() && count > 0 && name !in BLACKLISTED_STATES) result.add(name)
        }
        return result
    }

    fun testUrlAccessible(url: String): Boolean {
        if (url.isBlank()) return false
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return true
        for (method in listOf("HEAD", "GET")) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 5000
                    readTimeout = 5000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                val code = connection.responseCode
                if (code < 500) return true
            } catch (_: Exception) {
            } finally {
                connection?.disconnect()
            }
        }
        return false
    }

    private fun getStations(path: String, params: Map<String, String>): List<RadioStation> {
        val array = getJsonArray(path, params)
        val result = mutableListOf<RadioStation>()
        for (i in 0 until array.length()) {
            val station = array.optJSONObject(i)?.let { RadioStation.fromJson(it) } ?: continue
            // Channels without a name must never be shown or saved locally.
            if (station.name.isBlank() || station.stationuuid.isBlank()) continue
            station.name = station.name.trim()
            result.add(station)
        }
        return result
    }

    private fun getJsonArray(path: String, params: Map<String, String> = emptyMap()): JSONArray {
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val url = baseUrl.trimEnd('/') + path + if (query.isBlank()) "" else "?$query"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code != 200) {
                val message = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                LogUtil.w(TAG, "GET $url -> $code $message")
                throw IllegalStateException("HTTP $code")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONArray(body)
        } finally {
            connection?.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val TAG = "RadioBrowserApi"
        private const val USER_AGENT = "ReelAudio/1.0"
        const val DEFAULT_BASE_URL = "https://de1.api.radio-browser.info"
        private val BLACKLISTED_STATES = setOf("Taiwan", "Formosa")
    }
}
