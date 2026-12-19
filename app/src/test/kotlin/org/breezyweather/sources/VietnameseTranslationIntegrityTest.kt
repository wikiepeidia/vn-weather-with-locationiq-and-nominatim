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

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Verifies that merged Vietnamese resources (main + res_fork overlay) have no
 * placeholder mismatches, known mistranslations, or capitalization regressions.
 */
class VietnameseTranslationIntegrityTest {

    private fun resolveProjectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromApp = File("app", relativePath)
        if (fromApp.exists()) return fromApp
        error("Cannot find $relativePath from ${File(".").absolutePath}")
    }

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            map[el.getAttribute("name")] = el.textContent ?: ""
        }
        return map
    }

    @Test
    fun `res_fork Vietnamese overlay has valid keys, matching placeholders, and fixes known bugs`() {
        val en = parseStrings(resolveProjectFile("src/main/res/values/strings.xml")) +
            parseStrings(resolveProjectFile("src/main/res/values/openweather_strings.xml"))
        val viBase = parseStrings(resolveProjectFile("src/main/res/values-vi/strings.xml"))
        val viFork = parseStrings(resolveProjectFile("src/res_fork/values-vi/strings.xml"))

        // Every override key in res_fork must correspond to a real translatable EN key
        for (key in viFork.keys) {
            withClue("res_fork key '$key' missing from values/strings.xml") {
                en shouldContainKey key
            }
        }

        val mergedVi = viBase + viFork
        val placeholderRegex = Regex("""%(?:\d+\$)?[sd]""")
        val mismatches = mutableListOf<String>()
        for ((key, viVal) in mergedVi) {
            val enVal = en[key] ?: continue
            val enPh = placeholderRegex.findAll(enVal).map { it.value }.toList().sorted()
            val viPh = placeholderRegex.findAll(viVal).map { it.value }.toList().sorted()
            if (enPh != viPh) {
                mismatches += "$key: EN=$enPh VI=$viPh"
            }
        }
        withClue("Placeholder mismatches in merged Vietnamese strings") {
            mismatches.shouldBeEmpty()
        }

        // Spot-check key fixes
        mergedVi["common_weather_text_drizzle_light"] shouldBe "Mưa phùn nhẹ"
        mergedVi["common_weather_text_rain_showers"] shouldBe "Mưa rào"
        mergedVi["common_weather_text_mostly_cloudy"] shouldBe "Nhiều mây"
        mergedVi["visibility_good"] shouldBe "Tốt"
        mergedVi["notification_precipitation_continuing"] shouldBe "Đang có mưa"
        mergedVi["wind_direction_variable"] shouldBe "Thay đổi"
        mergedVi["ephemeris_dawn_at"] shouldBe "Bình minh lúc %s"
        mergedVi["ephemeris_dusk_at"] shouldBe "Hoàng hôn lúc %s"
        mergedVi["openweather_weather_text_sand"] shouldBe "Cát"
        mergedVi["openweather_weather_text_volcanic_ash"] shouldBe "Tro núi lửa"
    }
}
