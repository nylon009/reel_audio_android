package com.ron.reelaudio.util

import com.ron.reelaudio.domain.model.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtinfUtilTest {

    @Test
    fun buildsExtinfWithAttributesAndUrl() {
        val station = RadioStation(
            stationuuid = "uuid-1",
            name = "北京音乐广播",
            url = "http://example.com/live.mp3",
            favicon = "http://example.com/logo.png",
            country = "China",
            language = "chinese",
            mytag = "Beijing"
        )

        val text = ExtinfUtil.build(listOf(station))

        assertEquals(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="uuid-1" tvg-name="北京音乐广播" tvg-logo="http://example.com/logo.png" tvg-country="China" tvg-language="chinese" group-title="Beijing",北京音乐广播
            http://example.com/live.mp3
            """.trimIndent(),
            text
        )
    }

    @Test
    fun usesExplicitGroupTitleAndSkipsStationsWithoutUrl() {
        val station = RadioStation(
            name = "Test",
            url = "http://example.com/live",
            mytag = "Old"
        )
        val empty = RadioStation(name = "Empty", url = "")

        val text = ExtinfUtil.build(listOf(station, empty), "United States")

        assertTrue(text.contains("group-title=\"United States\""))
        assertFalse(text.contains("Old"))
        assertFalse(text.contains("Empty"))
        assertEquals(3, text.lines().size)
    }

    @Test
    fun sanitizesQuotesAndLineBreaks() {
        val station = RadioStation(
            name = "Name\nWith \"Quote\"",
            url = "http://example.com/live",
            favicon = "http://example.com/a\"b.png"
        )

        val text = ExtinfUtil.build(listOf(station))

        assertFalse(text.contains("\nWith"))
        assertTrue(text.contains("tvg-name=\"Name With 'Quote'\""))
        assertTrue(text.contains("tvg-logo=\"http://example.com/a'b.png\""))
    }
}
