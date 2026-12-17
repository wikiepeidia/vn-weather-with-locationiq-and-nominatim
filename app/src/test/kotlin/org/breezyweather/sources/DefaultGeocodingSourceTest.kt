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

package org.breezyweather.sources

import breezyweather.domain.location.model.Location
import breezyweather.domain.source.SourceFeature
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.breezyweather.common.source.ReverseGeocodingSource
import org.junit.jupiter.api.Test

class DefaultGeocodingSourceTest {

    // Upstream prefers the geocoder of the device, which skips the Vietnamese ward lookup of this fork
    @Test
    fun `new locations use the geocoding of the fork`() {
        val sourceManager = mockk<SourceManager> {
            every { getReverseGeocodingSource(any()) } answers {
                val sourceId = firstArg<String>()
                mockk<ReverseGeocodingSource> {
                    every { id } returns sourceId
                    every { isFeatureSupportedForLocation(any(), any()) } returns true
                }
            }
            every { getDefaultSourceForFeature(any(), any()) } answers { callOriginal() }
        }

        sourceManager.getDefaultSourceForFeature(Location(), SourceFeature.REVERSE_GEOCODING)?.id shouldBe "nominatim"
    }
}
