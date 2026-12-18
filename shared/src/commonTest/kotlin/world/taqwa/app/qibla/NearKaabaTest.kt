package world.taqwa.app.qibla

import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.location.LocationRepository
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Near the Kaaba the place the app holds cannot point the way (H3-1): Makkah's city point is 0.46 km
 * from the Kaaba and gives a bearing of 172.9° where the Clock Tower's is about 358°. One shared rule
 * says where that is, for the Qibla screen now and the Prayer screen and the watch later.
 */
class NearKaabaTest {

    private fun at(latitude: Double, longitude: Double, name: String) =
        GeoLocation(latitude, longitude, "Asia/Riyadh", name, "SA")

    @Test
    fun wherePilgrimsStayIsNearTheKaaba() {
        listOf(
            at(21.42664, 39.82563, "Makkah's city point"),
            at(21.4189, 39.8256, "the Clock Tower"),
            at(21.413, 39.893, "Mina"),
            at(21.355, 39.984, "Arafat"),
        ).forEach { assertTrue(QiblaMath.isNearKaaba(it), "${it.cityName}, ${QiblaMath.distanceKm(it)} km") }
    }

    /**
     * Cities of millions where nobody can see the Kaaba keep the compass (the owner's 50 km, 18 Dec 2026):
     * a place there can be turned about 9° at worst, within a phone compass's own error.
     */
    @Test
    fun jeddahAndTaifKeepTheCompass() {
        listOf(
            at(21.4858, 39.1925, "Jeddah"),
            at(21.49012, 39.18624, "Jeddah's city point"),
            at(21.27, 40.42, "Taif"),
            at(21.27028, 40.41583, "Taif's city point, 63.37 km"),
            at(21.07268, 40.31842, "Ash Shafa"),
            at(22.15553, 39.32015, "Khulays"),
        ).forEach { assertFalse(QiblaMath.isNearKaaba(it), "${it.cityName}, ${QiblaMath.distanceKm(it)} km") }
    }

    @Test
    fun alJumumStaysNear() {
        val alJumum = at(21.61951, 39.69659, "Al Jumum")
        assertTrue(QiblaMath.isNearKaaba(alJumum), "${QiblaMath.distanceKm(alJumum)} km")
    }

    @Test
    fun fartherAwayIsNotNear() {
        listOf(
            at(24.46861, 39.61417, "Madinah"),
            at(22.28272, 39.11245, "Thuwal"),
            at(24.68773, 46.72185, "Riyadh"),
            GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB"),
        ).forEach { assertFalse(QiblaMath.isNearKaaba(it), "${it.cityName}, ${QiblaMath.distanceKm(it)} km") }
    }

    @Test
    fun justInsideTheThresholdIsNearAndJustOutsideIsNot() {
        // On four sides of the Kaaba, half a kilometre either side of 50 km.
        val kaaba = at(QiblaMath.KAABA_LATITUDE, QiblaMath.KAABA_LONGITUDE, "the Kaaba")
        listOf(0.0, 90.0, 180.0, 270.0).forEach { side ->
            val inside = moved(kaaba, side, 49.5)
            assertEquals(49.5, QiblaMath.distanceKm(inside), absoluteTolerance = 0.01)
            assertTrue(QiblaMath.isNearKaaba(inside), "${side}° at 49.5 km")
            val outside = moved(kaaba, side, 50.5)
            assertEquals(50.5, QiblaMath.distanceKm(outside), absoluteTolerance = 0.01)
            assertFalse(QiblaMath.isNearKaaba(outside), "${side}° at 50.5 km")
        }
    }

    // --- Why 50. It is the owner's figure (18 Dec 2026), and beyond it a place PLACE_ERROR_KM (8 km) from
    // the phone turns the bearing by asin(8 / 50), about 9.2°: the worst case. The usual case is a coarse
    // fix about 3 km off, under 3.5°, inside the 5° in which the dial lights "Facing qibla"
    // (QiblaAngles.ALIGNED_ENTER_DEGREES). Both are within a phone compass's own error. Jeddah (66 km)
    // and Taif (64 km) keep the dial; a 100 km line, which the strict 5° would ask for, would take it away.

    /** The point [km] from [from] on the initial bearing [degrees], on QiblaMath's sphere. */
    private fun moved(from: GeoLocation, degrees: Double, km: Double): GeoLocation {
        val angle = km / 6371.0
        val theta = degrees * PI / 180.0
        val lat1 = from.latitude * PI / 180.0
        val lon1 = from.longitude * PI / 180.0
        val lat2 = asin(sin(lat1) * cos(angle) + cos(lat1) * sin(angle) * cos(theta))
        val lon2 = lon1 + atan2(sin(theta) * sin(angle) * cos(lat1), cos(angle) - sin(lat1) * sin(lat2))
        return at(lat2 * 180.0 / PI, lon2 * 180.0 / PI, "${from.cityName} moved")
    }

    /** The most the app's own bearing turns between [place] and anywhere [radiusKm] from it. */
    private fun worstTurn(place: GeoLocation, radiusKm: Double): Double {
        val bearing = QiblaMath.bearing(place)
        return (0 until 360).maxOf { step ->
            abs(QiblaMath.angleDelta(bearing, QiblaMath.bearing(moved(place, step.toDouble(), radiusKm))))
        }
    }

    @Test
    fun beyondTheThresholdTheWorstPlaceErrorTurnsTheBearingUnderTenDegrees() {
        val kaaba = at(QiblaMath.KAABA_LATITUDE, QiblaMath.KAABA_LONGITUDE, "the Kaaba")
        listOf(0.0, 90.0, 180.0, 270.0).forEach { side ->
            val outside = moved(kaaba, side, QiblaMath.NEAR_KAABA_KM + 0.5)
            assertFalse(QiblaMath.isNearKaaba(outside), "${side}°")
            val turn = worstTurn(outside, QiblaMath.PLACE_ERROR_KM)
            assertTrue(turn < 9.5, "${side}° at ${QiblaMath.NEAR_KAABA_KM + 0.5} km: $turn°")
        }
    }

    @Test
    fun beyondTheThresholdACoarseFixAloneStaysInsideTheAlignedWindow() {
        val kaaba = at(QiblaMath.KAABA_LATITUDE, QiblaMath.KAABA_LONGITUDE, "the Kaaba")
        listOf(0.0, 90.0, 180.0, 270.0).forEach { side ->
            val outside = moved(kaaba, side, QiblaMath.NEAR_KAABA_KM + 0.5)
            assertFalse(QiblaMath.isNearKaaba(outside), "${side}°")
            val turn = worstTurn(outside, 3.0)
            assertTrue(turn < QiblaMath.ALIGNED_ENTER_DEGREES, "${side}° at ${QiblaMath.NEAR_KAABA_KM + 0.5} km: $turn°")
        }
    }

    @Test
    fun thePlaceErrorCountsTheSavedPlacesWholeHysteresis() {
        // A saved place stays until a fix lands more than 5 km from it: 4.9 km keeps it, 5.1 moves it.
        val saved = at(21.42664, 39.82563, "the saved place")
        val keeps = moved(saved, 90.0, 4.9)
        val moves = moved(saved, 90.0, 5.1)
        assertFalse(LocationRepository.shouldRecompute(saved, keeps.latitude to keeps.longitude))
        assertTrue(LocationRepository.shouldRecompute(saved, moves.latitude to moves.longitude))
        // So the place can lag the phone by those 5 km, on top of a coarse fix's own 3.
        assertEquals(5.0 + 3.0, QiblaMath.PLACE_ERROR_KM)
    }
}
