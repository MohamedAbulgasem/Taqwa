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
            assertTrue(!WithdrawnCities.picked(null, null, stored(row.latitude), stored(row.longitude)), "a place with neither at ${row.name}'s point")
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

    /**
     * The same mistake in the rest of the world: every town whose people the list had at another place, by its own row, at a
     * point that is not the list's own source's: OpenStreetMap's or Wikidata's, read on 23 December 2026, to two decimals.
     */
    @Test
    fun `the towns of the world the list had at another place stand where they are`() {
        val rows = listed.associateBy { it.id }
        val towns = TOWNS.trimIndent().trim().lines().map { line ->
            val (id, country, latitude, longitude, name) = line.split(' ', limit = 5)
            Listed(id.toInt(), name, "", country, latitude.toDouble(), longitude.toDouble())
        }
        assertEquals(87, towns.map { it.id }.toSet().size)
        val wrong = towns.mapNotNull { town ->
            val row = rows[town.id] ?: return@mapNotNull "${town.name} is not in the list"
            val off = kilometres(row, town)
            if (row.name == town.name && row.country == town.country && off < 8.0) null
            else "${town.name}, ${town.country}: ${row.name}, ${row.country}, $off km off"
        }
        assertEquals(emptyList(), wrong)
    }

    /** Dungu and Lukula were each listed at a place in the other of Congo's two time zones. */
    @Test
    fun `a town in another time zone than the row it replaces has its own`() {
        val zones = file("src/commonMain/composeResources/files/cities.csv", "shared/src/commonMain/composeResources/files/cities.csv")
            .readLines().drop(1).map { it.split(',') }.associate { it[0].toInt() to it[7] }
        assertEquals("Africa/Lubumbashi", zones[216962], "Dungu")
        assertEquals("Africa/Kinshasa", zones[2313366], "Lukula")
        assertEquals("America/Argentina/Buenos_Aires", zones[3433359], "Ituzaingó of Buenos Aires")
        assertEquals("America/Argentina/Cordoba", zones[3433360], "Ituzaingó of Corrientes")
    }

    /** A row that moved is the same row: its people are not asked again, they are read at the town. */
    @Test
    fun `every row the builder moves is read at its town on the phones that picked it`() {
        fun stored(v: Double) = round(v * 1000.0) / 1000.0
        val source = file("../tools/build-city-db.py", "tools/build-city-db.py").readText()
        val moved = Regex("""^\s*"(\d+)"\s*:""", RegexOption.MULTILINE)
            .findAll(source.substringAfter("\nMOVED_ROWS = {").substringBefore("\n}")).map { it.groupValues[1].toInt() }.toSet()
        assertTrue(moved.isNotEmpty(), "MOVED_ROWS not read from tools/build-city-db.py")
        assertEquals(moved, WithdrawnCities.movedRows.map { it.id }.toSet())
        for (row in WithdrawnCities.movedRows) {
            val town = listed.single { it.id == row.id }
            assertEquals(town.name, row.name)
            assertEquals(town.latitude to town.longitude, row.townLatitude to row.townLongitude, row.name)
            assertEquals(row, WithdrawnCities.moved(row.name, stored(row.latitude), stored(row.longitude)), row.name)
            assertEquals(null, WithdrawnCities.moved(null, stored(row.latitude), stored(row.longitude)), "a place with no name at ${row.name}'s old point")
            assertEquals(null, WithdrawnCities.moved(row.name, stored(town.latitude), stored(town.longitude)), "${row.name} picked since")
            assertTrue(!WithdrawnCities.picked(row.id, row.name, stored(row.latitude), stored(row.longitude)), "${row.name} is asked for")
        }
    }

    private fun kilometres(a: Listed, b: Listed): Double {
        fun rad(degrees: Double) = degrees * PI / 180
        val h = sin(rad(b.latitude - a.latitude) / 2).pow(2) +
            cos(rad(a.latitude)) * cos(rad(b.latitude)) * sin(rad(b.longitude - a.longitude) / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(h))
    }

    private companion object {
        /** GeoNames id, country, latitude, longitude, name. */
        const val TOWNS = """
            3351784 AO -12.19 15.86 Bailundo
            876482 AO -11.91 22.92 Cazombo
            7669378 AO -7.70 21.37 Nzagi
            3433359 AR -34.66 -58.67 Ituzaingó
            12035902 AR -26.99 -54.49 San Vicente
            7480616 BD 23.00 89.83 Gopālganj
            2365800 BJ 10.33 1.69 Kouandé
            11962383 BR -23.55 -46.58 Agua Rasa
            6316346 BR 2.99 -61.31 Alto Alegre
            6316653 BR -3.78 -49.57 Breu Branco
            3403943 BR -9.40 -36.15 Cajueiro
            3393051 BR -6.56 -47.45 Estreito
            3463761 BR -29.50 -51.97 Estrela
            3456485 BR -12.63 -38.99 Muritiba
            6317801 BR -4.25 -49.95 Novo Repartimento
            3387305 BR -9.46 -40.82 Sobradinho
            3388988 BR -6.49 -37.45 São Bento
            6318423 BR -21.47 -41.12 São Francisco de Itabapoana
            3465813 BR -12.96 -38.61 Vera Cruz
            216962 CD 3.62 28.57 Dungu
            12278153 CD -2.56 26.62 Kalima
            2313366 CD -5.40 12.95 Lukula
            204909 CD -6.23 23.75 Tshilenge
            2257174 CG -4.27 14.36 Mindouli
            3688566 CO 9.98 -73.89 Bosconia
            3688451 CO 3.88 -77.03 Buenaventura
            9408360 CO 4.63 -74.46 La Mesa
            3669196 CO 7.48 -73.92 San Pablo
            3665911 CO 3.18 -76.46 Villa Rica
            3770044 CO 4.61 -72.93 Villanueva
            3556078 CU 20.91 -77.28 Jobabo
            353219 EG 29.97 30.94 6th of October City
            3109897 ES 42.56 -8.99 Santa Uxía de Ribeira
            328649 ET 13.36 39.75 Abala
            343561 ET 8.93 39.43 Arerti
            332954 ET 12.15 39.63 Kobo
            2304121 GH 5.70 -0.03 Ashaiman
            3614970 HN 15.34 -88.55 Azacualpa
            1650233 ID -7.37 108.54 Banjar
            11009865 ID -0.08 109.38 Sungai Raya
            1277939 IN 27.12 84.06 Bagaha
            1269762 IN 18.12 75.03 Indāpur
            1268403 IN 27.07 88.47 Kālimpong
            10910214 IN 11.79 75.47 Palayad
            12685430 IN 26.06 75.01 Sarwar
            145449 IR 31.16 52.65 Abadeh
            8521444 IR 30.55 49.06 Bandar-e Emam Khomeyni
            11980175 IR 35.52 51.36 Kahrīzak
            32909 IR 35.71 51.02 Shahre Jadide Andisheh
            8420881 IR 35.61 51.03 Vaḩīdīyeh
            7475133 JP 35.71 139.75 Bunkyo
            1858665 JP 35.67 139.82 Kōtō
            7429544 JP 42.91 143.36 Makubetsu
            2111741 JP 36.46 140.49 Naka
            1852140 JP 35.61 139.73 Shinagawa
            1851510 JP 35.70 139.64 Suginami
            2042704 KP 40.37 126.30 Songwŏn-ŭp
            8659210 KR 35.20 128.57 Masan
            608359 KZ 47.83 59.60 Shalqar
            1078171 MG -18.82 49.07 Ampasimanolotra
            1303172 MM 17.50 95.85 Okkan
            1294257 MM 20.13 96.20 Tatkon
            3985035 MX 25.76 -102.98 San Pedro
            1734308 MY 4.76 103.42 Dungun
            2345094 NG 13.03 8.32 Daura
            1731958 PH 16.32 120.37 Agoo
            1715807 PH 9.95 124.22 Danao
            1711084 PH 8.23 124.25 Iligan
            7083355 PH 9.03 117.64 Jose Rizal
            1700979 PH 6.80 124.63 Lambayong
            1696684 PH 7.06 124.70 Pagalungan
            1691487 PH 13.85 121.20 Rosario
            1689549 PH 10.01 125.57 San Jose
            1688016 PH 17.37 120.48 Santa Maria
            8031389 PH 17.41 121.44 Tabuk
            1683819 PH 7.04 124.37 Talitay
            1340665 PK 33.86 72.39 Kamra
            1171826 PK 31.25 74.42 Mustafabad
            2736522 PT 41.06 -8.56 Pedroso
            2264427 PT 39.60 -8.82 Porto de Mós
            464625 RU 53.20 45.17 Zarechnyy
            110060 SA 20.28 41.66 Al ‘Aqīq
            3059436 SK 47.76 18.13 Komárno
            2431909 TD 7.92 16.63 Goré
            13132458 TZ -8.30 35.30 Mafinga
            5099769 US 40.12 -74.36 Jackson
            4174402 US 26.17 -80.28 Sunrise
        """
    }
}
