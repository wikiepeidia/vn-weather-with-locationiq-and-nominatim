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
import org.breezyweather.remoteviews.presenters.getSkyEffects
import org.breezyweather.remoteviews.presenters.getSkyWidgetSize
import org.junit.jupiter.api.Test

class SkyWidgetTest {

    @Test
    fun `sky follows the weather and the time of day`() {
        getSky(WeatherCode.PARTLY_CLOUDY, true) shouldBe Sky.CLEAR_DAY
        getSky(WeatherCode.CLEAR, false) shouldBe Sky.CLEAR_NIGHT
        getSky(WeatherCode.RAIN, true) shouldBe Sky.RAIN_DAY
        getSky(WeatherCode.RAIN, false) shouldBe Sky.RAIN_NIGHT
        getSky(WeatherCode.HAZE, true) shouldBe Sky.HAZE_DAY
        getSky(WeatherCode.THUNDERSTORM, false) shouldBe Sky.STORM
        getSky(null, true) shouldBe Sky.CLOUDY_DAY
    }

    @Test
    fun `every weather type has its own animation`() {
        listOf(true, false).forEach { isDaylight ->
            WeatherCode.entries.map { getSkyEffects(it, isDaylight) }.toSet().size shouldBe WeatherCode.entries.size
        }
        getSkyEffects(null, true) shouldBe listOf(R.layout.widget_sky_effect_overcast)
    }

    @Test
    fun `forecast only shows when the widget has room for it`() {
        getSkyWidgetSize(72f, 84f).layoutId shouldBe R.layout.widget_sky_tiny
        getSkyWidgetSize(340f, 84f).layoutId shouldBe R.layout.widget_sky_wide
        getSkyWidgetSize(160f, 184f).layoutId shouldBe R.layout.widget_sky_square
        // 2 cells wide on a 5-column home screen
        getSkyWidgetSize(134f, 226f).layoutId shouldBe R.layout.widget_sky_square
        getSkyWidgetSize(340f, 184f).days shouldBe 0
        getSkyWidgetSize(340f, 390f).days shouldBe 6
        // Unknown size
        getSkyWidgetSize(0f, 0f).layoutId shouldBe R.layout.widget_sky_large
    }
}
