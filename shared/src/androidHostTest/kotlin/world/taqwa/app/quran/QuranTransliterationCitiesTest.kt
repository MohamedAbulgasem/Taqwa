package world.taqwa.app.quran

import world.taqwa.app.domain.GeoLocation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Malaysia rule (QuranTransliteration) over the bundled city list: a city picked from it is in
 * Malaysia exactly when it is a Malaysian row, whether it was stored with its country or, as an old
 * install stored it, with its zone alone; and with no place stored, of every zone the list names
 * only Malaysia's two stand for Malaysia. Here because it reads the list from the file system, like
 * `ZoneCountriesTest`.
 */
class QuranTransliterationCitiesTest {

    private class Row(val id: Int, val name: String, val countryCode: String, val lat: Double, val lon: Double, val zone: String)

    private val rows: List<Row> by lazy {
        val moduleRelative = File("src/commonMain/composeResources/files/cities.csv")
        val file = if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources/files/cities.csv")
        file.readLines().drop(1).filter { it.isNotBlank() }.map { it.split(",") }
            .map { Row(it[0].toInt(), it[1], it[4], it[5].toDouble(), it[6].toDouble(), it[7]) }
    }

    @Test
    fun `every bundled Malaysian city is in Malaysia and no other city is`() {
        var malaysian = 0
        for (row in rows) {
            val picked = GeoLocation(row.lat, row.lon, row.zone, row.name, row.countryCode, cityId = row.id)
            val expected = row.countryCode == "MY"
            assertEquals(expected, QuranTransliteration.inMalaysia(picked, "Europe/London"), "${row.name} (${row.id})")
            if (expected) malaysian++
        }
        // 303 rows in Asia/Kuala_Lumpur and 52 in Asia/Kuching when this was written.
        assertEquals(355, malaysian)
    }

    @Test
    fun `a city stored without its country is placed by its zone`() {
        for (row in rows) {
            val old = GeoLocation(row.lat, row.lon, row.zone)
            // No other country's city is in either of Malaysia's zones, so the zone alone agrees.
            assertEquals(row.countryCode == "MY", QuranTransliteration.inMalaysia(old, "Europe/London"), "${row.name} (${row.id})")
        }
    }

    @Test
    fun `with no place stored only Malaysia's two zones stand for Malaysia`() {
        val zones = rows.map { it.zone }.toSortedSet()
        val malaysian = zones.filter { QuranTransliteration.inMalaysia(null, it) }
        assertEquals(listOf("Asia/Kuala_Lumpur", "Asia/Kuching"), malaysian)
    }
}
