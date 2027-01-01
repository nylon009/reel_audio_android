package com.ron.reelaudio

import android.app.Application
import android.content.Context
import com.ron.reelaudio.data.cache.NasCacheManager
import com.ron.reelaudio.data.prefs.AppPreferences
import com.ron.reelaudio.data.prefs.NasRepository
import com.ron.reelaudio.data.remote.ChannelInitializer
import com.ron.reelaudio.data.remote.RadioBrowserApi
import com.ron.reelaudio.data.repository.StationRepository
import com.ron.reelaudio.domain.check.AudioLinkChecker
import com.ron.reelaudio.domain.check.ValidityCheckManager

object AppGraph {
    private var initialized = false
    lateinit var context: Context
        private set
    lateinit var preferences: AppPreferences
        private set
    lateinit var stationRepository: StationRepository
        private set
    lateinit var nasRepository: NasRepository
        private set
    lateinit var radioBrowserApi: RadioBrowserApi
        private set
    lateinit var channelInitializer: ChannelInitializer
        private set
    lateinit var audioLinkChecker: AudioLinkChecker
        private set
    lateinit var validityCheckManager: ValidityCheckManager
        private set

    fun init(application: Application) {
        if (initialized) return
        initialized = true
        context = application.applicationContext
        preferences = AppPreferences(context)
        stationRepository = StationRepository(context)
        nasRepository = NasRepository(context)
        radioBrowserApi = RadioBrowserApi()
        channelInitializer = ChannelInitializer(radioBrowserApi, stationRepository)
        audioLinkChecker = AudioLinkChecker(context)
        validityCheckManager = ValidityCheckManager(audioLinkChecker, stationRepository)
        NasCacheManager.getInstance().init(context)
    }
}

class ReelAudioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        AppGraph.init(this)
    }

    companion object {
        lateinit var instance: ReelAudioApp
            private set
    }
}
