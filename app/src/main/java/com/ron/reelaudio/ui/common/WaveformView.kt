package com.ron.reelaudio.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.ron.reelaudio.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Decorative waveform that highlights the portion matching playback progress.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.blue)
        strokeCap = Paint.Cap.ROUND
    }
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_empty_star)
        strokeCap = Paint.Cap.ROUND
    }
    private val bars = FloatArray(BAR_COUNT) { index ->
        0.22f + 0.78f * abs(sin(index * 1.71f) * cos(index * 0.43f))
    }

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val slot = width.toFloat() / BAR_COUNT
        val stroke = slot * 0.55f
        val centerY = height / 2f
        val maxHalf = height / 2f - stroke
        playedPaint.strokeWidth = stroke
        idlePaint.strokeWidth = stroke
        val playedUntil = width * progress
        bars.forEachIndexed { index, value ->
            val x = slot * index + slot / 2f
            val half = maxHalf * value
            canvas.drawLine(x, centerY - half, x, centerY + half, if (x <= playedUntil) playedPaint else idlePaint)
        }
    }

    companion object {
        private const val BAR_COUNT = 56
    }
}
