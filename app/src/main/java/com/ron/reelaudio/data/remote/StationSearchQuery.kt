package com.ron.reelaudio.data.remote

/**
 * Combined station search criteria. Every non-blank field is sent to radio-browser as an
 * additional filter, so the conditions are ANDed together rather than mutually exclusive.
 */
data class StationSearchQuery(
    val name: String = "",
    val country: String = "",
    val language: String = "",
    val tag: String = ""
) {
    fun isEmpty(): Boolean =
        name.isBlank() && country.isBlank() && language.isBlank() && tag.isBlank()

    fun nonEmptyValues(): List<String> =
        listOf(name, country, language, tag)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
