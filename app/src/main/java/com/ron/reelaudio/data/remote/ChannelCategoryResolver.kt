package com.ron.reelaudio.data.remote

import com.ron.reelaudio.domain.model.RadioStation
import com.ron.reelaudio.util.ProvinceUtil

/**
 * Decides which category an imported station belongs to.
 *
 * Rule for every country:
 * - a station with a state/province goes to that state/province category,
 * - a station whose state is empty goes to the country-wide category.
 */
internal object ChannelCategoryResolver {
    fun resolve(
        countryCode: String,
        station: RadioStation,
        fallbackTag: String,
        countryName: String,
        knownStates: List<String>
    ): String {
        if (countryCode == "CN") {
            if (fallbackTag == ProvinceUtil.CHINA_CENTRAL) return fallbackTag
            // The state field is the most reliable source, even for stations that came from
            // the country-wide query.
            ProvinceUtil.canonicalState(station.state)?.let { return it }
            // Keep the category assigned by a successful province query.
            if (ProvinceUtil.canonicalState(fallbackTag) != null) return fallbackTag
            // Some stations omit the state field but carry the province in their name.
            ProvinceUtil.provinceFromName(station.name)?.let { return it }
            return fallbackTag
        }

        val state = station.state.trim()
        if (fallbackTag != countryName) {
            // Station came from a state query. If its state field points at another known
            // state, prefer that value; otherwise keep the queried state.
            if (state.isNotBlank()) {
                knownStates.firstOrNull { it.equals(state, ignoreCase = true) }?.let { return it }
            }
            return fallbackTag
        }
        if (state.isBlank()) {
            // Country-wide result without a state, for example country=US & state="".
            return countryName
        }
        // Use the canonical state name when the API lists it, otherwise keep the raw value.
        return knownStates.firstOrNull { it.equals(state, ignoreCase = true) } ?: state
    }
}
