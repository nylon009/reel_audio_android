package com.ron.reelaudio.util

import com.ron.reelaudio.domain.model.RadioStation

/**
 * Builds an EXTINF/M3U playlist that can be pasted into notes or sent to chat apps
 * such as WeChat and QQ. Only stations with a playable URL are exported.
 */
object ExtinfUtil {

    fun build(stations: List<RadioStation>, groupTitle: String = ""): String {
        val lines = mutableListOf<String>()
        stations.forEach { station ->
            val url = clean(station.playUri)
            if (url.isEmpty()) return@forEach

            val title = clean(station.name).ifBlank { url }
            val attributes = mutableListOf<String>()
            if (station.stationuuid.isNotBlank()) {
                attributes.add("tvg-id=\"${attribute(station.stationuuid)}\"")
            }
            attributes.add("tvg-name=\"${attribute(title)}\"")
            if (station.favicon.isNotBlank()) {
                attributes.add("tvg-logo=\"${attribute(station.favicon)}\"")
            }
            if (station.country.isNotBlank()) {
                attributes.add("tvg-country=\"${attribute(station.country)}\"")
            }
            if (station.language.isNotBlank()) {
                attributes.add("tvg-language=\"${attribute(station.language)}\"")
            }
            val group = groupTitle.ifBlank { station.mytag }
            if (group.isNotBlank()) {
                attributes.add("group-title=\"${attribute(group)}\"")
            }

            lines.add("#EXTINF:-1 ${attributes.joinToString(" ")},$title")
            lines.add(url)
        }
        if (lines.isEmpty()) return ""
        return buildString {
            appendLine("#EXTM3U")
            append(lines.joinToString("\n"))
        }
    }

    /** Quotes and line breaks would break an EXTINF attribute or the following URL line. */
    private fun attribute(value: String): String =
        clean(value).replace("\"", "'")

    private fun clean(value: String): String =
        value.replace("\r", " ").replace("\n", " ").trim()
}
