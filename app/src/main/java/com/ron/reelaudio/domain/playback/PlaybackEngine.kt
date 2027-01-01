package com.ron.reelaudio.domain.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.MainActivity
import com.ron.reelaudio.data.cache.NasCacheManager
import com.ron.reelaudio.data.metadata.AudioMetadataExtractor
import com.ron.reelaudio.data.webdav.WebDavClient
import com.ron.reelaudio.domain.model.PlayOrder
import com.ron.reelaudio.domain.model.PlaybackState
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.playback.PlaybackService
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.UrlUtil
import java.io.File
import java.util.concurrent.Executors

/**
 * Owns the ExoPlayer instance and the playback queue. The MediaSessionService hosts the
 * session so playback continues in the background. UI layers observe [state].
 */
class PlaybackEngine private constructor() {
    private var context: Context? = null
    private var player: ExoPlayer? = null
    private var sessionPlayer: ForwardingPlayer? = null
    private var session: MediaSession? = null
    private var initialized = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val _state = MutableLiveData(PlaybackState())
    val state: LiveData<PlaybackState> = _state

    private var queue: List<RadioStation> = emptyList()
    private var browseList: List<RadioStation> = emptyList()
    private var currentIndex = -1
    private var currentStation: RadioStation? = null
    private var preparing = false
    private var pendingError: String? = null
    private var positionLoopRunning = false

    fun initialize(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        this.context = appContext
        val exoPlayer = ExoPlayer.Builder(appContext)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        exoPlayer.addListener(playerListener)
        player = exoPlayer

        val launchIntent = Intent(appContext, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // The queue lives in the engine, not in ExoPlayer's playlist. Advertise the
        // engine's previous/next capabilities so the media notification shows those
        // buttons and routes them to the engine.
        val forwardingPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                val hasNext = canNext()
                val hasPrevious = canPrevious()
                val builder = super.getAvailableCommands().buildUpon()
                builder.removeIf(Player.COMMAND_SEEK_TO_NEXT, !hasNext)
                builder.removeIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, !hasNext)
                builder.removeIf(Player.COMMAND_SEEK_TO_PREVIOUS, !hasPrevious)
                builder.removeIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, !hasPrevious)
                if (hasNext) {
                    builder.add(Player.COMMAND_SEEK_TO_NEXT)
                    builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                }
                if (hasPrevious) {
                    builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                }
                return builder.build()
            }

            override fun play() {
                val exo = player
                // After an error the player is stopped (IDLE). A tap on the notification's
                // play button should retry the current station instead of doing nothing.
                if (exo != null && exo.mediaItemCount > 0 && exo.playbackState == Player.STATE_IDLE) {
                    currentStation?.let { playStation(it) } ?: super.play()
                } else {
                    super.play()
                }
            }

            override fun seekToNext() {
                next()
            }

            override fun seekToNextMediaItem() {
                next()
            }

            override fun seekToPrevious() {
                previous()
            }

            override fun seekToPreviousMediaItem() {
                previous()
            }
        }
        sessionPlayer = forwardingPlayer
        session = MediaSession.Builder(appContext, forwardingPlayer)
            .setSessionActivity(pendingIntent)
            .setCallback(sessionCallback)
            .build()
        initialized = true
        LogUtil.i(TAG, "PlaybackEngine initialized")
    }

    fun mediaSession(): MediaSession? = session

    fun setQueue(stations: List<RadioStation>) {
        queue = stations.distinctBy { it.stationuuid }
        currentIndex = currentStation?.let { current -> queue.indexOfFirst { it.stationuuid == current.stationuuid } } ?: -1
        publish()
    }

    /**
     * Lists push their currently visible items so the detail page and media controls can navigate
     * the list even before playback starts. While something from another list is playing, keep
     * that playback queue; otherwise adopt the visible list (mirrors the HarmonyOS implementation).
     */
    fun setBrowseList(stations: List<RadioStation>) {
        val distinct = stations.distinctBy { it.stationuuid }
        browseList = distinct
        val current = currentStation
        val currentInBrowse = current != null &&
            distinct.any { it.stationuuid == current.stationuuid }
        val currentInQueue = current != null &&
            queue.any { it.stationuuid == current.stationuuid }
        if (current == null || currentInBrowse || !currentInQueue) {
            setQueue(distinct)
            LogUtil.i(TAG, "adopt browse list size=${distinct.size}")
        }
    }

    /**
     * Plays the station the user tapped from a list screen. The configured [PlayOrder] controls
     * how playback advances afterwards (sequential order or random selection on next), while the
     * tapped item itself always starts playing so its playing state is reflected in the list.
     */
    fun playFromList(stations: List<RadioStation>, clicked: RadioStation) {
        initialize(AppGraph.context)
        browseList = stations.distinctBy { it.stationuuid }
        setQueue(browseList)
        LogUtil.i(TAG, "playFromList uuid=${clicked.stationuuid} name=${clicked.name}")
        toggle(clicked)
    }

    fun syncPlaylistIndex(uuid: String) {
        val index = queue.indexOfFirst { it.stationuuid == uuid }
        if (index >= 0) {
            currentIndex = index
            publish()
        }
    }

    fun playlistIndexOf(uuid: String): Int =
        queue.indexOfFirst { it.stationuuid == uuid }

    fun canGoPrevious(uuid: String): Boolean = canGoPreviousAt(playlistIndexOf(uuid))

    fun canGoNext(uuid: String): Boolean = canGoNextAt(playlistIndexOf(uuid))

    /**
     * Finds a station already loaded in the playback queue. Database lookups are intentionally
     * excluded so callers can never accidentally block the main thread; query the repository
     * from a background dispatcher instead.
     */
    fun getStation(uuid: String): RadioStation? =
        currentStation?.takeIf { it.stationuuid == uuid }
            ?: queue.firstOrNull { it.stationuuid == uuid }

    fun toggle(station: RadioStation) {
        initialize(AppGraph.context)
        // Ignore repeated taps while the same station is still connecting.
        if (preparing && currentStation?.stationuuid == station.stationuuid) return
        if (currentStation?.stationuuid == station.stationuuid) {
            val exo = player ?: return
            if (exo.isPlaying) {
                exo.pause()
            } else if (exo.mediaItemCount > 0 && exo.playbackState != Player.STATE_IDLE) {
                exo.play()
            } else {
                playStation(station)
            }
            publish()
            return
        }
        if (queue.none { it.stationuuid == station.stationuuid } &&
            browseList.any { it.stationuuid == station.stationuuid }
        ) {
            setQueue(browseList)
        }
        playStation(station)
    }

    fun playStation(station: RadioStation) {
        initialize(AppGraph.context)
        station.playFailed = false
        currentStation = station
        currentIndex = queue.indexOfFirst { it.stationuuid == station.stationuuid }
        pendingError = null
        // Publish the waiting state immediately so the UI can gray out the button
        // while the stream is connecting. It is cleared on ready or on error.
        preparing = true
        publish()
        ensureService()
        val url = station.playUri
        if (url.isBlank()) {
            handleError(station, "音频地址为空")
            return
        }
        if (station.isNas) {
            prepareNas(station, url)
        } else {
            startPlayback(station, url)
        }
    }

    fun next() {
        if (queue.isEmpty()) return
        if (isRandomOrder()) {
            playRandomFromQueue()
            return
        }
        var index = currentIndex
        while (index + 1 < queue.size) {
            index++
            val candidate = queue[index]
            if (!isPlayableCandidate(candidate)) continue
            currentIndex = index
            playStation(candidate)
            return
        }
        publish()
    }

    fun previous() {
        if (queue.isEmpty()) return
        if (isRandomOrder()) {
            playRandomFromQueue()
            return
        }
        var index = currentIndex
        while (index - 1 >= 0) {
            index--
            val candidate = queue[index]
            if (!isPlayableCandidate(candidate)) continue
            currentIndex = index
            playStation(candidate)
            return
        }
        publish()
    }

    private fun playRandomFromQueue() {
        val currentUuid = currentStation?.stationuuid
        val candidates = queue.indices.filter { index ->
            index != currentIndex &&
                queue[index].stationuuid != currentUuid &&
                isPlayableCandidate(queue[index])
        }
        if (candidates.isEmpty()) {
            publish()
            return
        }
        val index = candidates.random()
        currentIndex = index
        playStation(queue[index])
    }

    private fun isRandomOrder(): Boolean =
        AppGraph.preferences.playOrder == PlayOrder.RANDOM

    private fun isPlayableCandidate(station: RadioStation): Boolean =
        !station.isRadio || station.playable != 0

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        if (exo.duration > 0) {
            exo.seekTo(positionMs.coerceIn(0, exo.duration))
            publish()
        }
    }

    fun consumeError(): String? {
        val message = pendingError ?: return null
        pendingError = null
        publish()
        return message
    }

    fun release() {
        positionLoopRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            session?.release()
        } catch (_: Exception) {
        }
        session = null
        sessionPlayer = null
        player?.release()
        player = null
        currentStation = null
        queue = emptyList()
        currentIndex = -1
        preparing = false
        initialized = false
        _state.value = PlaybackState()
        LogUtil.i(TAG, "PlaybackEngine released")
    }

    private fun ensureService() {
        val appContext = context ?: return
        try {
            appContext.startService(Intent(appContext, PlaybackService::class.java))
        } catch (e: Exception) {
            LogUtil.e(TAG, "start playback service failed", e)
        }
    }

    private fun startPlayback(station: RadioStation, url: String) {
        val exo = player ?: return
        val uri = if (url.startsWith("/")) Uri.fromFile(File(url)) else Uri.parse(url)
        val metadata = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist(station.artist)
            .setAlbumTitle(station.album)
            .apply {
                val artwork = station.favicon
                if (artwork.isNotBlank()) setArtworkUri(Uri.parse(artwork))
            }
            .build()
        val item = MediaItem.Builder()
            .setMediaId(station.stationuuid)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
        pendingError = null
        currentStation = station
        exo.setMediaItem(item)
        exo.prepare()
        exo.playWhenReady = true
        publish()
        startPositionLoop()
        LogUtil.i(TAG, "startPlayback ${station.name} -> $url")
    }

    private fun prepareNas(station: RadioStation, nasUrl: String) {
        val appContext = context ?: return
        val info = parseNasUrl(nasUrl)
        if (info == null) {
            handleError(station, "NAS 地址无效")
            return
        }
        val cache = NasCacheManager.getInstance()
        val ext = UrlUtil.extensionOf(info.second)
        ioExecutor.execute {
            try {
                val config = AppGraph.nasRepository.find(info.first)
                if (config == null) {
                    mainHandler.post { handleError(station, "未找到 NAS 配置") }
                    return@execute
                }
                var localPath = cache.getCachedPath(station.stationuuid, ext)
                if (localPath == null) {
                    val destination = cache.cachePathFor(station.stationuuid, ext)
                    WebDavClient(config).downloadFile(info.second, destination)
                    cache.onDownloaded(destination)
                    localPath = destination
                }
                ensureNasMetadata(appContext, station, localPath)
                val finalPath = localPath
                mainHandler.post { startPlayback(station, finalPath) }
            } catch (e: Exception) {
                LogUtil.e(TAG, "NAS playback prepare failed", e)
                mainHandler.post { handleError(station, "NAS 下载失败") }
            }
        }
    }

    private fun ensureNasMetadata(context: Context, station: RadioStation, localPath: String) {
        if (station.metaParsed == 1) return
        try {
            val uri = Uri.fromFile(File(localPath)).toString()
            val extractor = AudioMetadataExtractor()
            val metadata = extractor.extract(context, uri, station.stationuuid)
            extractor.applyToStation(station, metadata)
            station.metaParsed = 1
            AppGraph.stationRepository.saveStation(station)
            queue.find { it.stationuuid == station.stationuuid }?.let {
                it.name = station.name
                it.tags = station.tags
                it.country = station.country
                it.favicon = station.favicon
                it.metaParsed = 1
            }
        } catch (e: Exception) {
            LogUtil.w(TAG, "NAS metadata extraction failed", e)
        }
    }

    private fun parseNasUrl(url: String): Pair<String, String>? {
        val rest = url.removePrefix("nas://")
        if (rest.length <= 36) return null
        return rest.substring(0, 36) to rest.substring(36)
    }

    private fun handleError(station: RadioStation, reason: String) {
        LogUtil.e(TAG, "playback failed: ${station.name} ($reason)")
        val queued = queue.find { it.stationuuid == station.stationuuid }
        val nextFail = maxOf(station.failCount, queued?.failCount ?: 0) + 1
        station.playFailed = true
        station.failCount = nextFail
        if (station.isRadio) {
            station.playable = 0
        }
        queued?.let {
            it.playFailed = true
            it.failCount = nextFail
            if (station.isRadio) it.playable = 0
        }
        ioExecutor.execute {
            runCatching { AppGraph.stationRepository.setFailCount(station.stationuuid, nextFail) }
            if (station.isRadio) {
                runCatching { AppGraph.stationRepository.setPlayable(station.stationuuid, false) }
            }
        }
        preparing = false
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        pendingError = "${station.name} 暂时停止服务，请稍后重试"
        publish()
    }

    /** A successful playback proves the source works again, so clear its failure count. */
    private fun markPlaySuccess(station: RadioStation) {
        val queued = queue.find { it.stationuuid == station.stationuuid }
        val needsReset = station.failCount != 0 || station.playFailed || station.playable != 1 ||
            queued?.let { it.failCount != 0 || it.playFailed || it.playable != 1 } == true
        station.failCount = 0
        station.playFailed = false
        station.playable = 1
        queued?.let {
            it.failCount = 0
            it.playFailed = false
            it.playable = 1
        }
        if (!needsReset) return
        val uuid = station.stationuuid
        ioExecutor.execute {
            runCatching { AppGraph.stationRepository.setFailCount(uuid, 0) }
            runCatching { AppGraph.stationRepository.setPlayable(uuid, true) }
        }
    }

    private fun startPositionLoop() {
        if (positionLoopRunning) return
        positionLoopRunning = true
        mainHandler.post(positionRunnable)
    }

    private val positionRunnable = object : Runnable {
        override fun run() {
            if (!positionLoopRunning) return
            val exo = player ?: return
            publish()
            if (exo.isPlaying) {
                mainHandler.postDelayed(this, 500)
            } else {
                positionLoopRunning = false
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                preparing = false
                currentStation?.let { markPlaySuccess(it) }
                startPositionLoop()
            } else {
                positionLoopRunning = false
            }
            publish()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // Connecting is over once the player can render the stream.
            if (playbackState == Player.STATE_READY) {
                preparing = false
            }
            if (playbackState == Player.STATE_ENDED) {
                if (currentStation?.isLocalSource == true) {
                    next()
                    return
                }
            }
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            currentStation?.let { handleError(it, error.message ?: "未知错误") }
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            @Suppress("DEPRECATION")
            val keyEvent = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent
            when (keyEvent?.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    next()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    previous()
                    return true
                }
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    private fun publish() {
        val exo = player
        val station = currentStation
        val duration = exo?.duration?.takeIf { it > 0 } ?: 0L
        val position = exo?.currentPosition?.coerceAtLeast(0L) ?: 0L
        // A stream that is still buffering should also show the waiting spinner.
        val buffering = exo != null &&
            exo.playbackState == Player.STATE_BUFFERING &&
            exo.playWhenReady
        _state.value = PlaybackState(
            currentUuid = station?.stationuuid.orEmpty(),
            isPlaying = exo?.isPlaying == true,
            isPreparing = preparing || buffering,
            positionMs = position,
            durationMs = duration,
            canPrevious = canPrevious(),
            canNext = canNext(),
            playlistIndex = currentIndex,
            playlistLength = queue.size,
            errorMessage = pendingError
        )
    }

    private fun canPrevious(): Boolean = canGoPreviousAt(currentIndex)

    private fun canNext(): Boolean = canGoNextAt(currentIndex)

    private fun canGoPreviousAt(index: Int): Boolean {
        if (index < 0 || queue.isEmpty()) return false
        if (isRandomOrder()) {
            return queue.indices.any { i ->
                i != index && isPlayableCandidate(queue[i])
            }
        }
        return queue.indices.any { i ->
            i < index && isPlayableCandidate(queue[i])
        }
    }

    private fun canGoNextAt(index: Int): Boolean {
        if (index < 0 || queue.isEmpty()) return false
        if (isRandomOrder()) {
            return queue.indices.any { i ->
                i != index && isPlayableCandidate(queue[i])
            }
        }
        return queue.indices.any { i ->
            i > index && isPlayableCandidate(queue[i])
        }
    }

    companion object {
        private const val TAG = "PlaybackEngine"

        private val instance = PlaybackEngine()

        fun getInstance(): PlaybackEngine = instance
    }
}
