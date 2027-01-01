package com.ron.reelaudio.util

import android.util.Log

object LogUtil {
    private const val DEFAULT_TAG = "ReelAudio"
    private const val ENABLED = true

    fun d(tag: String = DEFAULT_TAG, message: String) {
        if (ENABLED) Log.d(tag, message)
    }

    fun i(tag: String = DEFAULT_TAG, message: String) {
        if (ENABLED) Log.i(tag, message)
    }

    fun w(tag: String = DEFAULT_TAG, message: String, error: Throwable? = null) {
        if (ENABLED) Log.w(tag, message, error)
    }

    fun e(tag: String = DEFAULT_TAG, message: String, error: Throwable? = null) {
        if (ENABLED) Log.e(tag, message, error)
    }
}
