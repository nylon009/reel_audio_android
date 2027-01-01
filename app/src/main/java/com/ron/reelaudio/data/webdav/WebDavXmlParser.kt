package com.ron.reelaudio.data.webdav

import android.util.Xml
import com.ron.reelaudio.domain.model.WebDavEntry
import com.ron.reelaudio.util.UrlUtil
import org.xmlpull.v1.XmlPullParser

/**
 * Minimal WebDAV PROPFIND response parser (namespace agnostic).
 */
class WebDavXmlParser {
    fun parsePropfindResponse(xml: String): List<WebDavEntry> {
        val result = mutableListOf<WebDavEntry>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(xml.reader())
            var event = parser.eventType
            var entry: WebDavEntry? = null
            var currentTag = ""
            val text = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.lowercase()
                        text.setLength(0)
                        if (currentTag == "response") entry = WebDavEntry()
                        if (currentTag == "collection") entry?.isDirectory = true
                    }
                    XmlPullParser.TEXT -> text.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.lowercase()
                        when (tag) {
                            "href" -> entry?.href = text.toString().trim()
                            "getcontentlength" -> text.toString().trim().toLongOrNull()?.let { entry?.size = it }
                            "response" -> entry?.let {
                                it.href = decode(it.href)
                                it.name = nameFromHref(it.href)
                                result.add(it)
                            }
                        }
                        if (tag == "response") entry = null
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    private fun nameFromHref(href: String): String =
        href.split('/').lastOrNull { it.isNotBlank() }.orEmpty()

    private fun decode(value: String): String = UrlUtil.decodePath(value)
}
