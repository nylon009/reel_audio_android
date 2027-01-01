package com.ron.reelaudio.domain.model

/**
 * Unified audio item used for radio stations, local files, network audio and NAS audio.
 * source: 0 = internet radio station, 1 = audio source (local / network / NAS).
 */
data class RadioStation(
    var stationuuid: String = "",
    var name: String = "",
    var url: String = "",
    var urlResolved: String = "",
    var homepage: String = "",
    var favicon: String = "",
    var tags: String = "",
    var country: String = "",
    var countrycode: String = "",
    var state: String = "",
    var language: String = "",
    var languagecodes: String = "",
    var votes: Int = 0,
    var codec: String = "",
    var bitrate: Int = 0,
    var hls: Int = 0,
    var lastcheckok: Int = 0,
    var clickcount: Int = 0,
    var clicktrend: Int = 0,
    var isFavorite: Int = 0,
    var mytag: String = "",
    var playable: Int = 1,
    var source: Int = 0,
    var metaParsed: Int = 0,
    var failCount: Int = 0
) {
    /** Runtime-only state; never persisted. */
    var playFailed: Boolean = false

    /** Copy with a new favorite state while preserving runtime-only state. */
    fun withFavorite(favorite: Boolean): RadioStation =
        copy(isFavorite = if (favorite) 1 else 0).also { it.playFailed = playFailed }

    val isRadio: Boolean get() = source == 0
    val isLocalSource: Boolean get() = source == 1
    /** A failed source can still be tapped to retry, but uses the error button style. */
    val isUnplayable: Boolean get() = failCount > 0 || playFailed || playable == 0
    val isNas: Boolean get() = url.startsWith("nas://", ignoreCase = true)
    val isHttp: Boolean
        get() {
            val u = (urlResolved.ifBlank { url }).lowercase()
            return u.startsWith("http://") || u.startsWith("https://")
        }

    val seekable: Boolean get() = source == 1 && !isHttp
    val playUri: String get() = urlResolved.ifBlank { url }
    val artist: String get() = tags
    val album: String get() = country

    fun sourceSymbol(): String = when {
        source != 1 -> ""
        isNas -> "\u2601"
        isHttp -> "\uD83C\uDF10"
        else -> "\uD83D\uDCC4"
    }

    companion object {
        fun fromJson(json: org.json.JSONObject): RadioStation = RadioStation(
            stationuuid = json.optString("stationuuid"),
            name = json.optString("name"),
            url = json.optString("url"),
            urlResolved = json.optString("url_resolved"),
            homepage = json.optString("homepage"),
            favicon = json.optString("favicon"),
            tags = json.optString("tags"),
            country = json.optString("country"),
            countrycode = json.optString("countrycode"),
            state = json.optString("state"),
            language = json.optString("language"),
            languagecodes = json.optString("languagecodes"),
            votes = json.optInt("votes"),
            codec = json.optString("codec"),
            bitrate = json.optInt("bitrate"),
            hls = json.optInt("hls"),
            lastcheckok = json.optInt("lastcheckok"),
            clickcount = json.optInt("clickcount"),
            clicktrend = json.optInt("clicktrend")
        )
    }
}
