package com.ron.reelaudio.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.ron.reelaudio.AppGraph
import com.ron.reelaudio.util.LogUtil
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Small asynchronous image loader for favicons and embedded covers.
 * Backed by an in-memory LRU cache; images are downsampled before decoding.
 */
object ImageLoader {
    private const val TAG = "ImageLoader"
    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val TARGET_SIZE = 512

    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(url: String, imageView: ImageView, placeholder: Int) {
        imageView.tag = url
        if (url.isBlank()) {
            imageView.setImageResource(placeholder)
            return
        }
        val cached = cache.get(url)
        if (cached != null) {
            imageView.setImageBitmap(cached)
            return
        }
        imageView.setImageResource(placeholder)
        executor.execute {
            val start = android.os.SystemClock.elapsedRealtime()
            val bitmap = try {
                decode(url)
            } catch (e: Exception) {
                LogUtil.w(TAG, "load image failed: $url", e)
                null
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            if (elapsed > 1500) {
                LogUtil.w(TAG, "load image slow elapsed=${elapsed}ms url=$url")
            }
            if (bitmap != null) cache.put(url, bitmap)
            mainHandler.post {
                if (imageView.tag == url) {
                    if (bitmap != null) imageView.setImageBitmap(bitmap)
                    else imageView.setImageResource(placeholder)
                }
            }
        }
    }

    private fun decode(url: String): Bitmap? {
        val bytes = readBytes(url) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > TARGET_SIZE || bounds.outHeight / sample > TARGET_SIZE) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun readBytes(url: String): ByteArray? {
        val context = AppGraph.context
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ReelAudio/1.0")
                }
                if (connection.responseCode !in 200..299) return null
                return connection.inputStream.use { readLimited(it) }
            } finally {
                connection?.disconnect()
            }
        }
        val input = when {
            url.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(url))
            url.startsWith("file://") -> File(Uri.parse(url).path.orEmpty()).inputStream()
            else -> File(url).inputStream()
        } ?: return null
        return input.use { readLimited(it) }
    }

    private fun readLimited(input: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}
