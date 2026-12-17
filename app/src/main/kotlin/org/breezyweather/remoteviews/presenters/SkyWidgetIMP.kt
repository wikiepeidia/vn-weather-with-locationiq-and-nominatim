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

package org.breezyweather.remoteviews.presenters

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import androidx.core.content.ContextCompat
import breezyweather.domain.location.model.Location
import breezyweather.domain.weather.reference.WeatherCode
import org.breezyweather.R
import org.breezyweather.background.receiver.widget.WidgetSkyProvider
import org.breezyweather.common.extensions.formatMeasure
import org.breezyweather.common.extensions.formatPercent
import org.breezyweather.common.extensions.getFormattedTime
import org.breezyweather.common.extensions.getHour
import org.breezyweather.common.extensions.is12Hour
import org.breezyweather.common.extensions.isMotionReduced
import org.breezyweather.common.extensions.powerManager
import org.breezyweather.common.options.NotificationTextColor
import org.breezyweather.domain.location.model.getPlace
import org.breezyweather.domain.location.model.isDaylight
import org.breezyweather.domain.settings.SettingsManager
import org.breezyweather.domain.weather.model.getIndex
import org.breezyweather.domain.weather.model.getName
import org.breezyweather.domain.weather.model.getShortDescription
import org.breezyweather.domain.weather.model.getWeek
import org.breezyweather.domain.weather.model.isToday
import org.breezyweather.remoteviews.common.WidgetSizeUtils
import org.breezyweather.ui.theme.resource.ResourceHelper
import org.breezyweather.ui.theme.resource.ResourcesProviderFactory
import org.breezyweather.unit.formatting.UnitWidth
import org.breezyweather.unit.temperature.Temperature

class SkyWidgetIMP : AbstractRemoteViewsPresenter() {

    companion object {

        fun isEnabled(context: Context): Boolean {
            return AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, WidgetSkyProvider::class.java)
            ).isNotEmpty()
        }

        fun updateWidgetView(context: Context, location: Location?) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, WidgetSkyProvider::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The launcher shows the biggest size that fits the space the user gave the widget
                val views = widgetSizes.associate {
                    SizeF(it.minWidth, it.minHeight) to buildRemoteViews(context, location, it)
                }
                appWidgetManager.updateAppWidget(provider, RemoteViews(views))
            } else {
                val density = Resources.getSystem().displayMetrics.density
                appWidgetManager.getAppWidgetIds(provider).forEach { widgetId ->
                    appWidgetManager.updateAppWidget(
                        widgetId,
                        WidgetSizeUtils.initializeRemoteViews(appWidgetManager, widgetId) {
                            val size = getSkyWidgetSize(it.widthPx / density, it.heightPx / density)
                            buildRemoteViews(context, location, size)
                        }
                    )
                }
            }
        }
    }
}

// Kept out of Widgets.kt, where upstream adds its own codes
private const val SKY_PENDING_INTENT_CODE_WEATHER = 9001

internal class SkyWidgetSize(
    val minWidth: Float,
    val minHeight: Float,
    @field:LayoutRes val layoutId: Int,
    val hours: Int = 0,
    val days: Int = 0,
)

private val widgetSizes = listOf(
    SkyWidgetSize(1f, 1f, R.layout.widget_sky_tiny),
    SkyWidgetSize(150f, 48f, R.layout.widget_sky_strip),
    SkyWidgetSize(250f, 60f, R.layout.widget_sky_wide),
    SkyWidgetSize(140f, 156f, R.layout.widget_sky_square),
    SkyWidgetSize(270f, 162f, R.layout.widget_sky_medium, hours = 5),
    SkyWidgetSize(330f, 162f, R.layout.widget_sky_medium, hours = 6),
    SkyWidgetSize(270f, 270f, R.layout.widget_sky_large, hours = 5, days = 3),
    SkyWidgetSize(330f, 270f, R.layout.widget_sky_large, hours = 6, days = 3),
    SkyWidgetSize(270f, 310f, R.layout.widget_sky_large, hours = 5, days = 4),
    SkyWidgetSize(330f, 310f, R.layout.widget_sky_large, hours = 6, days = 4),
    SkyWidgetSize(270f, 375f, R.layout.widget_sky_large, hours = 5, days = 6),
    SkyWidgetSize(330f, 375f, R.layout.widget_sky_large, hours = 6, days = 6),
    SkyWidgetSize(270f, 450f, R.layout.widget_sky_large, hours = 5, days = 8),
    SkyWidgetSize(330f, 450f, R.layout.widget_sky_large, hours = 6, days = 8)
)

/** Same choice as the launcher makes on Android 12+ */
internal fun getSkyWidgetSize(width: Float, height: Float): SkyWidgetSize = widgetSizes
    .filter { it.minWidth <= width && it.minHeight <= height }
    .maxByOrNull { it.minWidth * it.minHeight }
    // The launcher did not tell the size
    ?: SkyWidgetSize(0f, 0f, R.layout.widget_sky_large, hours = 5, days = 3)

/** Every color has a light and a dark mode version, see values-night/widget_sky.xml */
internal enum class Sky(
    @field:DrawableRes val background: Int,
    @field:ColorRes val hills: Int,
    @field:ColorRes val trees: Int,
    @field:ColorRes val ground: Int,
) {
    CLEAR_DAY(
        R.drawable.widget_sky_clear_day,
        R.color.widget_sky_clear_day_hills,
        R.color.widget_sky_clear_day_trees,
        R.color.widget_sky_clear_day_ground
    ),
    CLOUDY_DAY(
        R.drawable.widget_sky_cloudy_day,
        R.color.widget_sky_cloudy_day_hills,
        R.color.widget_sky_cloudy_day_trees,
        R.color.widget_sky_cloudy_day_ground
    ),
    RAIN_DAY(
        R.drawable.widget_sky_rain_day,
        R.color.widget_sky_rain_day_hills,
        R.color.widget_sky_rain_day_trees,
        R.color.widget_sky_rain_day_ground
    ),
    SNOW_DAY(
        R.drawable.widget_sky_snow_day,
        R.color.widget_sky_snow_day_hills,
        R.color.widget_sky_snow_day_trees,
        R.color.widget_sky_snow_day_ground
    ),
    STORM(
        R.drawable.widget_sky_storm_day,
        R.color.widget_sky_storm_day_hills,
        R.color.widget_sky_storm_day_trees,
        R.color.widget_sky_storm_day_ground
    ),
    FOG_DAY(
        R.drawable.widget_sky_fog_day,
        R.color.widget_sky_fog_day_hills,
        R.color.widget_sky_fog_day_trees,
        R.color.widget_sky_fog_day_ground
    ),
    HAZE_DAY(
        R.drawable.widget_sky_haze_day,
        R.color.widget_sky_haze_day_hills,
        R.color.widget_sky_haze_day_trees,
        R.color.widget_sky_haze_day_ground
    ),
    WIND_DAY(
        R.drawable.widget_sky_wind_day,
        R.color.widget_sky_wind_day_hills,
        R.color.widget_sky_wind_day_trees,
        R.color.widget_sky_wind_day_ground
    ),
    CLEAR_NIGHT(
        R.drawable.widget_sky_clear_night,
        R.color.widget_sky_clear_night_hills,
        R.color.widget_sky_clear_night_trees,
        R.color.widget_sky_clear_night_ground
    ),
    CLOUDY_NIGHT(
        R.drawable.widget_sky_cloudy_night,
        R.color.widget_sky_cloudy_night_hills,
        R.color.widget_sky_cloudy_night_trees,
        R.color.widget_sky_cloudy_night_ground
    ),
    RAIN_NIGHT(
        R.drawable.widget_sky_rain_night,
        R.color.widget_sky_rain_night_hills,
        R.color.widget_sky_rain_night_trees,
        R.color.widget_sky_rain_night_ground
    ),
    SNOW_NIGHT(
        R.drawable.widget_sky_snow_night,
        R.color.widget_sky_snow_night_hills,
        R.color.widget_sky_snow_night_trees,
        R.color.widget_sky_snow_night_ground
    ),
    FOG_NIGHT(
        R.drawable.widget_sky_fog_night,
        R.color.widget_sky_fog_night_hills,
        R.color.widget_sky_fog_night_trees,
        R.color.widget_sky_fog_night_ground
    ),
}

// No "else" in the two functions below, so that a new weather type cannot be forgotten

internal fun getSky(weatherCode: WeatherCode?, isDaylight: Boolean): Sky = when (weatherCode) {
    WeatherCode.CLEAR, WeatherCode.PARTLY_CLOUDY -> if (isDaylight) Sky.CLEAR_DAY else Sky.CLEAR_NIGHT
    WeatherCode.CLOUDY, null -> if (isDaylight) Sky.CLOUDY_DAY else Sky.CLOUDY_NIGHT
    WeatherCode.RAIN, WeatherCode.SLEET, WeatherCode.HAIL -> if (isDaylight) Sky.RAIN_DAY else Sky.RAIN_NIGHT
    WeatherCode.SNOW -> if (isDaylight) Sky.SNOW_DAY else Sky.SNOW_NIGHT
    WeatherCode.WIND -> if (isDaylight) Sky.WIND_DAY else Sky.CLOUDY_NIGHT
    WeatherCode.FOG -> if (isDaylight) Sky.FOG_DAY else Sky.FOG_NIGHT
    WeatherCode.HAZE -> if (isDaylight) Sky.HAZE_DAY else Sky.FOG_NIGHT
    WeatherCode.THUNDER, WeatherCode.THUNDERSTORM -> Sky.STORM
}

/** Layouts to stack in the sky, from back to front */
internal fun getSkyEffects(weatherCode: WeatherCode?, isDaylight: Boolean): List<Int> = when (weatherCode) {
    WeatherCode.CLEAR -> listOf(
        if (isDaylight) R.layout.widget_sky_effect_birds else R.layout.widget_sky_effect_stars
    )
    WeatherCode.PARTLY_CLOUDY -> listOf(
        if (isDaylight) R.layout.widget_sky_effect_birds else R.layout.widget_sky_effect_stars,
        R.layout.widget_sky_effect_clouds
    )
    WeatherCode.CLOUDY, null -> listOf(R.layout.widget_sky_effect_overcast)
    WeatherCode.RAIN -> listOf(R.layout.widget_sky_effect_rain)
    WeatherCode.SNOW -> listOf(R.layout.widget_sky_effect_snow)
    WeatherCode.WIND -> listOf(R.layout.widget_sky_effect_wind)
    WeatherCode.FOG -> listOf(R.layout.widget_sky_effect_fog)
    WeatherCode.HAZE -> listOf(R.layout.widget_sky_effect_haze)
    WeatherCode.SLEET -> listOf(R.layout.widget_sky_effect_sleet)
    WeatherCode.HAIL -> listOf(R.layout.widget_sky_effect_hail)
    WeatherCode.THUNDER -> listOf(R.layout.widget_sky_effect_overcast, R.layout.widget_sky_effect_bolt)
    WeatherCode.THUNDERSTORM -> listOf(R.layout.widget_sky_effect_rain, R.layout.widget_sky_effect_bolt)
}

private fun RemoteViews.setTint(context: Context, @IdRes viewId: Int, @ColorRes color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Picked by the launcher, so it follows light and dark mode at once
        setColor(viewId, "setColorFilter", color)
    } else {
        // shortcut: on Android 11 and older these colors follow light and dark mode at the next weather update
        // The launcher draws the rest, so use the mode of the system rather than the one chosen in the app
        val systemContext = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = Resources.getSystem().configuration.uiMode
            }
        )
        setInt(viewId, "setColorFilter", ContextCompat.getColor(systemContext, color))
    }
}

private fun RemoteViews.setWeatherIcon(
    @IdRes viewId: Int,
    weatherCode: WeatherCode?,
    isDaylight: Boolean,
    description: String?,
) {
    if (weatherCode == null) {
        setViewVisibility(viewId, View.INVISIBLE)
        return
    }
    setViewVisibility(viewId, View.VISIBLE)
    setImageViewUri(
        viewId,
        ResourceHelper.getWidgetNotificationIconUri(
            ResourcesProviderFactory.newInstance,
            weatherCode,
            isDaylight,
            false,
            NotificationTextColor.LIGHT
        )
    )
    setContentDescription(viewId, description)
}

private fun buildRemoteViews(
    context: Context,
    location: Location?,
    size: SkyWidgetSize,
): RemoteViews {
    val views = RemoteViews(context.packageName, size.layoutId)

    views.setOnClickPendingIntent(
        R.id.widget_sky_refresh,
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetSkyProvider::class.java).apply {
                action = "org.breezyweather.widget.ACTION_REFRESH_WEATHER"
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    )

    // Without weather, go on anyway: the launcher may reuse the views of the previous update, so clear them
    val weather = location?.weather
    val isDaylight = location?.isDaylight ?: true

    val temperatureUnit = SettingsManager.getInstance(context).getTemperatureUnit(context)
    fun Temperature?.format(): String? = this?.formatMeasure(
        context,
        temperatureUnit,
        valueWidth = UnitWidth.NARROW,
        unitWidth = UnitWidth.NARROW
    )

    val weatherCode = weather?.current?.weatherCode
    val sky = getSky(weatherCode, isDaylight)
    views.setInt(android.R.id.background, "setBackgroundResource", sky.background)
    views.setTint(context, R.id.widget_sky_hills, sky.hills)
    views.setTint(context, R.id.widget_sky_trees, sky.trees)
    views.setTint(context, R.id.widget_sky_bank, sky.ground)
    views.setTint(context, R.id.widget_sky_ground, sky.ground)

    // Nothing turns the animations off on its own on Android 7
    val isStill = context.isMotionReduced || context.powerManager.isPowerSaveMode
    views.removeAllViews(R.id.widget_sky_effect)
    getSkyEffects(weatherCode, isDaylight).forEach { layoutId ->
        val effect = RemoteViews(context.packageName, layoutId)
        if (isStill) {
            effect.setInt(R.id.widget_sky_flipper, "setFlipInterval", Int.MAX_VALUE)
        }
        views.addView(R.id.widget_sky_effect, effect)
    }

    views.setOnClickPendingIntent(
        android.R.id.background,
        AbstractRemoteViewsPresenter.getWeatherPendingIntent(
            context,
            location,
            SKY_PENDING_INTENT_CODE_WEATHER
        )
    )

    // Views missing from a smaller layout are skipped by RemoteViews
    views.setWeatherIcon(
        R.id.widget_sky_currentIcon,
        weatherCode,
        isDaylight,
        weather?.current?.weatherText
    )
    views.setTextViewText(R.id.widget_sky_city, location?.getPlace(context))
    views.setTextViewText(
        R.id.widget_sky_currentTemperature,
        weather?.current?.temperature?.temperature.format() ?: context.getString(R.string.widget_ellipsis)
    )
    views.setTextViewText(R.id.widget_sky_weatherText, weather?.current?.weatherText)
    views.setTextViewText(
        R.id.widget_sky_highLow,
        listOfNotNull(
            weather?.today?.day?.temperature?.temperature.format(),
            weather?.today?.night?.temperature?.temperature.format()
        ).joinToString(" / ")
    )
    views.setTextViewText(
        R.id.widget_sky_refreshTime,
        weather?.base?.refreshTime?.getFormattedTime(location, context, context.is12Hour)
    )

    views.setTextViewText(
        R.id.widget_sky_aqiOrWind,
        weather?.current?.let { current ->
            if (current.airQuality?.isIndexValid == true) {
                context.getString(R.string.widget_sky_air) +
                    " ${current.airQuality!!.getIndex()} – ${current.airQuality!!.getName(context)}"
            } else {
                current.wind?.getShortDescription(context)
            }
        }
    )

    val isNarrow = size.hours == 5
    if (isNarrow) {
        views.setTextViewTextSize(R.id.widget_sky_currentTemperature, TypedValue.COMPLEX_UNIT_SP, 34f)
    }

    if (size.hours > 0) {
        views.removeAllViews(R.id.widget_sky_hours)
        weather?.nextHourlyForecast?.take(size.hours)?.forEach { hourly ->
            views.addView(
                R.id.widget_sky_hours,
                RemoteViews(context.packageName, R.layout.widget_sky_item_hour).apply {
                    setTextViewText(R.id.widget_sky_hour, hourly.date.getHour(location, context))
                    setWeatherIcon(
                        R.id.widget_sky_hourIcon,
                        hourly.weatherCode,
                        hourly.isDaylight,
                        hourly.weatherText
                    )
                    setTextViewText(
                        R.id.widget_sky_hourTemperature,
                        hourly.temperature?.temperature.format()
                    )
                }
            )
        }
    }

    if (size.days > 0) {
        views.removeAllViews(R.id.widget_sky_days)
        weather?.dailyForecastStartingToday?.take(size.days)?.forEach { daily ->
            views.addView(
                R.id.widget_sky_days,
                RemoteViews(context.packageName, R.layout.widget_sky_item_day).apply {
                    setTextViewText(
                        R.id.widget_sky_week,
                        if (daily.isToday(location)) {
                            context.getString(R.string.daily_today_short)
                        } else {
                            daily.getWeek(location, context)
                        }
                    )
                    // Only described when the text next to it is missing
                    setWeatherIcon(
                        R.id.widget_sky_dayIcon,
                        daily.day?.weatherCode,
                        true,
                        if (isNarrow) daily.day?.weatherText else null
                    )
                    // No room for more than a few letters: leave it to the icon
                    setTextViewText(R.id.widget_sky_dayText, if (isNarrow) null else daily.day?.weatherText)
                    setTextViewText(
                        R.id.widget_sky_rainChance,
                        daily.day?.precipitationProbability?.total?.takeIf { it.inPercent > 0 }?.formatPercent(context)
                    )
                    setWeatherIcon(
                        R.id.widget_sky_nightIcon,
                        daily.night?.weatherCode,
                        false,
                        daily.night?.weatherText
                    )
                    setTextViewText(
                        R.id.widget_sky_dayTemperature,
                        daily.day?.temperature?.temperature.format()
                    )
                    setTextViewText(
                        R.id.widget_sky_nightTemperature,
                        daily.night?.temperature?.temperature.format()
                    )
                }
            )
        }
    }

    return views
}
