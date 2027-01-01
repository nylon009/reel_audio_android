package com.ron.reelaudio.ui.common

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.ron.reelaudio.R

data class ChipOption(val value: String, val label: String)

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun renderChips(
    container: LinearLayout,
    options: List<ChipOption>,
    selected: String,
    onLongClick: ((String) -> Unit)? = null,
    onSelected: (String) -> Unit
) {
    container.removeAllViews()
    options.forEach { option ->
        val selectedNow = option.value == selected
        val chip = TextView(container.context).apply {
            text = option.label
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(context.dp(14), 0, context.dp(14), 0)
            setTextColor(
                ContextCompat.getColor(
                    context,
                    if (selectedNow) R.color.white else R.color.primary_text
                )
            )
            background = ContextCompat.getDrawable(
                context,
                if (selectedNow) R.drawable.bg_chip_selected else R.drawable.bg_chip
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                context.dp(32)
            ).apply { marginEnd = context.dp(8) }
            setOnClickListener { onSelected(option.value) }
            if (onLongClick != null) {
                setOnLongClickListener {
                    onLongClick.invoke(option.value)
                    true
                }
            }
        }
        container.addView(chip)
    }
}
