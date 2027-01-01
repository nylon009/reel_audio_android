package com.ron.reelaudio.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class RadioBrowserApiTest {
    private val api = RadioBrowserApi()

    @Test
    fun resolvesCountryCodesAndNames() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("CN", api.resolveCountryCode("CN"))
            assertEquals("CN", api.resolveCountryCode("cn"))
            assertEquals("CN", api.resolveCountryCode("China"))
            assertEquals("HK", api.resolveCountryCode("Hong Kong"))

            Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
            assertEquals("CN", api.resolveCountryCode("中国"))
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun resolvesLanguageNames() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
            assertEquals("chinese", api.resolveLanguage("中文"))
            assertEquals("chinese", api.resolveLanguage("zh"))
        } finally {
            Locale.setDefault(original)
        }
        assertEquals("chinese", api.resolveLanguage("Chinese"))
        assertEquals("english", api.resolveLanguage("English"))
        assertEquals("unknown", api.resolveLanguage("UNKNOWN"))
    }
}
