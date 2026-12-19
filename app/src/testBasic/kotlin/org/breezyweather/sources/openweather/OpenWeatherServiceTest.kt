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

package org.breezyweather.sources.openweather

import android.content.Context
import android.content.SharedPreferences
import breezyweather.domain.location.model.Location
import breezyweather.domain.source.SourceFeature
import breezyweather.domain.weather.reference.WeatherCode
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.breezyweather.R
import org.breezyweather.common.extensions.currentLocale
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import retrofit2.Retrofit
import retrofit2.adapter.rxjava3.RxJava3CallAdapterFactory
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Locale
import java.util.TimeZone

/**
 * Stress tests [OpenWeatherService] against real and hostile/weird JSON payloads,
 * including Vietnamese condition-code mapping and malformed/partial responses.
 */
class OpenWeatherServiceTest {

    private var responder: (Request) -> Pair<Int, String> = { 500 to "" }
    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<SharedPreferences>(relaxed = true)

    private val client: Retrofit.Builder = Retrofit.Builder()
        .client(
            OkHttpClient.Builder().addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    val (code, body) = responder(request)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("test")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            ).build()
        )
        .addConverterFactory(
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                isLenient = false
            }.asConverterFactory("application/json".toMediaType())
        )
        .addCallAdapterFactory(RxJava3CallAdapterFactory.create())

    private val hanoi = Location(
        cityId = "vn-nghia-do",
        latitude = 21.0468,
        longitude = 105.7982,
        timeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh"),
        countryCode = "VN",
        city = "Hà Nội",
        district = "Phường Nghĩa Đô"
    )

    private val viStrings = mapOf(
        R.string.weather_kind_thunderstorm to "Giông bão",
        R.string.common_weather_text_drizzle_light to "Mưa phùn nhẹ",
        R.string.common_weather_text_drizzle to "Mưa phùn",
        R.string.common_weather_text_drizzle_heavy to "Mưa phùn nặng hạt",
        R.string.common_weather_text_rain_light to "Mưa nhỏ",
        R.string.common_weather_text_rain_moderate to "Mưa vừa",
        R.string.common_weather_text_rain_heavy to "Mưa nặng hạt",
        R.string.common_weather_text_rain_freezing to "Mưa lạnh",
        R.string.common_weather_text_rain_showers_light to "Mưa rào nhẹ",
        R.string.common_weather_text_rain_showers to "Mưa rào",
        R.string.common_weather_text_rain_showers_heavy to "Mưa rào nặng hạt",
        R.string.common_weather_text_snow_light to "Tuyết rơi nhẹ",
        R.string.common_weather_text_snow to "Tuyết rơi",
        R.string.common_weather_text_snow_heavy to "Tuyết rơi dày đặc",
        R.string.common_weather_text_rain_snow_mixed to "Mưa và tuyết trộn lẫn",
        R.string.common_weather_text_rain_snow_mixed_light to "Mưa nhẹ và tuyết xen kẽ",
        R.string.common_weather_text_snow_showers_light to "Mưa tuyết nhẹ",
        R.string.common_weather_text_snow_showers to "Mưa tuyết",
        R.string.common_weather_text_snow_showers_heavy to "Mưa tuyết dày đặc",
        R.string.common_weather_text_mist to "Sương mù mỏng",
        R.string.common_weather_text_smoke to "Khói",
        R.string.weather_kind_haze to "Mù khô",
        R.string.common_weather_text_dust to "Bụi",
        R.string.common_weather_text_fog to "Sương mù",
        R.string.openweather_weather_text_sand to "Cát",
        R.string.openweather_weather_text_volcanic_ash to "Tro núi lửa",
        R.string.common_weather_text_squall to "Gió giật",
        R.string.common_weather_text_tornado to "Lốc xoáy",
        R.string.common_weather_text_clear_sky to "Trời trong",
        R.string.common_weather_text_mostly_clear to "Ít mây",
        R.string.common_weather_text_partly_cloudy to "Mây rải rác",
        R.string.common_weather_text_mostly_cloudy to "Nhiều mây",
        R.string.common_weather_text_overcast to "U ám"
    )

    private lateinit var service: OpenWeatherService

    @BeforeEach
    fun setUp() {
        mockkStatic("org.breezyweather.common.extensions.LanguageExtensionsKt")
        every { context.currentLocale } returns Locale.forLanguageTag("vi-VN")
        every { context.getSharedPreferences(any(), any()) } returns prefs
        every { prefs.getString("apikey", null) } returns "test-key"
        every { context.getString(any()) } answers {
            val id = firstArg<Int>()
            viStrings[id] ?: "res#$id"
        }
        service = OpenWeatherService(context, client)
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `maps OWM code 300 to localized light drizzle instead of broken Vietnamese API text`() {
        responder = {
            200 to """
                {
                  "dt": 1766121840,
                  "weather": [
                    {
                      "id": 300,
                      "main": "Drizzle",
                      "description": "ánh sáng cường độ mưa phùn",
                      "icon": "09d"
                    }
                  ],
                  "main": { "temp": 15.0, "feels_like": 14.5, "pressure": 1018, "humidity": 85 },
                  "wind": { "speed": 2.6, "deg": 40 },
                  "clouds": { "all": 90 },
                  "visibility": 6000,
                  "rain": { "1h": 0.25 }
                }
            """.trimIndent()
        }

        val wrapper = service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst()
        val current = wrapper.current.shouldNotBeNull()
        current.weatherText shouldBe "Mưa phùn nhẹ"
        current.weatherCode shouldBe WeatherCode.RAIN
        wrapper.failedFeatures.orEmpty() shouldHaveSize 0
    }

    @Test
    fun `maps shower rain 520-531 and all standard OWM IDs to localized text and non-null weatherCode`() {
        val expected = mapOf(
            200 to ("Giông bão" to WeatherCode.THUNDERSTORM),
            211 to ("Giông bão" to WeatherCode.THUNDER),
            300 to ("Mưa phùn nhẹ" to WeatherCode.RAIN),
            302 to ("Mưa phùn nặng hạt" to WeatherCode.RAIN),
            500 to ("Mưa nhỏ" to WeatherCode.RAIN),
            501 to ("Mưa vừa" to WeatherCode.RAIN),
            502 to ("Mưa nặng hạt" to WeatherCode.RAIN),
            511 to ("Mưa lạnh" to WeatherCode.SLEET),
            520 to ("Mưa rào nhẹ" to WeatherCode.RAIN),
            521 to ("Mưa rào" to WeatherCode.RAIN),
            522 to ("Mưa rào nặng hạt" to WeatherCode.RAIN),
            531 to ("Mưa rào" to WeatherCode.RAIN),
            701 to ("Sương mù mỏng" to WeatherCode.HAZE),
            721 to ("Mù khô" to WeatherCode.HAZE),
            741 to ("Sương mù" to WeatherCode.FOG),
            751 to ("Cát" to WeatherCode.HAZE),
            762 to ("Tro núi lửa" to WeatherCode.HAZE),
            771 to ("Gió giật" to WeatherCode.WIND),
            800 to ("Trời trong" to WeatherCode.CLEAR),
            801 to ("Ít mây" to WeatherCode.PARTLY_CLOUDY),
            802 to ("Mây rải rác" to WeatherCode.PARTLY_CLOUDY),
            803 to ("Nhiều mây" to WeatherCode.CLOUDY),
            804 to ("U ám" to WeatherCode.CLOUDY)
        )

        for ((id, pair) in expected) {
            responder = {
                200 to """{"dt": 1766121840, "weather": [{"id": $id, "main": "EnglishMain", "description": "bad mt"}]}"""
            }
            val current = service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT))
                .blockingFirst()
                .current
                .shouldNotBeNull()
            current.weatherText shouldBe pair.first
            current.weatherCode shouldBe pair.second
        }
    }

    @Test
    fun `hourly forecast uses localized text by condition ID and skips entries with missing dt`() {
        responder = {
            200 to """
                {
                  "list": [
                    {
                      "dt": 1766124000,
                      "weather": [{ "id": 521, "main": "Rain", "description": "mưa rào" }],
                      "main": { "temp": 16.0 }
                    },
                    {
                      "weather": [{ "id": 300, "main": "Drizzle" }]
                    },
                    {
                      "dt": 1766210400,
                      "weather": [{ "id": 803, "main": "Clouds" }],
                      "main": { "temp": 18.0 }
                    }
                  ]
                }
            """.trimIndent()
        }

        val wrapper = service.requestWeather(context, hanoi, listOf(SourceFeature.FORECAST)).blockingFirst()
        val hourly = wrapper.hourlyForecast.shouldNotBeNull()
        hourly shouldHaveSize 2
        hourly[0].weatherText shouldBe "Mưa rào"
        hourly[0].weatherCode shouldBe WeatherCode.RAIN
        hourly[1].weatherText shouldBe "Nhiều mây"
        hourly[1].weatherCode shouldBe WeatherCode.CLOUDY
        wrapper.dailyForecast.shouldNotBeNull() shouldHaveSize 1
    }

    @Test
    fun `survives weird partial and unknown JSON payloads without crashing`() {
        // 1. Missing weather array
        responder = { 200 to """{"dt": 1766121840, "main": {"temp": 20.0}}""" }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current.also {
            it.shouldNotBeNull()
            it.weatherText.shouldBeNull()
            it.weatherCode.shouldBeNull()
        }

        // 2. Empty weather array & empty object inside weather array
        responder = { 200 to """{"dt": 1766121840, "weather": []}""" }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current.also {
            it.shouldNotBeNull()
            it.weatherText.shouldBeNull()
        }

        responder = { 200 to """{"dt": 1766121840, "weather": [{}]}""" }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current.also {
            it.shouldNotBeNull()
            it.weatherText.shouldBeNull()
        }

        // 3. Unknown condition ID falls back to trimmed/capitalized description, then main
        responder = {
            200 to """{"dt": 1766121840, "weather": [{"id": 999, "description": "  tro núi lửa  "}]}"""
        }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current
            .shouldNotBeNull().weatherText shouldBe "Tro núi lửa"

        responder = {
            200 to """{"dt": 1766121840, "weather": [{"id": 999, "description": "   ", "main": "custom"}]}"""
        }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current
            .shouldNotBeNull().weatherText shouldBe "Custom"

        // 4. Empty current object (null dt) yields null current
        responder = { 200 to """{}""" }
        service.requestWeather(context, hanoi, listOf(SourceFeature.CURRENT)).blockingFirst().current.shouldBeNull()
    }

    @Test
    fun `air pollution skips corrupt items and isolates HTML or 429 failures per feature`() {
        responder = { req ->
            when {
                req.url.encodedPath.contains("air_pollution") -> 200 to """
                    {
                      "list": [
                        { "components": { "pm2_5": 10.0 } },
                        { "dt": 1766124000, "components": { "pm2_5": 45.2, "pm10": 80.5 } },
                        { "dt": 1766127600 }
                      ]
                    }
                """.trimIndent()
                req.url.encodedPath.contains("weather") -> 429 to """<html>Rate limit exceeded</html>"""
                else -> 200 to """{}"""
            }
        }

        val wrapper = service.requestWeather(
            context,
            hanoi,
            listOf(SourceFeature.CURRENT, SourceFeature.AIR_QUALITY)
        ).blockingFirst()

        wrapper.current.shouldBeNull()
        wrapper.failedFeatures.orEmpty().containsKey(SourceFeature.CURRENT) shouldBe true
        wrapper.failedFeatures.orEmpty().containsKey(SourceFeature.AIR_QUALITY) shouldBe false
        wrapper.airQuality.shouldNotBeNull().hourlyForecast.shouldNotBeNull() shouldHaveSize 2
    }
}
