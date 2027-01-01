package com.ron.reelaudio.domain.model

data class WebDavEntry(
    var name: String = "",
    var isDirectory: Boolean = false,
    var size: Long = 0,
    var href: String = ""
)

data class AudioMetadata(
    var title: String = "",
    var artist: String = "",
    var album: String = "",
    var mimeType: String = "",
    var coverUri: String = ""
)

data class ImportResult(
    var added: Int = 0,
    var skipped: Int = 0
)

data class InitResult(
    val ok: Boolean = false,
    val count: Int = 0,
    val error: String = ""
)

data class PlaybackState(
    val currentUuid: String = "",
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val playlistIndex: Int = -1,
    val playlistLength: Int = 0,
    val errorMessage: String? = null
)
