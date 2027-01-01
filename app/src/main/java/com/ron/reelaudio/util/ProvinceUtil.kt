package com.ron.reelaudio.util

object ProvinceUtil {
    const val CHINA_CENTRAL = "China Central"
    const val DEFAULT_TAG = "__default__"

    private val canonicalStates = listOf(
        "Anhui", "Beijing", "Chongqing", "Fujian", "Gansu", "Guangdong", "Guangxi",
        "Guizhou", "Hainan", "Hebei", "Heilongjiang", "Henan", "Hubei", "Hunan",
        "Jiangsu", "Jiangxi", "Jilin", "Liaoning", "Nei Mongol", "Ningxia",
        "Qinghai", "Shaanxi", "Shandong", "Shanghai", "Shanxi", "Sichuan",
        "Tianjin", "Xizang", "Xinjiang", "Yunnan", "Zhejiang",
        "Hong Kong", "Macau"
    )

    private val aliases = listOf(
        "Anhwei", "Szechwan", "Sinkiang", "Tibet", "Inner Mongolia",
        "Kwangtung", "Kiangsu"
    )

    val fallbackStates: List<String> = canonicalStates + aliases

    private val variants: List<Pair<String, String>> = listOf(
        "Anhui" to "Anhui", "Anhwei" to "Anhui", "Beijing" to "Beijing", "Peking" to "Beijing",
        "Chongqing" to "Chongqing", "Chungking" to "Chongqing", "Fujian" to "Fujian", "Fukien" to "Fujian",
        "Gansu" to "Gansu", "Kansu" to "Gansu", "Guangdong" to "Guangdong", "Kwangtung" to "Guangdong",
        "Canton" to "Guangdong", "Guangxi" to "Guangxi", "Kwangsi" to "Guangxi", "Guizhou" to "Guizhou",
        "Kweichow" to "Guizhou", "Hainan" to "Hainan", "Hebei" to "Hebei", "Hopeh" to "Hebei",
        "Heilongjiang" to "Heilongjiang", "Heilungkiang" to "Heilongjiang", "Henan" to "Henan",
        "Honan" to "Henan", "Hubei" to "Hubei", "Hupeh" to "Hubei", "Hunan" to "Hunan",
        "Jiangsu" to "Jiangsu", "Kiangsu" to "Jiangsu", "Jiangxi" to "Jiangxi", "Kiangsi" to "Jiangxi",
        "Jilin" to "Jilin", "Kirin" to "Jilin", "Liaoning" to "Liaoning", "Fengtien" to "Liaoning",
        "Nei Mongol" to "Nei Mongol", "Inner Mongolia" to "Nei Mongol", "Ningxia" to "Ningxia",
        "Ningsia" to "Ningxia", "Qinghai" to "Qinghai", "Tsinghai" to "Qinghai", "Shaanxi" to "Shaanxi",
        "Shensi" to "Shaanxi", "Shandong" to "Shandong", "Shantung" to "Shandong", "Shanghai" to "Shanghai",
        "Shanxi" to "Shanxi", "Shansi" to "Shanxi", "Sichuan" to "Sichuan", "Szechwan" to "Sichuan",
        "Szechuan" to "Sichuan", "Tianjin" to "Tianjin", "Tientsin" to "Tianjin", "Xizang" to "Xizang",
        "Tibet" to "Xizang", "Xinjiang" to "Xinjiang", "Sinkiang" to "Xinjiang", "Yunnan" to "Yunnan",
        "Zhejiang" to "Zhejiang", "Chekiang" to "Zhejiang", "Hong Kong" to "Hong Kong",
        "Hongkong" to "Hong Kong", "Macau" to "Macau", "Macao" to "Macau"
    )

    private val cnNames: List<Pair<String, String>> = listOf(
        "安徽" to "Anhui", "北京" to "Beijing", "重庆" to "Chongqing", "福建" to "Fujian",
        "甘肃" to "Gansu", "广东" to "Guangdong", "广西" to "Guangxi", "贵州" to "Guizhou",
        "海南" to "Hainan", "河北" to "Hebei", "河南" to "Henan", "黑龙江" to "Heilongjiang",
        "湖北" to "Hubei", "湖南" to "Hunan", "吉林" to "Jilin", "江苏" to "Jiangsu",
        "江西" to "Jiangxi", "辽宁" to "Liaoning", "内蒙古" to "Nei Mongol", "宁夏" to "Ningxia",
        "青海" to "Qinghai", "山东" to "Shandong", "山西" to "Shanxi", "陕西" to "Shaanxi",
        "上海" to "Shanghai", "四川" to "Sichuan", "天津" to "Tianjin", "西藏" to "Xizang",
        "新疆" to "Xinjiang", "云南" to "Yunnan", "浙江" to "Zhejiang", "香港" to "Hong Kong",
        "澳门" to "Macau"
    )

    private val displayNames: Map<String, String> = mapOf(
        "Anhui" to "安徽", "Beijing" to "北京", "Chongqing" to "重庆", "Fujian" to "福建",
        "Gansu" to "甘肃", "Guangdong" to "广东", "Guangxi" to "广西", "Guizhou" to "贵州",
        "Hainan" to "海南", "Hebei" to "河北", "Heilongjiang" to "黑龙江", "Henan" to "河南",
        "Hubei" to "湖北", "Hunan" to "湖南", "Jiangsu" to "江苏", "Jiangxi" to "江西",
        "Jilin" to "吉林", "Liaoning" to "辽宁", "Nei Mongol" to "内蒙古", "Ningxia" to "宁夏",
        "Qinghai" to "青海", "Shaanxi" to "陕西", "Shandong" to "山东", "Shanghai" to "上海",
        "Shanxi" to "山西", "Sichuan" to "四川", "Tianjin" to "天津", "Xizang" to "西藏",
        "Xinjiang" to "新疆", "Yunnan" to "云南", "Zhejiang" to "浙江",
        "Hong Kong" to "香港", "Macau" to "澳门", CHINA_CENTRAL to "中央台",
        "China" to "中国"
    )

    fun displayName(tag: String): String {
        if (tag == DEFAULT_TAG) return "缺省"
        return displayNames[tag] ?: tag
    }

    fun resolveMytag(state: String, name: String): String {
        lookupProvince(state)?.let { return it }
        cnNames.firstOrNull { name.contains(it.first) }?.let { return it.second }
        return CHINA_CENTRAL
    }

    fun canonicalState(state: String): String? = lookupProvince(state)

    /** Best-effort province detection from a station name, used when the state field is blank. */
    fun provinceFromName(name: String): String? {
        if (name.isBlank()) return null
        cnNames.firstOrNull { name.contains(it.first) }?.let { return it.second }
        variants.firstOrNull { name.contains(it.first, ignoreCase = true) }?.let { return it.second }
        return null
    }

    private fun lookupProvince(name: String): String? {
        if (name.isBlank()) return null
        val trimmed = name.trim()
        // radio-browser sometimes stores Chinese province names (for example "北京市").
        cnNames.firstOrNull { it.first == trimmed }?.let { return it.second }
        cnNames.firstOrNull { trimmed.contains(it.first) }?.let { return it.second }
        val lower = trimmed.lowercase()
        variants.firstOrNull { it.first.lowercase() == lower }?.let { return it.second }
        variants.firstOrNull { lower.contains(it.first.lowercase()) }?.let { return it.second }
        return null
    }
}
