package com.ron.reelaudio.data.prefs

import android.content.Context
import com.ron.reelaudio.domain.model.PlayOrder

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var hasAgreed: Boolean
        get() = prefs.getBoolean(KEY_AGREED, false)
        set(value) = prefs.edit().putBoolean(KEY_AGREED, value).apply()

    var playOrder: PlayOrder
        get() = try {
            PlayOrder.valueOf(
                prefs.getString(KEY_PLAY_ORDER, PlayOrder.SEQUENTIAL.name)
                    ?: PlayOrder.SEQUENTIAL.name
            )
        } catch (_: Exception) {
            PlayOrder.SEQUENTIAL
        }
        set(value) = prefs.edit().putString(KEY_PLAY_ORDER, value.name).apply()

    fun resetAgreement() {
        prefs.edit().putBoolean(KEY_AGREED, false).apply()
    }

    companion object {
        private const val PREF_NAME = "reel_audio_settings"
        private const val KEY_AGREED = "user_agreed"
        private const val KEY_PLAY_ORDER = "play_order"
    }
}
