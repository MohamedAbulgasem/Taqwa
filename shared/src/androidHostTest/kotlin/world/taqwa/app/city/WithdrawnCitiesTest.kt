package world.taqwa.app.city

import java.io.File
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Holds [WithdrawnCities] to the rows the bundle's builder leaves out (`DROPPED` in
 * `tools/build-city-db.py`): a row dropped there without a row here would leave the phones that
 * picked it showing another place's times under its name (ruling R212), and a row here that the
 * bundle still lists would send its people to pick again for nothing.
 */
class WithdrawnCitiesTest {

    private fun file(vararg candidates: String): File =
        candidates.map { File(it) }.firstOrNull { it.exists() } ?: error("none of ${candidates.toList()} found")

    private val dropped: Set<Int> by lazy {
        val source = file("../tools/build-city-db.py", "tools/build-city-db.py").readText()
        val block = source.substringAfter("DROPPED = {").substringBefore("\n}")
        Regex("""^\s*"(\d+)"\s*:""", RegexOption.MULTILINE).findAll(block).map { it.groupValues[1].toInt() }.toSet()
    }

    private class Listed(val id: Int, val name: String, val region: String, val country: String, val latitude: Double, val longitude: Double)

    private val listed: List<Listed> by lazy {
        file("src/commonMain/composeResources/files/cities.csv", "shared/src/commonMain/composeResources/files/cities.csv")
            .readText().lineSequence().drop(1).filter { it.isNotBlank() }.map { line ->
                val f = line.split(',')
                Listed(f[0].toInt(), f[1], f[2], f[4], f[5].toDouble(), f[6].toDouble())
            }.toList()
    }

    private val bundled: Set<Int> by lazy { listed.map { it.id }.toSet() }

    @Test
    fun `every row the builder drops is withdrawn on the phones that picked it`() {
        assertTrue(dropped.isNotEmpty(), "DROPPED not read from tools/build-city-db.py")
        assertEquals(dropped, WithdrawnCities.rows.map { it.id }.toSet())
    }

    @Test
    fun `no withdrawn row is still in the bundle`() {
        assertEquals(emptyList(), WithdrawnCities.rows.filter { it.id in bundled }.map { it.name })
    }

    @Test
    fun `a withdrawn row is recognised at its stored point by its id and by its name`() {
        fun stored(v: Double) = round(v * 1000.0) / 1000.0
        for (row in WithdrawnCities.rows) {
            assertTrue(WithdrawnCities.picked(row.id, null, stored(row.latitude), stored(row.longitude)), "${row.name} by id")
            assertTrue(WithdrawnCities.picked(null, row.name, stored(row.latitude), stored(row.longitude)), "${row.name} by name")
            assertTrue(WithdrawnCities.picked(row.id, row.name, row.latitude, row.longitude), "${row.name} unrounded")
            assertTrue(!WithdrawnCities.picked(null, null, stored(row.latitude), stored(row.longitude)), "a fix at ${row.name}'s point")
        }
    }

    /** Or the phone would ask for the place again each time its owner picks it. */
    @Test
    fun `no city the list holds reads as withdrawn when it is picked`() {
        fun stored(v: Double) = round(v * 1000.0) / 1000.0
        assertEquals(
            emptyList(),
            listed.filter { WithdrawnCities.picked(it.id, it.name, stored(it.latitude), stored(it.longitude)) }.map { "${it.id} ${it.name}" },
        )
    }

    /**
     * GeoNames has the population of six towns of Pakistan on a village of the same name 165 to 940 km away, so the list held
     * the village under the town's name and the town not at all: whoever picked Kot Ghulam Muhammad in Sindh had Dhuhr 21
     * minutes early. The points here are not GeoNames' but OpenStreetMap's, read on 23 December 2026, to two decimals.
     */
    @Test
    fun `the towns of Pakistan the list had at a village of their name stand where they are`() {
        val towns = listOf(
            Listed(1164988, "Shorkot", "Punjab", "PK", 30.83, 72.08),
            Listed(1177398, "Hadali", "Punjab", "PK", 32.29, 72.19),
            Listed(1170414, "Mehrabpur", "Sindh", "PK", 27.10, 68.42),
            Listed(1179251, "Fazilpur", "Punjab", "PK", 29.29, 70.45),
            Listed(11775180, "Kot Ghulam Muhammad", "Sindh", "PK", 25.29, 69.25),
            // GeoNames' point is by the dam, on Azad Kashmir's side; the houses reach 7 km south of it, into Punjab.
            Listed(1171049, "Mangla", "Azad Kashmir", "PK", 33.07, 73.62),
        )
        for (town in towns) {
            val rows = listed.filter { it.country == "PK" && it.name == town.name }
            assertEquals(listOf(town.id to town.region), rows.map { it.id to it.region }, town.name)
            val off = kilometres(rows.single(), town)
            assertTrue(off < 8.0, "${town.name} stands $off km from the town")
        }
    }

    /** A second row for each stood 63 and 796 km from the town. */
    @Test
    fun `Bahawalnagar and Arifwala are in the list once each`() {
        assertEquals(listOf(1183883), listed.filter { it.country == "PK" && it.name.startsWith("Bahawalnag") }.map { it.id })
        assertEquals(listOf(1184370), listed.filter { it.country == "PK" && it.name.replace(" ", "").equals("Arifwala", true) }.map { it.id })
    }

    private fun kilometres(a: Listed, b: Listed): Double {
        fun rad(degrees: Double) = degrees * PI / 180
        val h = sin(rad(b.latitude - a.latitude) / 2).pow(2) +
            cos(rad(a.latitude)) * cos(rad(b.latitude)) * sin(rad(b.longitude - a.longitude) / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(h))
    }
}
