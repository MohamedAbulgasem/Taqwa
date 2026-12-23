package world.taqwa.app.city

import kotlin.math.abs

/**
 * Rows the city list once held and no longer does because the row's point was not its town's
 * (`DROPPED` in `tools/build-city-db.py`, the same rows; `WithdrawnCitiesTest` holds the two
 * together).
 *
 * Leaving a row out of the list stops anyone picking it. It does nothing for the person who
 * picked it before: their phone still holds the row's point under the town's name, and at that
 * point the engine finds whatever stands there, which for Batang, Central Java is Kab. Jepara's
 * checked Kemenag table, shown with no label under Batang's name. A stored location that was
 * picked from a withdrawn row is therefore read as no location at all
 * ([world.taqwa.app.settings.SettingsRepository.location]) and the app asks for the place again:
 * showing another regency's table as the town's own is the one thing it must not do, and nothing
 * the app holds says where the town really is.
 *
 * Eight rows of Pakistan's went on 23 December 2026, each a village GeoNames gives the people of a
 * town of the same name 60 to 940 km away, and the same day 75 more from the rest of the world. The
 * list now holds every one of the towns, but a phone that picked such a row may be in the town or in
 * the village, so it is asked too.
 *
 * Where the row is the right town's and only its point was off, 14 to 26 km, nobody is asked: the
 * phone reads the town's point in its place ([moved], `MOVED_ROWS` in the same tool).
 */
object WithdrawnCities {
    /** One withdrawn row: its GeoNames id, the English name it was stored under and the point it had. */
    class Row(val id: Int, val name: String, val latitude: Double, val longitude: Double)

    val rows: List<Row> = listOf(
        // Kab. Batang's town; GeoNames' point is in Kab. Jepara, inside its Kemenag circle (ruling R212).
        Row(id = 1649881, name = "Batang", latitude = -6.4846, longitude = 110.7083),
        // Pakistan: the village's point under the town's name.
        Row(id = 1332083, name = "Bahawalnagar", latitude = 30.55083, longitude = 73.39083),
        Row(id = 11250625, name = "Arif Wala", latitude = 26.32478, longitude = 66.29587),
        Row(id = 1164987, name = "Shorkot", latitude = 31.91023, longitude = 70.87757),
        Row(id = 1177397, name = "Hadali", latitude = 32.64043, longitude = 74.56898),
        Row(id = 1170564, name = "Mehrabpur", latitude = 28.10773, longitude = 68.02554),
        Row(id = 1179255, name = "Fazilpur", latitude = 32.17629, longitude = 75.06583),
        Row(id = 1173272, name = "Kot Ghulam Muhammad", latitude = 32.33311, longitude = 74.54694),
        Row(id = 1171050, name = "Mangla", latitude = 31.89306, longitude = 72.38167),
        // The rest of the world: a second row, far from the town that has its own.
        Row(id = 608362, name = "Shalkar", latitude = 48.03333, longitude = 48.9),
        Row(id = 2241954, name = "Cazombo", latitude = -8.73204, longitude = 15.37124),
        Row(id = 3400617, name = "Estreito", latitude = -5.78333, longitude = -43.25),
        Row(id = 2345096, name = "Daura", latitude = 11.5541, longitude = 11.406),
        Row(id = 3472898, name = "Água Rasa", latitude = -20.43333, longitude = -45.16667),
        Row(id = 3447473, name = "Sobradinho", latitude = -12.83333, longitude = -39.1),
        Row(id = 1277940, name = "Bagaha", latitude = 24.52898, longitude = 85.06019),
        Row(id = 1769612, name = "Kampong Dungun", latitude = 3.21667, longitude = 101.31667),
        Row(id = 3445307, name = "Vera Cruz", latitude = -12.63333, longitude = -41.03333),
        Row(id = 3781636, name = "Bosconia", latitude = 4.85583, longitude = -73.98167),
        Row(id = 48918, name = "Ābādeh", latitude = 28.8349, longitude = 53.1726),
        Row(id = 3463762, name = "Estrela", latitude = -28.06111, longitude = -50.93833),
        Row(id = 1269761, name = "Indāpur", latitude = 18.3, longitude = 73.25),
        Row(id = 831165, name = "Zarechnyy", latitude = 53.13333, longitude = 46.58333),
        Row(id = 1175082, name = "Kamra", latitude = 33.74698, longitude = 73.51229),
        Row(id = 3556077, name = "Jobabo", latitude = 20.96917, longitude = -76.29944),
        Row(id = 1054035, name = "Vohibinany", latitude = -17.35, longitude = 49.03333),
        Row(id = 155405, name = "Mafinga", latitude = -7.25, longitude = 35.06667),
        Row(id = 3111807, name = "Ribeira", latitude = 42.73809, longitude = -8.44106),
        Row(id = 3428068, name = "San Vicente", latitude = -26.61667, longitude = -54.13333),
        Row(id = 129664, name = "Kahrīzak", latitude = 35.3465, longitude = 51.84418),
        Row(id = 3059435, name = "Komárno", latitude = 48.11667, longitude = 18.31667),
        Row(id = 404592, name = "Vaḩīdīyeh", latitude = 35.71445, longitude = 51.47086),
        Row(id = 110059, name = "Al ‘Aqīq", latitude = 20.65, longitude = 41.41667),
        Row(id = 3403941, name = "Cajueiro", latitude = -9.70926, longitude = -36.44785),
        Row(id = 2040480, name = "Songwŏn", latitude = 40.37704, longitude = 125.87867),
        Row(id = 3985129, name = "San Pedro", latitude = 25.43333, longitude = -103.21667),
        Row(id = 3456483, name = "Muritiba", latitude = -12.91667, longitude = -39.25),
        Row(id = 2306079, name = "Atsiaman", latitude = 5.69775, longitude = -0.32824),
        Row(id = 3688452, name = "Buenaventura", latitude = 3.58333, longitude = -77.0),
        Row(id = 1711082, name = "Iligan City", latitude = 8.25, longitude = 124.4),
        Row(id = 10865375, name = "Andīsheh", latitude = 35.74708, longitude = 51.27739),
        // The rest of the world: the only row the town had, at another place.
        Row(id = 2315961, name = "Dungu", latitude = -3.62437, longitude = 18.84943),
        Row(id = 210674, name = "Lukula", latitude = -3.86881, longitude = 23.88348),
        Row(id = 11209896, name = "Kotō", latitude = 32.77856, longitude = 130.74537),
        Row(id = 1852139, name = "Shinagawa", latitude = 33.63627, longitude = 133.00572),
        Row(id = 2565524, name = "Mindouli", latitude = 3.10278, longitude = 18.51111),
        Row(id = 2236360, name = "Nzagi", latitude = -8.38549, longitude = 15.30126),
        Row(id = 1294250, name = "Tatkon", latitude = 24.679, longitude = 95.07416),
        Row(id = 343562, name = "Arerti", latitude = 13.95, longitude = 40.66667),
        Row(id = 345902, name = "Abala", latitude = 14.23333, longitude = 37.0),
        Row(id = 922083, name = "Tshilenge", latitude = -10.96667, longitude = 22.9),
        Row(id = 214925, name = "Kalima", latitude = -5.4854, longitude = 28.21601),
        Row(id = 3669188, name = "San Pablo", latitude = 10.05154, longitude = -75.26775),
        Row(id = 2393287, name = "Kouandé", latitude = 6.4, longitude = 2.06667),
        Row(id = 2264428, name = "Porto de Mós", latitude = 37.08534, longitude = -8.68366),
        Row(id = 1841246, name = "Masan", latitude = 35.12725, longitude = 126.83149),
        Row(id = 2243866, name = "Bailundo", latitude = -9.57499, longitude = 15.99442),
        Row(id = 8620932, name = "Kobo", latitude = 10.02798, longitude = 39.8528),
        Row(id = 3665951, name = "Villanueva", latitude = 5.28333, longitude = -71.96667),
        Row(id = 1650234, name = "Banjar", latitude = -7.1955, longitude = 107.4313),
        Row(id = 1169620, name = "Mustafabad", latitude = 30.89222, longitude = 73.49889),
        Row(id = 11836117, name = "Suginami", latitude = 36.2013, longitude = 140.28406),
        Row(id = 1625908, name = "Sungai Raya", latitude = 0.7, longitude = 108.9),
        Row(id = 3678405, name = "La Mesa", latitude = 5.26667, longitude = -73.91667),
        Row(id = 3614975, name = "Azacualpa", latitude = 14.71218, longitude = -88.0901),
        Row(id = 4502434, name = "Jackson", latitude = 39.7765, longitude = -74.86238),
        Row(id = 1715812, name = "Danao", latitude = 9.55421, longitude = 123.75648),
        Row(id = 3770955, name = "Villa Rica", latitude = 2.5142, longitude = -76.84939),
        Row(id = 1463105, name = "Oke Kan", latitude = 16.85299, longitude = 96.06562),
        Row(id = 2736521, name = "Pedroso", latitude = 41.41103, longitude = -8.74897),
        Row(id = 11790632, name = "Bunkyo", latitude = 35.5331, longitude = 139.4217),
        Row(id = 2431907, name = "Goré", latitude = 8.65, longitude = 16.51667),
        Row(id = 3388991, name = "São Bento", latitude = -6.28333, longitude = -37.75),
        Row(id = 1731959, name = "Agoo", latitude = 16.08333, longitude = 120.1),
        Row(id = 1202120, name = "Gopālganj", latitude = 23.22348, longitude = 90.06041),
        Row(id = 1696683, name = "Pagaluñgan", latitude = 7.14167, longitude = 124.38056),
        Row(id = 1683818, name = "Talitay", latitude = 7.03333, longitude = 124.7),
        Row(id = 13353510, name = "Palayad", latitude = 11.55051, longitude = 75.62887),
        Row(id = 1688017, name = "Santa Maria", latitude = 16.9518, longitude = 120.4445),
        Row(id = 1691490, name = "Rosario", latitude = 13.6323, longitude = 121.2207),
        Row(id = 2129324, name = "Makubetsu", latitude = 45.37139, longitude = 141.82111),
        Row(id = 2111749, name = "Naka", latitude = 36.05, longitude = 140.16667),
        Row(id = 1707812, name = "Lambayong", latitude = 6.51944, longitude = 125.04444),
        Row(id = 10347952, name = "Sarwar", latitude = 26.24252, longitude = 75.12875),
    )

    /** One row that stays in the list: the English name it was stored under, the point it had and the town's. */
    class Moved(
        val id: Int,
        val name: String,
        val latitude: Double,
        val longitude: Double,
        val townLatitude: Double,
        val townLongitude: Double,
    )

    val movedRows: List<Moved> = listOf(
        Moved(353219, "6th of October City", 29.81667, 31.05, 29.94644, 30.91687),
        Moved(4174402, "Sunrise", 26.13397, -80.1131, 26.15722, -80.28611),
        Moved(7083355, "Jose Rizal", 8.87722, 117.50415, 9.034, 117.643),
        Moved(6318423, "São Francisco de Itabapoana", -21.30194, -40.96139, -21.47745, -41.10784),
        Moved(6316346, "Alto Alegre", 2.89583, -61.4975, 2.98948, -61.30895),
        Moved(6316653, "Breu Branco", -4.00092, -49.5068, -3.77517, -49.56913),
        Moved(6317801, "Novo Repartimento", -4.33056, -49.79639, -4.25036, -49.94629),
        Moved(1268403, "Kālimpong", 27.03461, 88.63084, 27.05623, 88.46207),
        Moved(8521444, "Bandar-e Emam Khomeyni", 30.43698, 49.10288, 30.55232, 49.05221),
        Moved(1689549, "San Jose", 10.18, 125.56833, 10.00944, 125.57301),
        Moved(8031389, "Tabuk", 17.4084, 121.2785, 17.41456, 121.44157),
    )

    /**
     * Whether a stored location is one picked from a withdrawn row: it stands at the row's point
     * (as stored, to three decimals) and carries the row's id or its name. The name counts beside
     * the id because an install from before ids were stored has only the name, and the id it was
     * later given is its nearest neighbour's. Asked only of a place picked by hand
     * (`SettingsRepository.location`): a GPS fix has the nearest city's name and id, this row's or,
     * with it gone, another's of its name, and a person really standing there keeps their location.
     */
    fun picked(cityId: Int?, cityName: String?, latitude: Double, longitude: Double): Boolean =
        rows.any { row ->
            (cityId == row.id || cityName == row.name) && at(row.latitude, row.longitude, latitude, longitude)
        }

    /**
     * The row whose town a stored location is to be read at, when it was picked by hand from that row
     * at the point it had. Asked of a pick only, as [picked] is: a GPS fix has the nearest city's name
     * too, and a person really standing at the old point is where the phone says.
     */
    fun moved(cityName: String?, latitude: Double, longitude: Double): Moved? =
        movedRows.firstOrNull { it.name == cityName && at(it.latitude, it.longitude, latitude, longitude) }

    private fun at(rowLatitude: Double, rowLongitude: Double, latitude: Double, longitude: Double): Boolean =
        abs(latitude - rowLatitude) <= STORED_STEP && abs(longitude - rowLongitude) <= STORED_STEP

    /** The stored point is the picked one rounded to three decimals; a step of slack on either side. */
    private const val STORED_STEP = 0.0011
}
