package com.ron.reelaudio.domain.model

import org.json.JSONObject

data class NasConfig(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val allowInsecureSSL: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("username", username)
        put("password", password)
        put("allowInsecureSSL", allowInsecureSSL)
    }

    companion object {
        fun fromJson(json: JSONObject): NasConfig = NasConfig(
            id = json.optString("id"),
            name = json.optString("name"),
            url = json.optString("url"),
            username = json.optString("username"),
            password = json.optString("password"),
            allowInsecureSSL = json.optBoolean("allowInsecureSSL", true)
        )
    }
}

fun urlHost(url: String): String {
    var value = url.trim()
    val scheme = value.indexOf("://")
    if (scheme >= 0) value = value.substring(scheme + 3)
    val slash = value.indexOf('/')
    if (slash >= 0) value = value.substring(0, slash)
    val at = value.lastIndexOf('@')
    if (at >= 0) value = value.substring(at + 1)
    val colon = value.indexOf(':')
    if (colon >= 0) value = value.substring(0, colon)
    return value
}

fun nasDisplayName(config: NasConfig): String =
    if (config.name.isNotBlank()) config.name else urlHost(config.url)
