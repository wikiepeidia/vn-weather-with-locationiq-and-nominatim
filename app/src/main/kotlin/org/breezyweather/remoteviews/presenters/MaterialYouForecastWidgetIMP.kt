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
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import breezyweather.domain.location.model.Location
import breezyweather.domain.weather.reference.WeatherCode
import org.breezyweather.R
import org.breezyweather.background.receiver.widget.WidgetMaterialYouForecastProvider
import org.breezyweather.common.extensions.formatMeasure
import org.breezyweather.common.extensions.getFormattedTime
import org.breezyweather.common.extensions.getHour
import org.breezyweather.common.extensions.is12Hour
import org.breezyweather.common.options.NotificationTextColor
import org.breezyweather.domain.location.model.getPlace
import org.breezyweather.domain.location.model.isDaylight
import org.breezyweather.domain.settings.SettingsManager
import org.breezyweather.domain.weather.model.getIndex
import org.breezyweather.domain.weather.model.getName
import org.breezyweather.domain.weather.model.getShortDescription
import org.breezyweather.domain.weather.model.getWeek
import org.breezyweather.domain.weather.model.isToday
import org.breezyweather.remoteviews.Widgets
import org.breezyweather.ui.theme.resource.ResourceHelper
import org.breezyweather.ui.theme.resource.ResourcesProviderFactory
import org.breezyweather.unit.formatting.UnitWidth
import org.breezyweather.unit.temperature.Temperature

class MaterialYouForecastWidgetIMP : AbstractRemoteViewsPresenter() {

    companion object {

        fun isEnabled(context: Context): Boolean {
            return AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, WidgetMaterialYouForecastProvider::class.java)
            ).isNotEmpty()
        }

        fun updateWidgetView(context: Context, location: Location?) {
            AppWidgetManager.getInstance(context).updateAppWidget(
                ComponentName(context, WidgetMaterialYouForecastProvider::class.java),
                buildWeatherWidget(context, location)
            )
        }
    }
}

private class WidgetSize(
    val minWidth: Float,
    val minHeight: Float,
    @field:LayoutRes val layoutId: Int,
    val hours: Int = 0,
    val days: Int = 0,
)

// The launcher shows the closest size that fits the space the user gave the widget
private val widgetSizes = listOf(
    WidgetSize(1f, 1f, R.layout.widget_material_you_forecast_tiny),
    WidgetSize(150f, 48f, R.layout.widget_material_you_forecast_strip),
    WidgetSize(250f, 60f, R.layout.widget_material_you_forecast_wide),
    WidgetSize(140f, 156f, R.layout.widget_material_you_forecast_square),
    WidgetSize(270f, 162f, R.layout.widget_material_you_forecast_medium, hours = 5),
    WidgetSize(330f, 162f, R.layout.widget_material_you_forecast_medium, hours = 6),
    WidgetSize(270f, 280f, R.layout.widget_material_you_forecast_large, hours = 5, days = 4),
    WidgetSize(330f, 280f, R.layout.widget_material_you_forecast_large, hours = 6, days = 4),
    WidgetSize(270f, 360f, R.layout.widget_material_you_forecast_large, hours = 5, days = 6),
    WidgetSize(330f, 360f, R.layout.widget_material_you_forecast_large, hours = 6, days = 6)
)

private fun buildWeatherWidget(
    context: Context,
    location: Location?,
): RemoteViews = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    RemoteViews(
        widgetSizes.associate {
            SizeF(it.minWidth, it.minHeight) to buildRemoteViews(context, location, it)
        }
    )
} else {
    buildRemoteViews(
        context,
        location,
        WidgetSize(0f, 0f, R.layout.widget_material_you_forecast_large, hours = 5, days = 4)
    )
}

@DrawableRes
internal fun getSkyBackground(weatherCode: WeatherCode?, isDaylight: Boolean): Int = when (weatherCode) {
    WeatherCode.THUNDER, WeatherCode.THUNDERSTORM -> R.drawable.widget_sky_storm
    WeatherCode.CLEAR -> if (isDaylight) R.drawable.widget_sky_clear_day else R.drawable.widget_sky_clear_night
    else -> when {
        !isDaylight -> R.drawable.widget_sky_cloudy_night
        weatherCode == WeatherCode.PARTLY_CLOUDY -> R.drawable.widget_sky_clear_day
        weatherCode == WeatherCode.RAIN -> R.drawable.widget_sky_rain_day
        weatherCode == WeatherCode.SNOW ||
            weatherCode == WeatherCode.SLEET ||
            weatherCode == WeatherCode.HAIL -> R.drawable.widget_sky_snow_day
        else -> R.drawable.widget_sky_cloudy_day
    }
}

private fun RemoteViews.setWeatherIcon(
    @IdRes viewId: Int,
    weatherCode: WeatherCode?,
    isDaylight: Boolean,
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
}

private fun buildRemoteViews(
    context: Context,
    location: Location?,
    size: WidgetSize,
): RemoteViews {
    val views = RemoteViews(context.packageName, size.layoutId)

    // Set before the early return: without weather, refresh is what the user needs most
    views.setOnClickPendingIntent(
        R.id.widget_material_you_forecast_refresh,
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetMaterialYouForecastProvider::class.java).apply {
                action = "org.breezyweather.widget.ACTION_REFRESH_WEATHER"
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    )

    val weather = location?.weather ?: return views

    val temperatureUnit = SettingsManager.getInstance(context).getTemperatureUnit(context)
    fun Temperature?.format(): String? = this?.formatMeasure(
        context,
        temperatureUnit,
        valueWidth = UnitWidth.NARROW,
        unitWidth = UnitWidth.NARROW
    )

    views.setInt(
        android.R.id.background,
        "setBackgroundResource",
        getSkyBackground(weather.current?.weatherCode, location.isDaylight)
    )
    views.setOnClickPendingIntent(
        android.R.id.background,
        AbstractRemoteViewsPresenter.getWeatherPendingIntent(
            context,
            location,
            Widgets.MATERIAL_YOU_FORECAST_PENDING_INTENT_CODE_WEATHER
        )
    )

    // Views missing from a smaller layout are skipped by RemoteViews
    views.setWeatherIcon(
        R.id.widget_material_you_forecast_currentIcon,
        weather.current?.weatherCode,
        location.isDaylight
    )
    views.setContentDescription(R.id.widget_material_you_forecast_currentIcon, weather.current?.weatherText)
    views.setTextViewText(R.id.widget_material_you_forecast_city, location.getPlace(context))
    views.setTextViewText(
        R.id.widget_material_you_forecast_currentTemperature,
        weather.current?.temperature?.temperature.format()
    )
    views.setTextViewText(R.id.widget_material_you_forecast_weatherText, weather.current?.weatherText)
    views.setTextViewText(
        R.id.widget_material_you_forecast_highLow,
        listOfNotNull(
            weather.today?.day?.temperature?.temperature.format(),
            weather.today?.night?.temperature?.temperature.format()
        ).joinToString(" / ")
    )
    views.setTextViewText(
        R.id.widget_material_you_forecast_refreshTime,
        weather.base.refreshTime?.getFormattedTime(location, context, context.is12Hour)
    )

    views.setTextViewText(
        R.id.widget_material_you_forecast_aqiOrWind,
        weather.current?.let { current ->
            if (current.airQuality?.isIndexValid == true) {
                context.getString(R.string.air_quality_index_short) +
                    " ${current.airQuality!!.getIndex()} – ${current.airQuality!!.getName(context)}"
            } else {
                current.wind?.getShortDescription(context)
            }
        }
    )

    if (size.hours > 0) {
        // The launcher may reuse the views of the previous update
        views.removeAllViews(R.id.widget_material_you_forecast_hours)
        weather.nextHourlyForecast.take(size.hours).forEach { hourly ->
            views.addView(
                R.id.widget_material_you_forecast_hours,
                RemoteViews(context.packageName, R.layout.widget_material_you_forecast_item_hour).apply {
                    setTextViewText(R.id.widget_material_you_forecast_hour, hourly.date.getHour(location, context))
                    setWeatherIcon(
                        R.id.widget_material_you_forecast_hourIcon,
                        hourly.weatherCode,
                        hourly.isDaylight
                    )
                    setTextViewText(
                        R.id.widget_material_you_forecast_hourTemperature,
                        hourly.temperature?.temperature.format()
                    )
                }
            )
        }
    }

    if (size.days > 0) {
        views.removeAllViews(R.id.widget_material_you_forecast_days)
        weather.dailyForecastStartingToday.take(size.days).forEach { daily ->
            views.addView(
                R.id.widget_material_you_forecast_days,
                RemoteViews(context.packageName, R.layout.widget_material_you_forecast_item_day).apply {
                    setTextViewText(
                        R.id.widget_material_you_forecast_week,
                        if (daily.isToday(location)) {
                            context.getString(R.string.daily_today_short)
                        } else {
                            daily.getWeek(location, context)
                        }
                    )
                    setWeatherIcon(R.id.widget_material_you_forecast_dayIcon, daily.day?.weatherCode, true)
                    setWeatherIcon(R.id.widget_material_you_forecast_nightIcon, daily.night?.weatherCode, false)
                    setTextViewText(
                        R.id.widget_material_you_forecast_dayTemperature,
                        daily.day?.temperature?.temperature.format()
                    )
                    setTextViewText(
                        R.id.widget_material_you_forecast_nightTemperature,
                        daily.night?.temperature?.temperature.format()
                    )
                }
            )
        }
    }

    return views
}
