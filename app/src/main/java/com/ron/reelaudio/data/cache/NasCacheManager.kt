package com.ron.reelaudio.data.cache

import android.content.Context
import com.ron.reelaudio.util.LogUtil
import org.json.JSONObject
import java.io.File

/**
 * LRU disk cache for downloaded NAS audio (max 800 MB).
 */
class NasCacheManager private constructor() {
    private var dir: File? = null
    private var indexLoaded = false
    private val index = mutableMapOf<String, Long>()

    fun init(context: Context) {
        if (dir != null) return
        val cacheDir = File(context.applicationContext.filesDir, "nas_cache")
        dir = cacheDir
        LogUtil.i(TAG, "cache dir=${cacheDir.absolutePath}")
    }

    // Disk access (mkdirs + index read) is deferred until a background caller uses the cache.
    private fun ensureInitialized() {
        if (indexLoaded) return
        indexLoaded = true
        val root = dir ?: return
        root.mkdirs()
        loadIndex()
    }

    @Synchronized
    fun cachePathFor(uuid: String, ext: String): String {
        ensureInitialized()
        val root = dir ?: error("NasCacheManager not initialized")
        return File(root, uuid + ext).absolutePath
    }

    @Synchronized
    fun getCachedPath(uuid: String, ext: String): String? {
        ensureInitialized()
        val path = File(cachePathFor(uuid, ext))
        if (!path.exists()) return null
        if (path.length() <= 0) {
            path.delete()
            return null
        }
        index[path.name] = System.currentTimeMillis()
        saveIndex()
        return path.absolutePath
    }

    @Synchronized
    fun onDownloaded(path: String) {
        ensureInitialized()
        val name = File(path).name
        index[name] = System.currentTimeMillis()
        saveIndex()
        evictIfNeeded(name)
    }

    @Synchronized
    fun removeByUuid(uuid: String) {
        ensureInitialized()
        val root = dir ?: return
        root.listFiles()?.forEach { file ->
            if (file.name == INDEX_FILE) return@forEach
            if (file.name == uuid || file.name.startsWith("$uuid.")) {
                file.delete()
                index.remove(file.name)
            }
        }
        saveIndex()
    }

    private fun evictIfNeeded(keepName: String) {
        val root = dir ?: return
        val files = root.listFiles()?.filter { it.isFile && it.name != INDEX_FILE } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        files.sortedBy { index[it.name] ?: 0L }.forEach { file ->
            if (total <= MAX_BYTES) return@forEach
            if (file.name == keepName) return@forEach
            total -= file.length()
            if (file.delete()) {
                index.remove(file.name)
                LogUtil.i(TAG, "evicted ${file.name}")
            }
        }
        saveIndex()
    }

    private fun loadIndex() {
        val root = dir ?: return
        val file = File(root, INDEX_FILE)
        if (!file.exists()) return
        try {
            val json = JSONObject(file.readText())
            json.keys().forEach { key -> index[key] = json.optLong(key, 0L) }
        } catch (_: Exception) {
            index.clear()
        }
    }

    private fun saveIndex() {
        val root = dir ?: return
        try {
            val json = JSONObject()
            index.forEach { (key, value) -> json.put(key, value) }
            File(root, INDEX_FILE).writeText(json.toString())
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "NasCacheManager"
        private const val MAX_BYTES = 800L * 1024 * 1024
        private const val INDEX_FILE = "index.json"

        private val instance = NasCacheManager()

        fun getInstance(): NasCacheManager = instance
    }
}
