package com.ron.reelaudio.domain.check

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.data.cache.NasCacheManager
import com.ron.reelaudio.data.webdav.WebDavClient
import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.UrlUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Checks whether audio sources can actually be played. Each source is prepared with a
 * muted, standalone ExoPlayer so remote streams and local files are tested the same way.
 * Results are delivered one by one, in completion order, on the caller's coroutine context.
 */
class AudioLinkChecker(context: Context) {
    private val appContext = context.applicationContext
    // Shared across all check tasks so concurrent background checks also stay bounded.
    private val semaphore = Semaphore(MAX_CONCURRENT)
    // Validation players live on a dedicated looper so checking never creates, prepares or
    // releases ExoPlayer instances on the UI thread.
    private val playerThread: HandlerThread by lazy {
        HandlerThread("AudioLinkChecker").apply { start() }
    }
    private val playerDispatcher by lazy {
        Handler(playerThread.looper).asCoroutineDispatcher()
    }

    suspend fun checkAll(
        stations: List<RadioStation>,
        onResult: suspend (RadioStation, Boolean) -> Unit
    ) = coroutineScope {
        if (stations.isEmpty()) return@coroutineScope
        val results = Channel<Pair<RadioStation, Boolean>>(Channel.UNLIMITED)
        val jobs = stations.map { station ->
            launch(Dispatchers.IO) {
                val ok = semaphore.withPermit {
                    try {
                        checkStation(station)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LogUtil.w(TAG, "check failed uuid=${station.stationuuid}", e)
                        false
                    }
                }
                results.send(station to ok)
            }
        }
        launch {
            jobs.joinAll()
            results.close()
        }
        for ((station, ok) in results) {
            onResult(station, ok)
        }
    }

    suspend fun checkStation(station: RadioStation): Boolean {
        val raw = station.playUri.trim()
        if (raw.isEmpty()) return false
        return when {
            raw.startsWith("nas://", ignoreCase = true) -> {
                val local = prepareNas(station, raw) ?: return false
                val ok = checkWithPlayer(Uri.fromFile(File(local)))
                if (!ok) NasCacheManager.getInstance().removeByUuid(station.stationuuid)
                ok
            }
            else -> checkWithPlayer(toUri(raw))
        }
    }

    private fun toUri(url: String): Uri = when {
        url.startsWith("http://", true) || url.startsWith("https://", true) -> Uri.parse(url)
        url.startsWith("content://", true) || url.startsWith("file://", true) -> Uri.parse(url)
        url.startsWith("/") -> Uri.fromFile(File(url))
        else -> Uri.parse(url)
    }

    private suspend fun prepareNas(station: RadioStation, url: String): String? =
        withContext(Dispatchers.IO) {
            val rest = url.substring("nas://".length)
            if (rest.length <= 36) return@withContext null
            val nasId = rest.substring(0, 36)
            val remotePath = rest.substring(36)
            val config = runCatching { AppGraph.nasRepository.find(nasId) }.getOrNull()
                ?: return@withContext null
            val cache = NasCacheManager.getInstance()
            val ext = UrlUtil.extensionOf(remotePath)
            cache.getCachedPath(station.stationuuid, ext)?.let { return@withContext it }
            val destination = cache.cachePathFor(station.stationuuid, ext)
            try {
                WebDavClient(config).downloadFile(remotePath, destination)
                cache.onDownloaded(destination)
                destination
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.w(TAG, "nas check download failed path=$remotePath", e)
                null
            }
        }

    private suspend fun checkWithPlayer(uri: Uri): Boolean = withContext(playerDispatcher) {
        val player = ExoPlayer.Builder(appContext)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false
            )
            .build()
        player.volume = 0f
        val result = CompletableDeferred<Boolean>()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> result.complete(true)
                    Player.STATE_ENDED -> result.complete(true)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                result.complete(false)
            }
        }
        player.addListener(listener)
        try {
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
            withTimeoutOrNull(TIMEOUT_MS) { result.await() } ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogUtil.w(TAG, "check player failed uri=$uri", e)
            false
        } finally {
            player.removeListener(listener)
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val TAG = "AudioLinkChecker"
        private const val MAX_CONCURRENT = 2
        private const val TIMEOUT_MS = 15_000L
    }
}
