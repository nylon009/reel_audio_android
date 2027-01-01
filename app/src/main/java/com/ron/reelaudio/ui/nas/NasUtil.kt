package com.ron.reelaudio.ui.nas

import java.util.Locale

fun joinPath(base: String, name: String): String {
    val normalized = base.trimEnd('/')
    return if (normalized.isEmpty()) "/$name" else "$normalized/$name"
}

fun parentPath(path: String): String {
    val normalized = path.trimEnd('/')
    if (normalized.isEmpty() || normalized == "/") return "/"
    val index = normalized.lastIndexOf('/')
    return if (index <= 0) "/" else normalized.substring(0, index)
}

fun isAudioFile(name: String): Boolean {
    val extension = name.substringAfterLast('.', "").lowercase(Locale.US)
    return extension in AUDIO_EXTENSIONS
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return ""
    return when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "flac", "wav", "aac", "m4a", "ogg", "oga", "opus", "wma", "ape", "alac", "aiff", "aif", "mka"
)
