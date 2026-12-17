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
import org.breezyweather.remoteviews.presenters.Sky
import org.breezyweather.remoteviews.presenters.getSky
import org.breezyweather.remoteviews.presenters.getSkyEffect
import org.junit.jupiter.api.Test

class SkyWidgetTest {

    @Test
    fun `sky follows the weather and the time of day`() {
        getSky(WeatherCode.PARTLY_CLOUDY, true) shouldBe Sky.CLEAR_DAY
        getSky(WeatherCode.CLEAR, false) shouldBe Sky.CLEAR_NIGHT
        getSky(WeatherCode.RAIN, true) shouldBe Sky.RAIN_DAY
        getSky(WeatherCode.RAIN, false) shouldBe Sky.CLOUDY_NIGHT
        getSky(WeatherCode.THUNDERSTORM, false) shouldBe Sky.STORM
        getSky(null, true) shouldBe Sky.CLOUDY_DAY
    }

    @Test
    fun `it rains at night and stars only show in a clear night sky`() {
        getSkyEffect(WeatherCode.RAIN, false) shouldBe R.layout.widget_sky_effect_rain
        getSkyEffect(WeatherCode.CLEAR, false) shouldBe R.layout.widget_sky_effect_stars
        getSkyEffect(WeatherCode.CLEAR, true) shouldBe R.layout.widget_sky_effect_clouds
        getSkyEffect(WeatherCode.CLOUDY, false) shouldBe R.layout.widget_sky_effect_clouds
        getSkyEffect(null, true) shouldBe R.layout.widget_sky_effect_clouds
    }
}
