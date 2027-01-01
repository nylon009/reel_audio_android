package com.ron.reelaudio.data.prefs

import android.content.Context
import android.os.Looper
import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.util.LogUtil
import org.json.JSONArray

class NasRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(): List<NasConfig> {
        warnIfMainThread("load")
        val raw = prefs.getString(KEY_LIST, "[]").orEmpty()
        val result = mutableListOf<NasConfig>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val config = NasConfig.fromJson(item)
                result.add(config.copy(password = CredentialCipher.decrypt(config.password)))
            }
        } catch (e: Exception) {
            LogUtil.e(TAG, "load NAS configs failed", e)
        }
        return result
    }

    fun save(config: NasConfig) {
        warnIfMainThread("save")
        val list = load().toMutableList()
        val index = list.indexOfFirst { it.id == config.id }
        if (index >= 0) list[index] = config else list.add(config)
        persist(list)
    }

    fun remove(id: String) {
        warnIfMainThread("remove")
        persist(load().filterNot { it.id == id })
    }

    fun find(id: String): NasConfig? {
        warnIfMainThread("find")
        return load().firstOrNull { it.id == id }
    }

    private fun warnIfMainThread(operation: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            LogUtil.w(TAG, "$operation called on main thread")
        }
    }

    private fun persist(list: List<NasConfig>) {
        val array = JSONArray()
        list.forEach { config ->
            array.put(config.copy(password = CredentialCipher.encrypt(config.password)).toJson())
        }
        prefs.edit().putString(KEY_LIST, array.toString()).apply()
    }

    companion object {
        private const val TAG = "NasRepository"
        private const val PREF_NAME = "reelradio_nas"
        private const val KEY_LIST = "nas_list"
    }
}
