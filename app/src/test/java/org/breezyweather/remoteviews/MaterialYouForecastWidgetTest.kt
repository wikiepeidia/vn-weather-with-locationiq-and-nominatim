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

package org.breezyweather.remoteviews

import breezyweather.domain.weather.reference.WeatherCode
import io.kotest.matchers.shouldBe
import org.breezyweather.R
import org.breezyweather.remoteviews.presenters.getSkyBackground
import org.junit.jupiter.api.Test

class MaterialYouForecastWidgetTest {

    @Test
    fun `sky follows the weather and the time of day`() {
        getSkyBackground(WeatherCode.CLEAR, true) shouldBe R.drawable.widget_sky_clear_day
        getSkyBackground(WeatherCode.CLEAR, false) shouldBe R.drawable.widget_sky_clear_night
        getSkyBackground(WeatherCode.RAIN, true) shouldBe R.drawable.widget_sky_rain_day
        getSkyBackground(WeatherCode.RAIN, false) shouldBe R.drawable.widget_sky_cloudy_night
        getSkyBackground(WeatherCode.THUNDERSTORM, false) shouldBe R.drawable.widget_sky_storm
        getSkyBackground(null, true) shouldBe R.drawable.widget_sky_cloudy_day
    }
}
