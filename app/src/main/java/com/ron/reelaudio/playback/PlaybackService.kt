package com.ron.reelaudio.playback

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ron.reelaudio.domain.playback.PlaybackEngine
import com.ron.reelaudio.util.LogUtil

/**
 * Hosts the MediaSession so playback and the system media notification survive in background.
 */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val engine = PlaybackEngine.getInstance()
        engine.initialize(this)
        mediaSession = engine.mediaSession()
        // The session is created by the engine (possibly before this service starts), so it
        // is not registered with MediaSessionService automatically. Without this the service
        // never owns the session and no media notification is shown.
        mediaSession?.let { session ->
            if (!isSessionAdded(session)) addSession(session)
        }
        LogUtil.i(TAG, "service created, session=${mediaSession != null}")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession = null
        PlaybackEngine.getInstance().release()
        LogUtil.i(TAG, "service destroyed")
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
    }
}
