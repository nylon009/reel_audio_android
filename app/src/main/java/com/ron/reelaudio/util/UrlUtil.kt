package com.ron.reelaudio.util

object UrlUtil {
    fun normalizeHttpUrl(raw: String): String {
        var value = raw.trim()
        if (value.isEmpty()) return ""
        if (!value.startsWith("http://", true) && !value.startsWith("https://", true)) {
            value = "https://$value"
        }
        val rest = value.substringAfter("://", "")
        return if (rest.isBlank()) "" else value
    }

    fun fileNameFromUrl(url: String, decode: Boolean): String {
        val clean = url.substringBefore('?')
        var name = clean.substringAfterLast('/')
        if (decode) {
            name = try {
                java.net.URLDecoder.decode(name, "UTF-8")
            } catch (_: Exception) {
                name
            }
        }
        return name.trim().ifBlank { url }
    }

    fun extensionOf(path: String): String {
        val index = path.lastIndexOf('.')
        return if (index >= 0) path.substring(index) else ""
    }

    fun encodePath(path: String): String {
        val normalized = if (path.startsWith('/')) path else "/$path"
        return normalized.split('/').joinToString("/") { segment ->
            if (segment.isEmpty()) "" else java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
    }

    fun decodePath(path: String): String {
        if (!path.contains('%')) return path
        val output = StringBuilder()
        var index = 0
        while (index < path.length) {
            if (path[index] == '%' && index + 2 < path.length) {
                val bytes = java.io.ByteArrayOutputStream()
                while (index + 2 < path.length && path[index] == '%') {
                    val value = path.substring(index + 1, index + 3).toIntOrNull(16)
                    if (value == null) break
                    bytes.write(value)
                    index += 3
                }
                if (bytes.size() > 0) {
                    output.append(bytes.toString("UTF-8"))
                    continue
                }
            }
            output.append(path[index])
            index++
        }
        return output.toString()
    }
}

object TimeUtil {
    fun formatDuration(ms: Long): String {
        if (ms <= 0) return "00:00"
        val total = ms / 1000
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
