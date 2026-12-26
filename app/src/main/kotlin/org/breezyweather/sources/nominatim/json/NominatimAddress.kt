/*
 * This file is part of Breezy Weather.
 *
 * Breezy Weather is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, version 3 of the License.
 *
 * Breezy Weather is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Breezy Weather. If not, see <https://www.gnu.org/licenses/>.
 */

package org.breezyweather.sources.nominatim.json

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Maybe try to extract things like ISO3166-2-lvl4, ISO3166-2-lvl6, etc
 */
@Serializable
data class NominatimAddress(
    // Country
    val country: String? = null,
    @SerialName("country_code") val countryCode: String? = null,

    // Admin1
    val state: String? = null,

    // Admin2
    val county: String? = null,

    // Admin3
    val municipality: String? = null,

    // Admin4
    val village: String? = null,
    val town: String? = null,
    val city: String? = null,

    // Admin5
    @SerialName("city_district") val cityDistrict: String? = null,
    val district: String? = null,
    val borough: String? = null,
    val suburb: String? = null,
    val subdivision: String? = null,

    val hamlet: String? = null,
    val croft: String? = null,
    @SerialName("isolated_dwelling") val isolatedDwelling: String? = null,

    val neighbourhood: String? = null,
    val allotments: String? = null,
    val quarter: String? = null,
    val locality: String? = null,
    val road: String? = null,

    // ISO levels
    @SerialName("ISO3166-2-lvl3") val isoLvl3: String? = null,
    @SerialName("ISO3166-2-lvl4") val isoLvl4: String? = null,
    @SerialName("ISO3166-2-lvl5") val isoLvl5: String? = null,
    @SerialName("ISO3166-2-lvl6") val isoLvl6: String? = null,
    @SerialName("ISO3166-2-lvl8") val isoLvl8: String? = null,
    @SerialName("ISO3166-2-lvl15") val isoLvl15: String? = null,
)
