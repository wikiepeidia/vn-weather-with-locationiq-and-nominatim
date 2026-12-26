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

package org.breezyweather.sources.nominatim

import android.content.Context
import android.content.SharedPreferences
import breezyweather.domain.location.model.LocationAddressInfo
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.breezyweather.BreezyWeather
import org.breezyweather.common.exceptions.InvalidLocationException
import org.breezyweather.common.extensions.currentLocale
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import retrofit2.Retrofit
import retrofit2.adapter.rxjava3.RxJava3CallAdapterFactory
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.Locale

/**
 * Runs the real service against canned HTTP responses, so request parameters, the LocationIQ to
 * Nominatim fallback and the Vietnamese ward parsing are all covered together.
 */
class NominatimServiceFlowTest {

    private val requests = mutableListOf<Request>()
    private var responder: (Request) -> Pair<Int, String> = { 500 to "" }
    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<SharedPreferences>(relaxed = true)

    private val client: Retrofit.Builder = Retrofit.Builder()
        .client(
            OkHttpClient.Builder().addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    requests += request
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
        // Same settings as HttpModule in a debug build, the stricter of the two
        .addConverterFactory(
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                isLenient = false
            }.asConverterFactory("application/json".toMediaType())
        )
        .addCallAdapterFactory(RxJava3CallAdapterFactory.create())

    @BeforeEach
    fun setUp() {
        every { context.getSharedPreferences(any(), any()) } returns prefs
        mockkStatic("org.breezyweather.common.extensions.LanguageExtensionsKt")
        every { any<Context>().currentLocale } returns Locale.forLanguageTag("vi")
        mockkObject(BreezyWeather.Companion)
        every { BreezyWeather.instance } returns mockk(relaxed = true) {
            every { userAgent } returns "Test"
        }
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    private fun service(instance: String? = KEY): NominatimService {
        every { prefs.getString("instance", any()) } returns instance
        every { prefs.getString("locationiq_base_url", any()) } returns null
        return NominatimService(context, client)
    }

    private fun Request.isNominatim() = url.host == "nominatim.openstreetmap.org"
    private fun Request.isLocationIq() = url.host.endsWith("locationiq.com")

    private fun reverse(instance: String? = KEY): List<LocationAddressInfo> =
        service(instance).requestNearestLocation(context, 10.77, 106.70).blockingFirst()

    private fun search(instance: String? = KEY): List<LocationAddressInfo> =
        service(instance).requestLocationSearch(context, "query").blockingFirst()

    private fun place(
        displayName: String,
        countryCode: String = "vn",
        address: String = "",
        topLevel: String = "",
    ): String {
        val extra = if (address.isEmpty()) "" else ", $address"
        return """{ "place_id": 1, $topLevel "lat": "10.77", "lon": "106.70",
            "display_name": ${JsonPrimitive(displayName)},
            "address": { "country": "X", "country_code": "$countryCode"$extra } }"""
    }

    private fun answer(
        locationIq: Pair<Int, String> = 500 to "",
        nominatim: Pair<Int, String> = 500 to "",
    ) {
        responder = { if (it.isNominatim()) nominatim else locationIq }
    }

    // Each display_name must give the same ward through LocationIQ, the rescue and Nominatim alone
    private fun assertWardEverywhere(displayName: String, expected: String) {
        withClue("LocationIQ: $displayName") {
            answer(locationIq = 200 to place(displayName))
            reverse().first().city shouldBe expected
        }
        withClue("Nominatim rescue: $displayName") {
            answer(locationIq = 200 to place(DIRTY), nominatim = 200 to place(displayName))
            reverse().first().city shouldBe expected
        }
        withClue("Nominatim after LocationIQ failure: $displayName") {
            answer(locationIq = 401 to "", nominatim = 200 to place(displayName))
            reverse().first().city shouldBe expected
        }
        withClue("Nominatim without a key: $displayName") {
            answer(nominatim = 200 to place(displayName))
            reverse(instance = null).first().city shouldBe expected
        }
    }

    // ─── The owner's reference addresses ─────────────────────────────────────────

    @Test
    fun `wards - long real address and its theoretical variants`() {
        listOf(
            "Trụ sở Ủy ban Nhân dân Thành phố Hồ Chí Minh, 86, Lê Thánh Tôn, Khu phố 3, Phường Sài Gòn, " +
                "Thành phố Thủ Đức, Thành phố Hồ Chí Minh, 71006, Việt Nam",
            "Trụ sở Ủy ban Nhân dân Phường  Thủ Đức, Phường Sài Gòn ,  Thành phố Thủ Đức, Thành phố Hồ Chí Minh",
            "Phường  Thủ Đức, Phường Sài Gòn , Thành phố Thủ Đức, Thành phố Hồ Chí Minh",
            "Phường Sài Gòn ,  Thành phố Thủ Đức, Thành phố Hồ Chí Minh",
        ).forEach { assertWardEverywhere(it, "Phường Sài Gòn") }
    }

    @Test
    fun `communes - same shapes as wards`() {
        listOf(
            "Trụ sở Ủy ban Nhân dân Huyện Đan Phượng, 12, Đường Tây Sơn, Thôn 3, Xã Ô Diên, " +
                "Huyện Đan Phượng, Thành phố Hà Nội, 13000, Việt Nam",
            "Trụ sở Ủy ban Nhân dân Xã  Đan Phượng, Xã Ô Diên ,  Huyện Đan Phượng, Thành phố Hà Nội",
            "Xã  Đan Phượng, Xã Ô Diên , Huyện Đan Phượng, Thành phố Hà Nội",
        ).forEach { assertWardEverywhere(it, "Xã Ô Diên") }
    }

    @Test
    fun `special zones - same shapes as wards`() {
        listOf(
            "Trụ sở Ủy ban Nhân dân Tỉnh An Giang, 1, Đường Trần Hưng Đạo, Khu phố 3, Đặc khu Phú Quốc, " +
                "Tỉnh An Giang, 92000, Việt Nam",
            "Trụ sở Ủy ban Nhân dân Đặc khu  Côn Đảo, Đặc khu Phú Quốc ,  Tỉnh An Giang",
            "Đặc khu  Côn Đảo, Đặc khu Phú Quốc , Tỉnh An Giang",
        ).forEach { assertWardEverywhere(it, "Đặc khu Phú Quốc") }
    }

    @Test
    fun `rescue - LocationIQ city level answer is replaced by the Nominatim ward`() {
        listOf(
            "Phường Sài Gòn ,  Thành phố Thủ Đức, Thành phố Hồ Chí Minh" to "Phường Sài Gòn",
            "Xã Ô Diên, Huyện Đan Phượng, Thành phố Hà Nội" to "Xã Ô Diên",
            "Đặc khu Phú Quốc, Tỉnh An Giang" to "Đặc khu Phú Quốc",
        ).forEach { (nominatim, expected) ->
            answer(locationIq = 200 to place(DIRTY), nominatim = 200 to place(nominatim))
            reverse().single().city shouldBe expected
        }
    }

    // ─── Outliers ────────────────────────────────────────────────────────────────

    @Test
    fun `outliers - the last ward wins and prefixes must start the part`() {
        mapOf(
            "Xã A, Phường B, Hà Nội" to "Phường B",
            "Phường B, Xã A, Hà Nội" to "Xã A",
            "Đặc khu B, Phường A, Tỉnh X" to "Phường A",
            "Trường THCS Phường Bến Nghé, Phường Sài Gòn, TP" to "Phường Sài Gòn",
            "Công an Xã Ô Diên, Xã Ô Diên, Hà Nội" to "Xã Ô Diên",
            "Chợ Phường 5, Phường 5, Thành phố Hồ Chí Minh" to "Phường 5",
            "Phường Sài Gòn" to "Phường Sài Gòn",
            "PHƯỜNG SÀI GÒN, TP" to "PHƯỜNG SÀI GÒN",
            "phường sài gòn, tp" to "phường sài gòn",
            "Phuong Sai Gon, TP" to "Phuong Sai Gon",
            "Dac khu Phu Quoc, Tinh An Giang" to "Dac khu Phu Quoc",
            "Đặc Khu Phú Quốc, Tỉnh An Giang" to "Đặc Khu Phú Quốc",
            "Số 1，Phường Sài Gòn，TP" to "Phường Sài Gòn",
            "  Phường Sài Gòn  ,TP" to "Phường Sài Gòn",
            "Phường\tSài Gòn, TP" to "Phường\tSài Gòn",
        ).forEach { (displayName, expected) ->
            withClue(displayName) {
                answer(locationIq = 200 to place(displayName))
                reverse().single().city shouldBe expected
            }
        }
    }

    @Test
    fun `outliers - a bare prefix or lookalike is not a ward`() {
        listOf(
            "Phường, Thành phố Huế",
            "Xã, Hà Nội",
            "Đặc khu, Tỉnh An Giang",
            "Phườngsàigòn, TP",
            "Quận 1, Thành phố Hồ Chí Minh",
            "Thị xã Sơn Tây, Hà Nội",
            "Thị trấn Sa Pa, Tỉnh Lào Cai",
            "Thôn Xã Đàn, Hà Nội",
        ).forEach { displayName ->
            withClue(displayName) {
                answer(locationIq = 200 to place(displayName), nominatim = 200 to place("Phường Cứu, Hà Nội"))
                reverse().single().city shouldBe "Phường Cứu"
            }
        }
    }

    @Test
    fun `xa lo, xa cang, road-name lookalikes and decomposed Unicode are handled cleanly`() {
        // Expressway / bus terminal names starting with "Xa " must NOT block zoom=8 / Nominatim rescue
        listOf(
            "Xa lộ Hà Nội, Thành phố Thủ Đức, Thành phố Hồ Chí Minh",
            "Xa lo Ha Noi, Thanh pho Thu Duc, Thanh pho Ho Chi Minh",
            "Xa cảng Miền Tây, Quận Bình Tân, Thành phố Hồ Chí Minh",
            "Xa cang Mien Tay, Ho Chi Minh City",
        ).forEach { lookalike ->
            requests.clear()
            withClue(lookalike) {
                answer(
                    locationIq = 200 to place(lookalike),
                    nominatim = 200 to place("Phường Bình Trưng, Thành phố Hồ Chí Minh")
                )
                reverse().single().city shouldBe "Phường Bình Trưng"
            }
        }

        // A road literally named "Xã Đàn" (when address.road matches and no admin field matches) must NOT block rescue
        requests.clear()
        answer(
            locationIq = 200 to place("Xã Đàn, Quận Đống Đa, Hà Nội", address = """"road": "Xã Đàn""""),
            nominatim = 200 to place("Phường Kim Liên, Hà Nội")
        )
        reverse().single().city shouldBe "Phường Kim Liên"

        // Nominatim-only road result with BOTH top-level `name` (composed or NFD-decomposed) and `address.road`
        // must NOT block zoom=8 ward rescue
        val decomposedRoad = java.text.Normalizer.normalize("Xã Đàn", java.text.Normalizer.Form.NFD)
        listOf("Xã Đàn", decomposedRoad).forEach { roadName ->
            requests.clear()
            val roadDefaultZoom = """{
                "place_id": 236800001, "lat": "21.0168", "lon": "105.8339",
                "name": ${JsonPrimitive(roadName)},
                "display_name": ${JsonPrimitive("$roadName, Quận Đống Đa, Hà Nội, Việt Nam")},
                "address": {"road": "Xã Đàn", "city": "Hà Nội", "country": "Việt Nam", "country_code": "vn"}
            }"""
            val wardZoom8 = place("Phường Kim Liên, Hà Nội", address = """"suburb": "Phường Kim Liên", "city": "Hà Nội"""")
            responder = { req ->
                if (req.url.queryParameter("zoom") == "8") 200 to wardZoom8 else 200 to roadDefaultZoom
            }
            withClue("Nominatim-only road rescue (name=$roadName)") {
                reverse(instance = null).single().city shouldBe "Phường Kim Liên"
                requests.map { it.url.queryParameter("zoom") } shouldBe listOf(null, "8")
                requests.last().header("Accept-Language") shouldBe "vi"
            }
        }

        // Candidate backed by a structured admin field (e.g. suburb/town) matching address.road IS preserved
        requests.clear()
        val adminBackedRoad = """{
            "place_id": 236800002, "lat": "21.0168", "lon": "105.8339",
            "name": ${JsonPrimitive(decomposedRoad)},
            "display_name": ${JsonPrimitive("$decomposedRoad, Hà Nội, Việt Nam")},
            "address": {"road": "Xã Đàn", "suburb": "Xã Đàn", "city": "Hà Nội", "country": "Việt Nam", "country_code": "vn"}
        }"""
        answer(nominatim = 200 to adminBackedRoad)
        reverse(instance = null).single().city shouldBe decomposedRoad
        requests.map { it.url.queryParameter("zoom") } shouldBe listOf(null)

        // Matching road + hamlet keeps the innermost hamlet commune instead of falling back to an earlier ward
        requests.clear()
        answer(
            locationIq = 200 to place(
                "Phường Cũ, Xã Hậu, Hà Nội",
                address = """"road": "Xã Hậu", "hamlet": "Xã Hậu", "city": "Hà Nội""""
            )
        )
        reverse().single().city shouldBe "Xã Hậu"
        requests.count { it.isNominatim() } shouldBe 0

        // Cross-border zoom=8 responses from another country must NOT overwrite a VN LocationIQ result
        // or inject a foreign province into admin1
        requests.clear()
        val dirtyBorderVn = place("Đường biên giới, Việt Nam", address = """"road": "Đường biên giới"""")
        val foreignZoom8 = place(
            "Xã Biên Giới, Foreign Province",
            countryCode = "kh",
            address = """"town": "Xã Biên Giới", "state": "Foreign Province""""
        )
        responder = { req ->
            when {
                req.isLocationIq() && req.url.queryParameter("zoom") == "8" -> 200 to foreignZoom8
                req.isLocationIq() -> 200 to dirtyBorderVn
                req.isNominatim() && req.url.queryParameter("zoom") == "8" -> 200 to foreignZoom8
                else -> 200 to place("Unknown, Foreign Province", countryCode = "kh")
            }
        }
        val borderResult = reverse().single()
        borderResult.countryCode shouldBe "vn"
        borderResult.admin1 shouldBe null

        // Decomposed NFD Unicode is normalized to NFC and matched cleanly
        val decomposed = java.text.Normalizer.normalize("Phường Sài Gòn", java.text.Normalizer.Form.NFD)
        NominatimService.isCleanVnCity(decomposed) shouldBe true
        answer(locationIq = 200 to place("$decomposed, Thành phố Hồ Chí Minh"))
        reverse().single().city shouldBe decomposed
    }

    @Test
    fun `structured fields - used only when display_name has no ward`() {
        answer(
            locationIq = 200 to place(
                "Số 1, Thành phố Thủ Đức",
                address = """"suburb": "Phường Bến Nghé", "hamlet": "Ấp 1", "quarter": "Khu 2""""
            )
        )
        reverse().single().city shouldBe "Phường Bến Nghé"

        answer(locationIq = 200 to place("Số 1, Tỉnh X", address = """"hamlet": "Xã Hậu", "quarter": "Khu 2""""))
        reverse().single().city shouldBe "Xã Hậu"

        answer(locationIq = 200 to place("Số 1, Tỉnh X", address = """"quarter": "Phường Khu""""))
        reverse().single().city shouldBe "Phường Khu"

        answer(locationIq = 200 to place("Phường Sài Gòn, TP", address = """"suburb": "Phường Khác""""))
        reverse().single().city shouldBe "Phường Sài Gòn"
    }

    // ─── Fallback order and what gets sent ───────────────────────────────────────

    @Test
    fun `reverse - a clean LocationIQ answer never calls Nominatim`() {
        answer(locationIq = 200 to place("Phường Sài Gòn, TP"))
        reverse()
        requests.count { it.isNominatim() } shouldBe 0
        requests.single().url.queryParameter("format") shouldBe "json"
        requests.single().url.queryParameter("key") shouldBe KEY
    }

    @Test
    fun `reverse - both dirty keeps LocationIQ exactly as before`() {
        answer(
            locationIq = 200 to place(DIRTY, address = """"city": "Thành phố Thủ Đức""""),
            nominatim = 200 to place("Hà Nội, Việt Nam"),
        )
        reverse().single().city shouldBe null
    }

    @Test
    fun `reverse - Nominatim failure during rescue keeps LocationIQ`() {
        answer(locationIq = 200 to place(DIRTY), nominatim = 500 to "")
        reverse().single().city shouldBe null
    }

    @Test
    fun `reverse - tries both LocationIQ regions, then Nominatim without the key`() {
        answer(locationIq = 401 to "", nominatim = 200 to place("Phường Sài Gòn, TP"))
        reverse().single().city shouldBe "Phường Sài Gòn"

        requests.map { it.url.host } shouldBe listOf(
            "eu1.locationiq.com",
            "us1.locationiq.com",
            "nominatim.openstreetmap.org",
        )
        val nominatim = requests.last().url
        nominatim.queryParameter("format") shouldBe "jsonv2"
        nominatim.queryParameter("key") shouldBe null
    }

    @Test
    fun `reverse - no LocationIQ place at all (open sea) ends in Nominatim, then a clear failure`() {
        answer(locationIq = 404 to """{ "error": "Unable to geocode" }""", nominatim = 200 to paris)
        reverse().single().city shouldBe "Paris"
        requests.map { it.url.host } shouldBe listOf(
            "eu1.locationiq.com",
            "us1.locationiq.com",
            "nominatim.openstreetmap.org",
        )

        answer(locationIq = 404 to """{ "error": "Unable to geocode" }""", nominatim = 500 to "")
        val thrown = runCatching { reverse() }.exceptionOrNull()
        (thrown is InvalidLocationException || thrown?.cause is InvalidLocationException) shouldBe true
    }

    @Test
    fun `reverse - second region answers when the first is down`() {
        responder = { request ->
            when (request.url.host) {
                "eu1.locationiq.com" -> 500 to ""
                else -> 200 to place("Phường Sài Gòn, TP")
            }
        }
        reverse().single().city shouldBe "Phường Sài Gòn"
    }

    @Test
    fun `reverse - outside Vietnam the ward rules do not apply`() {
        answer(
            locationIq = 200 to place(
                "Phường Sài Gòn, Paris, France",
                countryCode = "fr",
                address = """"city": "Paris""""
            )
        )
        reverse().single().city shouldBe "Paris"
    }

    // ─── Search ──────────────────────────────────────────────────────────────────

    @Test
    fun `search - LocationIQ gets format json and the key, and Nominatim is not called`() {
        answer(locationIq = 200 to "[${place("Phường Sài Gòn, TP")}]")
        search().single().city shouldBe "Phường Sài Gòn"

        val url = requests.single().url
        url.host shouldBe "eu1.locationiq.com"
        url.queryParameter("format") shouldBe "json"
        url.queryParameter("key") shouldBe KEY
    }

    @Test
    fun `search - the real LocationIQ shape parses, including a quoted place_id`() {
        answer(
            locationIq = 200 to """[{
                "place_id": "332768218", "licence": "x", "osm_type": "relation", "osm_id": "1",
                "boundingbox": ["1", "2", "3", "4"], "lat": "10.77", "lon": "106.70",
                "display_name": "Trụ sở, 86, Lê Thánh Tôn, Phường Sài Gòn, Thành phố Hồ Chí Minh, Việt Nam",
                "class": "office", "type": "government", "importance": 0.5,
                "address": { "name": "Trụ sở", "city": "Thành phố Hồ Chí Minh", "country": "Việt Nam",
                    "country_code": "vn" }
            }]"""
        )
        val result = search().single()
        result.city shouldBe "Phường Sài Gòn"
        result.cityCode shouldBe "332768218"
    }

    @Test
    fun `search - a result with no ward and no name still has a city`() {
        answer(
            locationIq = 200 to "[" +
                place("Hà Nội, Việt Nam", address = """"city": "Hà Nội"""") + "," +
                place("Tỉnh An Giang, Việt Nam", address = """"state": "Tỉnh An Giang"""") + "]"
        )
        search().map { it.city } shouldBe listOf("Hà Nội", "Tỉnh An Giang")
    }

    @Test
    fun `reverse - no ward never shows a POI or house number from display_name`() {
        answer(
            locationIq = 200 to place(
                "Trường THCS Tân Lập, 86, Thôn Bình Minh, Huyện Cai Lậy, Tỉnh Tiền Giang",
                address = """"village": "Thôn Bình Minh", "city": "Xã Cũ""""
            ),
            nominatim = 200 to place("Phường Mới, Tỉnh X"),
        )
        // A clean-looking address.city must not skip the rescue
        reverse().single().city shouldBe "Phường Mới"

        answer(
            locationIq = 200 to place("Trường THCS Tân Lập, 86, Thôn Bình Minh", address = """"village": "Thôn Bình Minh""""),
            nominatim = 500 to "",
        )
        val result = reverse().single()
        result.city shouldBe null
        result.district shouldBe "Thôn Bình Minh"
    }

    @Test
    fun `search - an existing name keeps priority in Vietnam, as with Nominatim before`() {
        answer(
            nominatim = 200 to "[" +
                place("Hà Nội, Việt Nam", topLevel = """"name": "Hà Nội", """, address = """"city": "Khác"""") + "]"
        )
        search(instance = null).single().city shouldBe "Hà Nội"
    }

    @Test
    fun `search - falls back to Nominatim with jsonv2 and no key`() {
        answer(locationIq = 400 to "", nominatim = 200 to "[${place("Phường Sài Gòn, TP")}]")
        search().single().city shouldBe "Phường Sài Gòn"

        requests.count { it.isLocationIq() } shouldBe 2
        val nominatim = requests.last().url
        nominatim.host shouldBe "nominatim.openstreetmap.org"
        nominatim.queryParameter("format") shouldBe "jsonv2"
        nominatim.queryParameter("key") shouldBe null
    }

    @Test
    fun `search - without a key only Nominatim is used`() {
        answer(nominatim = 200 to "[${place("Xã Ô Diên, Hà Nội")}]")
        search(instance = null).single().city shouldBe "Xã Ô Diên"
        requests.single().isNominatim() shouldBe true
    }

    // ─── Other countries: LocationIQ first, then Nominatim, with upstream's mapping ────

    private val paris = place(
        "Quartier Saint-Merri, Paris 4e Arrondissement, Paris, Pháp",
        countryCode = "fr",
        address = """"suburb": "Paris 4e Arrondissement", "city": "Paris""""
    )

    @Test
    fun `other countries - Nominatim is asked and its upstream-mapped answer wins`() {
        answer(
            locationIq = 200 to place("LIQ", countryCode = "fr", address = """"city": "From LocationIQ""""),
            nominatim = 200 to paris,
        )
        val result = reverse().single()
        result.city shouldBe "Paris"
        result.district shouldBe "Paris 4e Arrondissement"
        requests.map { it.url.host } shouldBe listOf("eu1.locationiq.com", "nominatim.openstreetmap.org")
    }

    @Test
    fun `other countries - LocationIQ keeps the address alive when Nominatim is unreachable`() {
        answer(locationIq = 200 to paris, nominatim = 500 to "")
        val result = reverse().single()
        result.city shouldBe "Paris"
        result.district shouldBe "Paris 4e Arrondissement"
    }

    @Test
    fun `other countries - LocationIQ is kept when Nominatim has no city`() {
        answer(locationIq = 200 to paris, nominatim = 200 to place("Somewhere", countryCode = "fr"))
        reverse().single().city shouldBe "Paris"
    }

    @Test
    fun `other countries - LocationIQ failure falls back to Nominatim`() {
        answer(locationIq = 401 to "", nominatim = 200 to paris)
        val result = reverse().single()
        result.city shouldBe "Paris"
        result.district shouldBe "Paris 4e Arrondissement"
        requests.last().url.queryParameter("key") shouldBe null
    }

    @Test
    fun `other countries - unusable LocationIQ answer falls back to Nominatim`() {
        listOf(
            place("Somewhere", countryCode = "fr"),
            """{ "place_id": 1, "lat": "1", "lon": "2", "display_name": "No address at all" }""",
        ).forEach { unusable ->
            answer(locationIq = 200 to unusable, nominatim = 200 to paris)
            reverse().single().city shouldBe "Paris"
        }
    }

    @Test
    fun `other countries - both unusable keeps what LocationIQ knows`() {
        answer(locationIq = 200 to place("Somewhere", countryCode = "fr"), nominatim = 500 to "")
        reverse().single().countryCode shouldBe "FR"
    }

    @Test
    fun `other countries - upstream's order is village, town, city`() {
        answer(
            locationIq = 200 to place(
                "X",
                countryCode = "fr",
                address = """"village": "V", "town": "T", "city": "C", "neighbourhood": "N", "suburb": "S""""
            )
        )
        val result = reverse().single()
        result.city shouldBe "V"
        result.district shouldBe "N"
    }

    // ─── Hung Yen post-2025 admin reform & fallback stress tests (Issue #6) ─────

    @Test
    fun `hung yen - LocationIQ zoom=8 rescues motorway without calling Nominatim`() {
        val motorwayZoom18 = """{
            "place_id": "238569205", "lat": "20.8471313", "lon": "106.0841152",
            "display_name": "Đường cao tốc Hà Nội - Hải Phòng, 17406, Việt Nam",
            "address": {
                "road": "Đường cao tốc Hà Nội - Hải Phòng",
                "postcode": "17406", "country": "Việt Nam", "country_code": "vn"
            }
        }"""
        val communeZoom8 = """{
            "place_id": "238261850", "lat": "20.8690268", "lon": "106.1103528",
            "display_name": "Xã Phạm Ngũ Lão, 17427, Việt Nam",
            "address": {
                "town": "Xã Phạm Ngũ Lão",
                "postcode": "17427", "country": "Việt Nam", "country_code": "vn"
            }
        }"""
        responder = { req ->
            when {
                req.isLocationIq() && req.url.queryParameter("zoom") == "8" -> 200 to communeZoom8
                req.isLocationIq() -> 200 to motorwayZoom18
                else -> 500 to "" // Nominatim unreachable (ISP reset)
            }
        }

        val info = service().requestNearestLocation(context, 20.8471313, 106.0841152).blockingFirst().single()
        info.city shouldBe "Xã Phạm Ngũ Lão"
        requests.count { it.isNominatim() } shouldBe 0
        requests.map { it.url.queryParameter("zoom") } shouldBe listOf(null, "8")
    }

    @Test
    fun `hung yen - falls back to Nominatim zoom=8 when LocationIQ zoom=8 is stale or rate-limited`() {
        val hyDirtyCases = listOf(
            // Issue #6 exact coordinate: motorway with no ward or province at zoom=18
            Triple(
                """{"place_id":238569205,"lat":"20.8471313","lon":"106.0841152","name":"Đường cao tốc Hà Nội - Hải Phòng","display_name":"Đường cao tốc Hà Nội - Hải Phòng, 17406, Việt Nam","address":{"road":"Đường cao tốc Hà Nội - Hải Phòng","postcode":"17406","country":"Việt Nam","country_code":"vn"}}""",
                """{"place_id":238261850,"lat":"20.8690268","lon":"106.1103528","name":"Xã Phạm Ngũ Lão","display_name":"Xã Phạm Ngũ Lão, 17427, Việt Nam","address":{"town":"Xã Phạm Ngũ Lão","postcode":"17427","country":"Việt Nam","country_code":"vn"}}""",
                "Xã Phạm Ngũ Lão"
            ),
            // TP Hung Yen: suburb=Minh Khai + locality=Tỉnh Hưng Yên at zoom=18, Phường Phố Hiến at zoom=8
            Triple(
                """{"place_id":239480680,"lat":"20.6464","lon":"106.0511","name":"Tòa án nhân dân khu vực 1 - Hưng Yên","display_name":"Tòa án nhân dân khu vực 1 - Hưng Yên, 79, Đường Trưng Trắc, Tỉnh Hưng Yên, Minh Khai, 17123, Việt Nam","address":{"road":"Đường Trưng Trắc","locality":"Tỉnh Hưng Yên","suburb":"Minh Khai","postcode":"17123","country":"Việt Nam","country_code":"vn"}}""",
                """{"place_id":239479900,"lat":"20.6625669","lon":"106.0584835","name":"Phường Phố Hiến","display_name":"Phường Phố Hiến, Hiến Nam, Liên Phương, 17123, Việt Nam","address":{"city":"Phường Phố Hiến","suburb":"Hiến Nam","village":"Liên Phương","postcode":"17123","country":"Việt Nam","country_code":"vn"}}""",
                "Phường Phố Hiến"
            ),
            // Van Giang: village=D at zoom=18, Xã Văn Giang at zoom=8
            Triple(
                """{"place_id":236250875,"lat":"20.9333","lon":"105.9333","name":"","display_name":"D, 17656, Việt Nam","address":{"village":"D","postcode":"17656","country":"Việt Nam","country_code":"vn"}}""",
                """{"place_id":238261901,"lat":"20.9330","lon":"105.9332","name":"Xã Văn Giang","display_name":"Xã Văn Giang, Đan Kim, 17656, Việt Nam","address":{"town":"Xã Văn Giang","postcode":"17656","country":"Việt Nam","country_code":"vn"}}""",
                "Xã Văn Giang"
            ),
            // An Thi: postcode-only empty name at zoom=18, Xã Ân Thi at zoom=8
            Triple(
                """{"place_id":238838496,"lat":"20.8260","lon":"106.0910","name":"","display_name":"17406, Việt Nam","address":{"postcode":"17406","country":"Việt Nam","country_code":"vn"}}""",
                """{"place_id":238838497,"lat":"20.8265","lon":"106.0905","name":"Xã Ân Thi","display_name":"Xã Ân Thi, 17406, Việt Nam","address":{"town":"Xã Ân Thi","postcode":"17406","country":"Việt Nam","country_code":"vn"}}""",
                "Xã Ân Thi"
            ),
            // My Hao: Bần Yên Nhân at zoom=18, Xã Nguyễn Văn Linh at zoom=8
            Triple(
                """{"place_id":238813565,"lat":"20.9325","lon":"106.0567","name":"","display_name":"Bần Yên Nhân, Thuận Thành, Thanh Xã, 17519, Việt Nam","address":{"suburb":"Bần Yên Nhân","city":"Thuận Thành","village":"Thanh Xã","postcode":"17519","country":"Việt Nam","country_code":"vn"}}""",
                """{"place_id":238813566,"lat":"20.9319","lon":"106.0566","name":"Xã Nguyễn Văn Linh","display_name":"Xã Nguyễn Văn Linh, Thuận Thành, Liêu Trung, 17707, Việt Nam","address":{"town":"Xã Nguyễn Văn Linh","postcode":"17707","country":"Việt Nam","country_code":"vn"}}""",
                "Xã Nguyễn Văn Linh"
            )
        )

        hyDirtyCases.forEach { (dirtyZoom18, cleanZoom8, expected) ->
            // Case A: LocationIQ zoom=8 rate-limited (429) -> Nominatim zoom=8 rescues
            requests.clear()
            responder = { req ->
                when {
                    req.isLocationIq() && req.url.queryParameter("zoom") == "8" -> 429 to """{"error":"Rate Limited"}"""
                    req.isLocationIq() -> 200 to dirtyZoom18
                    req.isNominatim() && req.url.queryParameter("zoom") == "8" -> 200 to cleanZoom8
                    else -> 200 to dirtyZoom18
                }
            }
            withClue("LIQ 429 on zoom=8 -> Nominatim rescue ($expected)") {
                reverse().single().city shouldBe expected
                requests.last().isNominatim() shouldBe true
                requests.last().url.queryParameter("zoom") shouldBe "8"
            }

            // Case B: LocationIQ fails completely (401) -> Nominatim default is dirty -> Nominatim zoom=8 rescues
            requests.clear()
            responder = { req ->
                when {
                    req.isLocationIq() -> 401 to ""
                    req.isNominatim() && req.url.queryParameter("zoom") == "8" -> 200 to cleanZoom8
                    else -> 200 to dirtyZoom18
                }
            }
            withClue("LIQ 401 -> Nominatim default+zoom=8 rescue ($expected)") {
                reverse().single().city shouldBe expected
            }

            // Case C: No LocationIQ key (Nominatim-only) -> Nominatim default is dirty -> Nominatim zoom=8 rescues
            requests.clear()
            responder = { req ->
                if (req.url.queryParameter("zoom") == "8") 200 to cleanZoom8 else 200 to dirtyZoom18
            }
            withClue("Nominatim-only zoom=8 rescue ($expected)") {
                reverse(instance = null).single().city shouldBe expected
            }
        }
    }

    @Test
    fun `reverse - HTTP 200 Unable to geocode falls back cleanly instead of throwing parse error`() {
        val unable = """{"error":"Unable to geocode"}"""
        // LocationIQ returns HTTP 200 error -> falls back to Nominatim
        answer(locationIq = 200 to unable, nominatim = 200 to place("Xã Phạm Ngũ Lão, Việt Nam"))
        reverse().single().city shouldBe "Xã Phạm Ngũ Lão"

        // Both return HTTP 200 error -> throws InvalidLocationException (not SerializationException)
        answer(locationIq = 200 to unable, nominatim = 200 to unable)
        val thrown = runCatching { reverse() }.exceptionOrNull()
        (thrown is InvalidLocationException || thrown?.cause is InvalidLocationException) shouldBe true

        // Nominatim-only returns HTTP 200 error -> throws InvalidLocationException
        answer(nominatim = 200 to unable)
        val nomThrown = runCatching { reverse(instance = null) }.exceptionOrNull()
        (nomThrown is InvalidLocationException || nomThrown?.cause is InvalidLocationException) shouldBe true
    }

    @Test
    fun `hung yen - locality province populates admin1 and empty LocationIQ search falls back to Nominatim`() {
        // Hung Yen province uses address.locality instead of address.state
        answer(
            locationIq = 200 to """{
                "place_id": "239480680", "lat": "20.6464", "lon": "106.0511",
                "display_name": "Phường Phố Hiến, Tỉnh Hưng Yên, Việt Nam",
                "address": {"locality": "Tỉnh Hưng Yên", "country": "Việt Nam", "country_code": "vn"}
            }"""
        )
        val info = reverse().single()
        info.city shouldBe "Phường Phố Hiến"
        info.admin1 shouldBe "Tỉnh Hưng Yên"

        // LocationIQ search returns empty [] -> falls back to Nominatim
        requests.clear()
        answer(
            locationIq = 200 to "[]",
            nominatim = 200 to """[{
                "place_id": 239334499, "lat": "20.6063637", "lon": "106.2841969",
                "display_name": "Tỉnh Hưng Yên, Việt Nam",
                "address": {"locality": "Tỉnh Hưng Yên", "country": "Việt Nam", "country_code": "vn"}
            }]"""
        )
        val searchResult = search().single()
        searchResult.city shouldBe "Tỉnh Hưng Yên"
        searchResult.admin1 shouldBe "Tỉnh Hưng Yên"
        requests.last().isNominatim() shouldBe true
    }

    @Test
    fun `ultra stress - nested POI + multiple wards + abolished cities normalize identically on LocationIQ and Nominatim`() {
        val cases = listOf(
            // People's Committee of Ward A, Ward B, Commune C, City X -> Commune C
            "Ủy ban nhân dân Phường A, Phường B, Xã C, Thành phố X, Việt Nam" to "Xã C",
            "Trụ sở UBND Phường 1, Phường Bến Nghé, Phường Sài Gòn, Thành phố Thủ Đức, Thành phố Hồ Chí Minh, 71006, Việt Nam" to "Phường Sài Gòn",
            // Ward B, City C, City D (abolished Thu Duc City + Saigon) -> Ward B
            "Phường B, Thành phố C, Thành phố D, Việt Nam" to "Phường B",
            "Phường Bình Trưng, Thành phố Thủ Đức, Thành phố Hồ Chí Minh, 71322, Việt Nam" to "Phường Bình Trưng",
            "Phường Tăng Nhơn Phú, Thành phố Thủ Đức, Thành phố Hồ Chí Minh, Việt Nam" to "Phường Tăng Nhơn Phú",
            "Phường An Khánh, Thành phố Thủ Đức, Thành phố Hồ Chí Minh, Việt Nam" to "Phường An Khánh",
            "Phường Long Bình, Thành phố Thủ Đức, Thành phố Hồ Chí Minh, Việt Nam" to "Phường Long Bình",
            // Old commune + new ward (Lang Son real case)
            "Xã Mai Pha, Phường Đông Kinh, Thành phố Lạng Sơn, Tỉnh Lạng Sơn, Việt Nam" to "Phường Đông Kinh",
            // Old ward + new special zone
            "Phường Dương Đông, Đặc khu Phú Quốc, Tỉnh An Giang, Việt Nam" to "Đặc khu Phú Quốc",
            // Duplicate wards & messy whitespace/punctuation
            "  Phường An Lạc , Phường An Lạc ， Thành phố Hồ Chí Minh " to "Phường An Lạc",
        )

        cases.forEach { (displayName, expected) ->
            // 1. LocationIQ shape (quoted place_id, no top-level name)
            val liqJson = """{
                "place_id": "257073100", "lat": "10.7765867", "lon": "106.7009177",
                "display_name": ${JsonPrimitive(displayName)},
                "address": { "city": "Thành phố Thủ Đức", "state": "Thành phố Hồ Chí Minh", "country": "Việt Nam", "country_code": "vn" }
            }"""
            // 2. Nominatim jsonv2 shape (numeric place_id, noisy top-level POI name)
            val nomJson = """{
                "place_id": 257073100, "name": "Trụ sở Ủy ban Nhân dân", "lat": "10.7765867", "lon": "106.7009177",
                "display_name": ${JsonPrimitive(displayName)},
                "address": { "city": "Thành phố Thủ Đức", "state": "Thành phố Hồ Chí Minh", "country": "Việt Nam", "country_code": "vn" }
            }"""

            withClue("LIQ vs NOM parity: $displayName") {
                answer(locationIq = 200 to liqJson)
                val liqOut = reverse().single()

                answer(locationIq = 401 to "", nominatim = 200 to nomJson)
                val nomFallbackOut = reverse().single()

                answer(nominatim = 200 to nomJson)
                val nomOnlyOut = reverse(instance = null).single()

                liqOut.city shouldBe expected
                nomFallbackOut.city shouldBe expected
                nomOnlyOut.city shouldBe expected
                liqOut.district shouldBe null
                nomFallbackOut.district shouldBe null
                nomOnlyOut.district shouldBe null
            }
        }
    }

    @Test
    fun `ultra stress - English device locale rescues Vietnam wards using Accept-Language vi on zoom=8`() {
        every { any<Context>().currentLocale } returns Locale.US

        val enDirtyCases = listOf(
            Triple(
                """{"place_id":"257073100","lat":"10.7766","lon":"106.7009","display_name":"Ho Chi Minh City Hall, 86, Le Thanh Ton Street, Khu phố 3, Saigon, Ho Chi Minh City, 71006, Vietnam","address":{"suburb":"Saigon","city":"Ho Chi Minh City","country":"Vietnam","country_code":"vn"}}""",
                """{"place_id":"257073101","lat":"10.7766","lon":"106.7009","display_name":"Phường Sài Gòn, Thành phố Hồ Chí Minh, 71016, Việt Nam","address":{"suburb":"Phường Sài Gòn","city":"Thành phố Hồ Chí Minh","country":"Việt Nam","country_code":"vn"}}""",
                "Phường Sài Gòn"
            ),
            Triple(
                """{"place_id":"238569205","lat":"20.8471","lon":"106.0841","display_name":"Hanoi - Haiphong Expressway, 17406, Vietnam","address":{"road":"Hanoi - Haiphong Expressway","country":"Vietnam","country_code":"vn"}}""",
                """{"place_id":"238261850","lat":"20.8690","lon":"106.1104","display_name":"Xã Phạm Ngũ Lão, 17427, Việt Nam","address":{"town":"Xã Phạm Ngũ Lão","country":"Việt Nam","country_code":"vn"}}""",
                "Xã Phạm Ngũ Lão"
            ),
            Triple(
                """{"place_id":"236833751","lat":"21.0468","lon":"105.7982","display_name":"Nghia Do village, Nghia Do Ward, Hà Nội, 11307, Vietnam","address":{"suburb":"Nghia Do Ward","city":"Hà Nội","country":"Vietnam","country_code":"vn"}}""",
                """{"place_id":"236833752","lat":"21.0468","lon":"105.7982","display_name":"Phường Nghĩa Đô, Hà Nội, 11307, Việt Nam","address":{"suburb":"Phường Nghĩa Đô","city":"Hà Nội","country":"Việt Nam","country_code":"vn"}}""",
                "Phường Nghĩa Đô"
            ),
            Triple(
                """{"place_id":"254972604","lat":"10.2898","lon":"103.9839","display_name":"Khu Tượng Cửa Dương, Phú Quốc, An Giang Province, 92516, Vietnam","address":{"quarter":"Khu Tượng Cửa Dương","city":"Phú Quốc","country":"Vietnam","country_code":"vn"}}""",
                """{"place_id":"254972605","lat":"10.2898","lon":"103.9839","display_name":"Đặc khu Phú Quốc, Tỉnh An Giang, 92516, Việt Nam","address":{"city":"Đặc khu Phú Quốc","state":"Tỉnh An Giang","country":"Việt Nam","country_code":"vn"}}""",
                "Đặc khu Phú Quốc"
            ),
        )

        enDirtyCases.forEach { (enDirty, viZoom8, expected) ->
            // 1. LocationIQ rescues via zoom=8 with Accept-Language: vi
            requests.clear()
            responder = { req ->
                if (req.isLocationIq() && req.url.queryParameter("zoom") == "8" && req.header("Accept-Language") == "vi") {
                    200 to viZoom8
                } else if (req.isLocationIq()) {
                    200 to enDirty
                } else {
                    500 to ""
                }
            }
            withClue("EN locale LIQ zoom=8+vi rescue ($expected)") {
                reverse().single().city shouldBe expected
                requests.count { it.isNominatim() } shouldBe 0
            }

            // 2. Nominatim-only rescues via zoom=8 with Accept-Language: vi
            requests.clear()
            responder = { req ->
                if (req.url.queryParameter("zoom") == "8" && req.header("Accept-Language") == "vi") {
                    200 to viZoom8
                } else {
                    200 to enDirty
                }
            }
            withClue("EN locale Nominatim-only zoom=8+vi rescue ($expected)") {
                reverse(instance = null).single().city shouldBe expected
            }
        }
    }

    @Test
    fun `ultra stress - hostile and malformed JSON payloads never crash the parser`() {
        val hostilePayloads = listOf(
            """{}""",
            """{"address":{}}""",
            """{"address":{"country_code":""}}""",
            """{"place_id":999999999999,"lat":"NaN","lon":"inf","display_name":",,, , ","address":{"country_code":"vn"}}""",
            """{"display_name":"","name":"   ","address":{"country":"Việt Nam","country_code":"vn"}}""",
            """{"error":"Unable to geocode"}""",
        )

        hostilePayloads.forEach { payload ->
            withClue("Hostile payload: $payload") {
                answer(
                    locationIq = 200 to payload,
                    nominatim = 200 to place("Phường Sài Gòn, Thành phố Hồ Chí Minh")
                )
                reverse().single().city shouldBe "Phường Sài Gòn"
            }
        }
    }

    // ─── Real LocationIQ responses, recorded with the owner's key ────────────────

    private val recorded by lazy {
        Json.parseToJsonElement(
            javaClass.getResource("/nominatim/locationiq_live_responses.json")!!.readText()
        ).jsonObject
    }

    @Test
    fun `recorded - every real reverse response gives the expected place`() {
        recorded.getValue("reverse").jsonArray.map { it.jsonObject }.forEach { entry ->
            withClue(entry.getValue("label").jsonPrimitive.content) {
                val label = entry.getValue("label").jsonPrimitive.content
                answer(locationIq = 200 to entry.getValue("response").toString())
                requests.clear()
                reverse().single().city shouldBe entry.getValue("expected").jsonPrimitive.content
                // Only places abroad ask Nominatim: every Vietnamese one here has a ward
                requests.count { it.isNominatim() } shouldBe if (label == "outlier-paris") 1 else 0
            }
        }
    }

    @Test
    fun `recorded - every real search response gives the expected place`() {
        recorded.getValue("search").jsonArray.map { it.jsonObject }.forEach { entry ->
            withClue(entry.getValue("label").jsonPrimitive.content) {
                answer(locationIq = 200 to entry.getValue("response").toString())
                search().first().city shouldBe entry.getValue("expected").jsonPrimitive.content
            }
        }
    }

    private companion object {
        const val KEY = "pk.test"
        const val DIRTY = "Thành phố Thủ Đức, Thành phố Hồ Chí Minh"
    }
}
