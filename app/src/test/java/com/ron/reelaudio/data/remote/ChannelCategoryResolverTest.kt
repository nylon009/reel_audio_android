package com.ron.reelaudio.data.remote

import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.ProvinceUtil
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelCategoryResolverTest {
    private val usStates = listOf("California", "Nevada", "Texas", "New York")

    private fun station(name: String = "Test", state: String = "") =
        RadioStation(name = name, state = state)

    @Test
    fun usStationWithStateGoesToState() {
        assertEquals(
            "California",
            ChannelCategoryResolver.resolve(
                "US", station(state = "California"), "United States", "United States", usStates
            )
        )
        assertEquals(
            "California",
            ChannelCategoryResolver.resolve(
                "US", station(state = "california"), "United States", "United States", usStates
            )
        )
    }

    @Test
    fun usStationWithoutStateGoesToCountry() {
        assertEquals(
            "United States",
            ChannelCategoryResolver.resolve(
                "US", station(state = ""), "United States", "United States", usStates
            )
        )
        assertEquals(
            "United States",
            ChannelCategoryResolver.resolve(
                "US", station(state = "   "), "United States", "United States", usStates
            )
        )
    }

    @Test
    fun stateQueryResultKeepsItsCategory() {
        assertEquals(
            "Nevada",
            ChannelCategoryResolver.resolve(
                "US", station(state = ""), "Nevada", "United States", usStates
            )
        )
        assertEquals(
            "California",
            ChannelCategoryResolver.resolve(
                "US", station(state = "California"), "Nevada", "United States", usStates
            )
        )
    }

    @Test
    fun unknownStateValueIsKept() {
        assertEquals(
            "Washington, D.C.",
            ChannelCategoryResolver.resolve(
                "US",
                station(state = "Washington, D.C."),
                "United States",
                "United States",
                usStates
            )
        )
    }

    @Test
    fun chinaUsesProvinceOrCountryFallback() {
        assertEquals(
            "Beijing",
            ChannelCategoryResolver.resolve(
                "CN", station(state = "Beijing"), "China", "China", emptyList()
            )
        )
        assertEquals(
            "Beijing",
            ChannelCategoryResolver.resolve(
                "CN", station(state = "北京市"), "China", "China", emptyList()
            )
        )
        assertEquals(
            "Beijing",
            ChannelCategoryResolver.resolve(
                "CN", station(name = "北京音乐广播", state = ""), "China", "China", emptyList()
            )
        )
        assertEquals(
            "China",
            ChannelCategoryResolver.resolve(
                "CN", station(name = "中国之声", state = ""), "China", "China", emptyList()
            )
        )
        assertEquals(
            ProvinceUtil.CHINA_CENTRAL,
            ChannelCategoryResolver.resolve(
                "CN", station(state = "Beijing"), ProvinceUtil.CHINA_CENTRAL, "China", emptyList()
            )
        )
    }
}
