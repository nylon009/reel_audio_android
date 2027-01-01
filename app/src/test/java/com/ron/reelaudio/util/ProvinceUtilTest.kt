package com.ron.reelaudio.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProvinceUtilTest {
    @Test
    fun canonicalizesEnglishAndChineseStateNames() {
        assertEquals("Beijing", ProvinceUtil.canonicalState("Beijing"))
        assertEquals("Beijing", ProvinceUtil.canonicalState("北京市"))
        assertEquals("Guangdong", ProvinceUtil.canonicalState("Kwangtung"))
        assertEquals("Xizang", ProvinceUtil.canonicalState("Tibet"))
        assertEquals("Hong Kong", ProvinceUtil.canonicalState("香港"))
        assertNull(ProvinceUtil.canonicalState("TACNA"))
    }

    @Test
    fun detectsProvinceFromStationName() {
        assertEquals("Beijing", ProvinceUtil.provinceFromName("北京音乐广播"))
        assertEquals("Shanghai", ProvinceUtil.provinceFromName("上海新闻广播"))
        assertEquals("Guangdong", ProvinceUtil.provinceFromName("广东电台"))
        assertNull(ProvinceUtil.provinceFromName("中国之声"))
        assertNull(ProvinceUtil.provinceFromName("CCTV"))
    }
}
